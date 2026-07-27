#!/usr/bin/env python3
"""
Smoke tests for the FAFSA Edit Rule Processor.

Reads request/assertion pairs from a JSON file and fires them at a running service, then
reports what passed and what did not. Uses only the Python 3 standard library, so there is
nothing to install.

    ./smoke-tests/run-api-tests.py                       # against localhost:8080
    ./smoke-tests/run-api-tests.py --url http://host:9000
    ./smoke-tests/run-api-tests.py --filter warning      # only matching case names
    ./smoke-tests/run-api-tests.py --category failure    # only one category
    ./smoke-tests/run-api-tests.py --verbose             # print every response body

Exit code is 0 when every case passes and 1 otherwise, so this can gate a pipeline.
"""

import argparse
import json
import re
import sys
import urllib.error
import urllib.request
from collections import Counter
from datetime import date, datetime, timedelta, timezone
from pathlib import Path

DEFAULT_CASES = Path(__file__).parent / "test-cases.json"
DEFAULT_URL = "http://localhost:8080"

ENDPOINTS = {
    "validate": "/api/v1/applications/validate",
    "batch": "/api/v1/applications/validate/batch",
}

# ${today}, ${today-14y}, ${today-14y+1d} -- keeps age-boundary cases from rotting.
PLACEHOLDER = re.compile(r"\$\{today((?:[+-]\d+[ymd])*)\}")
OFFSET = re.compile(r"([+-])(\d+)([ymd])")


class Colour:
    """ANSI codes, suppressed when output is redirected."""

    enabled = sys.stdout.isatty()

    @classmethod
    def _wrap(cls, code, text):
        return f"\033[{code}m{text}\033[0m" if cls.enabled else text

    @classmethod
    def green(cls, text):
        return cls._wrap("32", text)

    @classmethod
    def red(cls, text):
        return cls._wrap("31", text)

    @classmethod
    def yellow(cls, text):
        return cls._wrap("33", text)

    @classmethod
    def dim(cls, text):
        return cls._wrap("2", text)

    @classmethod
    def bold(cls, text):
        return cls._wrap("1", text)


def shift_date(offsets):
    """
    Applies offsets like '-14y+1d' to today's date.

    Deliberately UTC, because the service computes ages against Clock.systemUTC(). Using the
    local date instead makes age-boundary cases fail for anyone west of Greenwich during the
    hours when the two calendars disagree.
    """
    today = datetime.now(timezone.utc).date()
    year, month, day = today.year, today.month, today.day
    day_offset = 0

    for sign, amount, unit in OFFSET.findall(offsets):
        amount = int(amount) * (-1 if sign == "-" else 1)
        if unit == "y":
            year += amount
        elif unit == "m":
            month += amount
            # Normalise a month that has wandered outside 1..12.
            year += (month - 1) // 12
            month = (month - 1) % 12 + 1
        else:
            # Applied last, via timedelta, so it can carry across month boundaries.
            day_offset += amount

    # Shifting 29 February by whole years lands on a date that does not exist.
    while True:
        try:
            shifted = date(year, month, day)
            break
        except ValueError:
            day -= 1

    return shifted + timedelta(days=day_offset)


def resolve_placeholders(value):
    """Walks a payload substituting ${today...} tokens."""
    if isinstance(value, dict):
        return {k: resolve_placeholders(v) for k, v in value.items()}
    if isinstance(value, list):
        return [resolve_placeholders(v) for v in value]
    if isinstance(value, str):
        match = PLACEHOLDER.fullmatch(value)
        if match:
            return shift_date(match.group(1)).isoformat()
    return value


