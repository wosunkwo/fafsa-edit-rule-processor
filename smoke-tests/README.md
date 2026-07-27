# Smoke Tests

Fires real HTTP requests at a running service and asserts on the responses. Complements the JUnit
suite: those tests prove the code is correct in isolation, this proves the deployed service
behaves correctly over the wire — the check you run after a deploy to confirm the thing is alive
and answering correctly.

Python 3 standard library only — nothing to install.

## Usage

```bash
# Terminal 1
./mvnw spring-boot:run

# Terminal 2
./smoke-tests/run-api-tests.py
```

| Option | Effect |
|--------|--------|
| `--url http://host:port` | Target a different service (default `http://localhost:8080`) |
| `--category happy` | Run one category: `happy`, `edge`, `warning`, `failure`, `malformed`, `batch` |
| `--filter spouse` | Run cases whose name contains a substring |
| `--cases path.json` | Use a different case file |
| `--verbose` | Print every response body |

Exit code is `0` when all cases pass and `1` otherwise, so it can gate a pipeline.

## Coverage

27 cases across six categories:

- **happy** — the brief's valid sample; a married independent student
- **edge** — 14th-birthday boundaries, college count equal to household size, lowercase input,
  US territories, zero income
- **warning** — placeholder SSN, zero parent income, implausible age (all `VALID_WITH_WARNINGS`)
- **failure** — the brief's invalid sample, all eight edits individually, and three regressions
  for the EDIT-008 fail-open: an omitted `dependencyStatus` or `maritalStatus` must not silently
  suppress the conditional edit it gates
- **malformed** — unreadable JSON, unknown enum, bad date format (all `400`)
- **batch** — mixed outcomes in one call, empty batch rejection

## Adding a case

Append to `test-cases.json`. Only the assertions you list are checked:

```json
{
  "name": "failure-my-new-rule",
  "description": "Why this case exists.",
  "category": "failure",
  "body": { "...": "application payload" },
  "expect": {
    "status": 200,
    "overallStatus": "INVALID",
    "violationRuleIds": ["EDIT-009"]
  }
}
```

| Assertion | Checks |
|-----------|--------|
| `status` | HTTP status code |
| `overallStatus` | `VALID`, `VALID_WITH_WARNINGS`, or `INVALID` |
| `violationRuleIds` | Exact multiset of ruleIds — repeat an id if a rule should report twice |
| `violationCount` | Number of violations |
| `ruleStatuses` | Map of ruleId to `PASSED` / `FAILED` / `SKIPPED` / `DISABLED` |
| `severities` | Exact multiset of violation severities |
| `bodyContains` | Substring of the raw response |
| `batchSize`, `batchStatuses` | Batch endpoint only |

Use `rawBody` instead of `body` to send a string verbatim — that's how the malformed-JSON cases
work. Use `"endpoint": "batch"` to target the batch endpoint.

### Date placeholders

Age-boundary cases would rot as the fixtures aged, so dates can be relative:

| Placeholder | Meaning |
|-------------|---------|
| `${today}` | Today |
| `${today-14y}` | Exactly 14 years ago — a student turning 14 today |
| `${today-14y+1d}` | One day short of 14 |

Units are `y`, `m`, `d`, and both signs are allowed. **Resolved in UTC**, matching the service's
`Clock.systemUTC()` — using the local date makes these cases fail west of Greenwich during the
hours when the two calendars disagree.