def send(base_url, path, body):
    """POSTs a body and returns (status, raw_text, parsed_or_None)."""
    request = urllib.request.Request(
        base_url.rstrip("/") + path,
        data=body.encode("utf-8"),
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            status, raw = response.status, response.read().decode("utf-8")
    except urllib.error.HTTPError as e:
        # A 4xx/5xx is an expected outcome for several cases, not a failure of the harness.
        status, raw = e.code, e.read().decode("utf-8")

    try:
        return status, raw, json.loads(raw)
    except json.JSONDecodeError:
        return status, raw, None


def check(case, status, raw, parsed):
    """Returns a list of failure descriptions; empty means the case passed."""
    expect = case.get("expect", {})
    failures = []

    def compare(label, actual, wanted):
        if actual != wanted:
            failures.append(f"{label}: expected {wanted!r}, got {actual!r}")

    if "status" in expect:
        compare("HTTP status", status, expect["status"])

    if "bodyContains" in expect and expect["bodyContains"] not in raw:
        failures.append(f"body should contain {expect['bodyContains']!r}")

    # Everything below needs a parsed body; skip quietly if the case only asserts on status.
    needs_json = {"overallStatus", "violationRuleIds", "violationCount", "ruleStatuses",
                  "severities", "batchSize", "batchStatuses"}
    if not needs_json & expect.keys():
        return failures
    if parsed is None:
        failures.append("response was not JSON, so its content could not be checked")
        return failures

    if "batchSize" in expect:
        compare("batch size", len(parsed), expect["batchSize"])
    if "batchStatuses" in expect:
        compare("batch statuses", [r.get("overallStatus") for r in parsed],
                expect["batchStatuses"])

    if "overallStatus" in expect:
        compare("overallStatus", parsed.get("overallStatus"), expect["overallStatus"])

    violations = parsed.get("violations", []) if isinstance(parsed, dict) else []

    if "violationCount" in expect:
        compare("violation count", len(violations), expect["violationCount"])

    if "violationRuleIds" in expect:
        # Counter, not set: a rule reporting three separate fields is a meaningful difference.
        actual = Counter(v.get("ruleId") for v in violations)
        wanted = Counter(expect["violationRuleIds"])
        if actual != wanted:
            failures.append(
                f"violation ruleIds: expected {sorted(wanted.elements())}, "
                f"got {sorted(actual.elements())}")

    if "severities" in expect:
        actual = Counter(v.get("severity") for v in violations)
        wanted = Counter(expect["severities"])
        if actual != wanted:
            failures.append(
                f"severities: expected {sorted(wanted.elements())}, "
                f"got {sorted(actual.elements())}")

    if "ruleStatuses" in expect:
        by_id = {r.get("ruleId"): r.get("status") for r in parsed.get("ruleResults", [])}
        for rule_id, wanted_status in expect["ruleStatuses"].items():
            if by_id.get(rule_id) != wanted_status:
                failures.append(
                    f"{rule_id} status: expected {wanted_status}, got {by_id.get(rule_id)}")

    return failures


def service_is_up(base_url):
    try:
        with urllib.request.urlopen(base_url.rstrip("/") + "/actuator/health", timeout=5) as r:
            return json.loads(r.read()).get("status") == "UP"
    except Exception:
        return False


def main():
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--url", default=DEFAULT_URL, help=f"base URL (default {DEFAULT_URL})")
    parser.add_argument("--cases", default=DEFAULT_CASES, type=Path,
                        help="path to the case file (default test-cases.json alongside this script)")
    parser.add_argument("--filter", help="only run cases whose name contains this substring")
    parser.add_argument("--category", help="only run cases in this category")
    parser.add_argument("--verbose", action="store_true", help="print every response body")
    args = parser.parse_args()

    if not args.cases.exists():
        sys.exit(f"Case file not found: {args.cases}")

    cases = json.loads(args.cases.read_text())["cases"]
    if args.filter:
        cases = [c for c in cases if args.filter in c["name"]]
    if args.category:
        cases = [c for c in cases if c.get("category") == args.category]
    if not cases:
        sys.exit("No cases matched the given filters.")

    print(Colour.bold(f"\nFAFSA Edit Rule Processor — {len(cases)} case(s) against {args.url}\n"))

    if not service_is_up(args.url):
        sys.exit(Colour.red(
            f"Service is not reachable at {args.url}.\n"
            f"Start it with:  ./mvnw spring-boot:run"))

    passed, failed = 0, []
    current_category = None

    for case in cases:
        category = case.get("category", "uncategorised")
        if category != current_category:
            current_category = category
            print(Colour.bold(f"  {category.upper()}"))

        path = ENDPOINTS[case.get("endpoint", "validate")]
        if "rawBody" in case:
            body = case["rawBody"]
        else:
            body = json.dumps(resolve_placeholders(case["body"]))

        status, raw, parsed = send(args.url, path, body)
        failures = check(case, status, raw, parsed)

        if failures:
            failed.append((case, failures))
            print(f"    {Colour.red('FAIL')}  {case['name']}")
            for failure in failures:
                print(f"          {Colour.red('-')} {failure}")
        else:
            passed += 1
            print(f"    {Colour.green('PASS')}  {case['name']}  "
                  f"{Colour.dim('HTTP ' + str(status))}")

        if case.get("description"):
            print(f"          {Colour.dim(case['description'])}")
        if args.verbose:
            pretty = json.dumps(parsed, indent=2) if parsed is not None else raw
            print("\n".join(f"          {Colour.dim(line)}" for line in pretty.splitlines()))

    print()
    summary = f"{passed} passed, {len(failed)} failed, {len(cases)} total"
    print(Colour.bold(Colour.green(summary) if not failed else Colour.red(summary)))

    if failed:
        print(Colour.yellow("\nFailed cases:"))
        for case, failures in failed:
            print(f"  - {case['name']}: {failures[0]}")
        print()
        return 1

    print()
    return 0


if __name__ == "__main__":
    sys.exit(main())
