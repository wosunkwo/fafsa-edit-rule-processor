# FAFSA Edit Rule Processor

A service that applies validation rules ("edits") to FAFSA application data and returns a
structured report of what passed, what failed, and how to fix it.

- [DECISIONS.md](DECISIONS.md) — design decisions, trade-offs, and assumptions
- [ADDING_A_RULE.md](ADDING_A_RULE.md) — step-by-step guide to adding a new edit rule
- [smoke-tests/](smoke-tests/) — script that exercises the live API from a JSON case file

---

## Requirements

- **JDK 21** (the only hard requirement — `java -version` should report 21 or later)
- No Maven installation needed; the repository includes the Maven Wrapper

## Build, test, run

```bash
./mvnw clean verify     # compile, run all 157 tests, enforce the coverage gate
./mvnw spring-boot:run  # start the service on http://localhost:8080
```

`verify` fails the build if line **or** branch coverage drops below 90%. The HTML coverage report
lands at `target/site/jacoco/index.html`.

To run a single test class:

```bash
./mvnw test -Dtest=StudentAgeRuleTest
```

### Testing the live API

The JUnit suite proves the code is correct; the helper below proves the *running service* behaves
correctly over the wire. It needs Python 3 and nothing else.

```bash
./mvnw spring-boot:run            # terminal 1
./smoke-tests/run-api-tests.py    # terminal 2
```

27 cases covering happy paths, boundaries, warnings, failures, malformed input, and batches. It
exits non-zero on any failure, so it can gate a pipeline. See
[smoke-tests/README.md](smoke-tests/README.md) for options and how to add cases.

---

## The rules

| ID | Rule | Severity |
|----|------|----------|
| EDIT-001 | Student must be at least 14 years old | `ERROR` — plus `WARNING` if the age exceeds 120 |
| EDIT-002 | SSN must be exactly 9 digits (student, and spouse when supplied) | `ERROR` — plus `WARNING` for numbers the SSA never issues |
| EDIT-003 | Parent income is required when the student is dependent | `ERROR` — plus `WARNING` when reported as 0 |
| EDIT-004 | Income amounts cannot be negative | `ERROR` |
| EDIT-005 | Number in college cannot exceed number in household | `ERROR` |
| EDIT-006 | State of residence must be a valid US state or territory | `ERROR` |
| EDIT-007 | Spouse information is required when the student is married | `ERROR` |
| EDIT-008 | Required application fields must be present | `ERROR` |

Every rule's live configuration is available from `GET /api/v1/rules`.

EDIT-008 is the eighth rule, beyond the seven specified. It enforces the payload the requirements
already describe — student name, dependency status, marital status, and student income are listed
as fields an application includes, and nothing was checking that they were answered. It exists
because running the service surfaced a fail-open: `dependencyStatus` and `maritalStatus` gate the
conditional edits, and with no rule owning them, omitting one silently switched off the rule it
gated. See
[DECISIONS.md §11](DECISIONS.md#11-edit-008-a-completeness-rule-rather-than-a-missing-severity),
which also documents how to disable it.

Of the `WARNING` conditions above, the age-over-120 check comes from the requirements' own example
edits; the SSA-range and zero-parent-income warnings are mine. See
[DECISIONS.md §5](DECISIONS.md#5-severity-three-levels-because-two-lose-real-information) for why
they exist and why I would seek SME sign-off before doing this on a real project. The seven
required rules themselves behave exactly as specified.

---

## API

| Method | Path | Purpose |
|--------|------|---------|
| `POST` | `/api/v1/applications/validate` | Validate one application |
| `POST` | `/api/v1/applications/validate/batch` | Validate up to 1000 applications |
| `GET`  | `/api/v1/rules` | The active rule catalogue |
| `GET`  | `/actuator/health` | Liveness |

### Status codes

**A failed validation is still `200 OK`.** The service was asked whether an application is valid
and answered; the answer being "no" is not a request error. `400` is reserved for input the
service could not read at all — malformed JSON, an unparseable date, an unrecognised enum.

| Situation | Status |
|-----------|--------|
| Application validated (valid or invalid) | `200` |
| Body is unparseable | `400` with an RFC 9457 problem detail |
| Batch is empty or exceeds 1000 | `400` |

A `400` for an unparseable body reports **where** the parser stopped, so a stray comma or an
unterminated string is findable without bisecting the payload:

```json
{
  "type": "about:blank",
  "title": "Malformed request body",
  "status": 400,
  "detail": "The request body could not be parsed as a FAFSA application. Check that the JSON is well formed, dates use YYYY-MM-DD, and dependencyStatus and maritalStatus use the documented values. The parser stopped at line 13, column 27.",
  "instance": "/api/v1/applications/validate",
  "line": 13,
  "column": 27
}
```

It never reports **what** it was reading. Jackson's own message quotes the offending text, which
here means names and SSNs, so it is logged and not returned — position describes the request's
shape, not its contents. See
[DECISIONS.md §7](DECISIONS.md#7-an-invalid-application-is-a-successful-request).

### Request fields

The complete application payload. Every field is nullable at the API edge — absence is a
*violation reported by a rule*, never a `400` (see [Status codes](#status-codes) above), which is
why "Required" below means "a rule reports it if missing" rather than "the parser rejects it".

| Field | Type | Required | Reported by |
|-------|------|----------|-------------|
| `applicationId` | string | Optional | — echoed into the report for correlation |
| `studentInfo.firstName` | string | Required | EDIT-008 |
| `studentInfo.lastName` | string | Required | EDIT-008 |
| `studentInfo.ssn` | string, 9 digits, no dashes or spaces | Required | EDIT-002 |
| `studentInfo.dateOfBirth` | string, ISO-8601 `YYYY-MM-DD` | Required | EDIT-001 |
| `dependencyStatus` | enum: `DEPENDENT`, `INDEPENDENT` | Required | EDIT-008 — gates EDIT-003 |
| `maritalStatus` | enum: `SINGLE`, `MARRIED` | Required | EDIT-008 — gates EDIT-007 |
| `spouseInfo.firstName` | string | Required when `MARRIED` | EDIT-007 |
| `spouseInfo.lastName` | string | Required when `MARRIED` | EDIT-007 |
| `spouseInfo.ssn` | string, 9 digits | Required when `MARRIED` | EDIT-007 presence, EDIT-002 format |
| `household.numberInHousehold` | integer, at least 1 | Required | EDIT-005 |
| `household.numberInCollege` | integer, 0 or more, not above `numberInHousehold` | Required | EDIT-005 |
| `income.studentIncome` | number, not negative | Required | EDIT-008 presence, EDIT-004 sign |
| `income.parentIncome` | number, not negative | Required when `DEPENDENT` | EDIT-003 presence, EDIT-004 sign |
| `stateOfResidence` | string, two-letter state or territory code | Required | EDIT-006 |

Three input conventions worth knowing:

- **Enums and state codes are case-insensitive**, and surrounding whitespace is stripped.
  `"married"`, `"MARRIED"`, `"ca"`, and `" CA "` are all accepted — presentation is not a business
  error.
- **Unknown properties are ignored** rather than rejected, so a client sending extra fields is not
  broken by this service.
- **Zero is an answer, not a gap.** `"studentIncome": 0` passes; omitting the field is a violation.
  Monetary amounts are `BigDecimal`, so `null` and `0` stay distinguishable.

### Validate a valid application

```bash
curl -X POST http://localhost:8080/api/v1/applications/validate \
  -H 'Content-Type: application/json' \
  -d '{
    "studentInfo": {
      "firstName": "Jane", "lastName": "Smith",
      "ssn": "123456789", "dateOfBirth": "2003-05-15"
    },
    "dependencyStatus": "dependent",
    "maritalStatus": "single",
    "household": { "numberInHousehold": 4, "numberInCollege": 1 },
    "income": { "studentIncome": 5000, "parentIncome": 65000 },
    "stateOfResidence": "CA"
  }'
```

```json
{
  "applicationId": null,
  "overallStatus": "VALID",
  "summary": {
    "rulesEvaluated": 8,
    "rulesPassed": 7,
    "rulesFailed": 0,
    "rulesSkipped": 1,
    "violationsBySeverity": {}
  },
  "ruleResults": [
    { "ruleId": "EDIT-001", "description": "Student must be at least 14 years old",
      "status": "PASSED", "violations": [] },
    { "ruleId": "EDIT-007", "description": "Spouse information is required when the student is married",
      "status": "SKIPPED", "violations": [] }
  ],
  "violations": []
}
```

`ruleResults` is abbreviated above; the real response lists all eight. Note EDIT-007 reads
`SKIPPED`, not `PASSED` — the student is single, so the rule had no opinion rather than an
opinion that was satisfied.

### Validate an invalid application

```bash
curl -X POST http://localhost:8080/api/v1/applications/validate \
  -H 'Content-Type: application/json' \
  -d '{
    "studentInfo": {
      "firstName": "John", "lastName": "Doe",
      "ssn": "invalid", "dateOfBirth": "2015-01-01"
    },
    "dependencyStatus": "dependent",
    "maritalStatus": "married",
    "household": { "numberInHousehold": 2, "numberInCollege": 5 },
    "income": { "studentIncome": -1000 },
    "stateOfResidence": "XX"
  }'
```

Returns `200` with `"overallStatus": "INVALID"` and all seven violations at once — never just the
first:

| Rule | Field | Message |
|------|-------|---------|
| EDIT-001 | `studentInfo.dateOfBirth` | Student is 11 years old; must be at least 14 |
| EDIT-002 | `studentInfo.ssn` | The student SSN must be exactly 9 digits |
| EDIT-003 | `income.parentIncome` | Parent income is required for a dependent student |
| EDIT-004 | `income.studentIncome` | Student income cannot be negative (reported -1000) |
| EDIT-005 | `household.numberInCollege` | Number in college (5) cannot exceed number in household (2) |
| EDIT-006 | `stateOfResidence` | 'XX' is not a valid US state or territory code |
| EDIT-007 | `spouseInfo` | Spouse information is required for a married student |

Each violation carries a `ruleId`, `field`, `message`, `remediation`, and `severity`:

```json
{
  "ruleId": "EDIT-005",
  "field": "household.numberInCollege",
  "message": "Number in college (5) cannot exceed number in household (2)",
  "remediation": "Everyone counted in college must also be counted in the household",
  "severity": "ERROR"
}
```

### Batch

```bash
curl -X POST http://localhost:8080/api/v1/applications/validate/batch \
  -H 'Content-Type: application/json' \
  -d '[ {...}, {...} ]'
```

Returns one report per application, in request order.

### The third outcome

An application can also come back `VALID_WITH_WARNINGS` — accepted, but something merits a look:

```json
{
  "applicationId": "A-2",
  "overallStatus": "VALID_WITH_WARNINGS",
  "violations": [{
    "ruleId": "EDIT-002",
    "severity": "WARNING",
    "message": "The student SSN is nine digits but falls in a range the SSA does not assign"
  }]
}
```

---

## Configuring rules without changing code

Rule *logic* is compiled Java. Rule *policy* — whether an edit is active and how hard it bites —
is configuration, because those are the knobs that move during an aid year:

```yaml
fafsa:
  rules:
    EDIT-003:
      severity: WARNING   # stop blocking on missing parent income
    EDIT-006:
      enabled: false      # suspend the state-code edit entirely
```

A disabled rule still appears in the response with status `DISABLED`, so the report stays a
complete record of what was and wasn't applied. `GET /api/v1/rules` reflects the overrides, not
the code defaults.

---

## Adding a rule

One file. No registration, no engine change:

```java
@Component
public class MyNewRule implements EditRule {

    @Override public String id() { return "EDIT-009"; }
    @Override public String description() { return "What this enforces"; }
    @Override public Severity defaultSeverity() { return Severity.ERROR; }

    // Optional: conditional rules only
    @Override public boolean appliesTo(FafsaApplication application) {
        return application.maritalStatus() == MaritalStatus.MARRIED;
    }

    @Override public List<Violation> evaluate(FafsaApplication application) {
        if (somethingIsWrong(application)) {
            return List.of(Violation.of("field.path", "What is wrong", "How to fix it"));
        }
        return List.of();
    }
}
```

Spring discovers it, the engine picks it up, and it appears in `GET /api/v1/rules` automatically.
Implementations must be **stateless**, **null-tolerant** (any field may be absent), and must not
depend on other rules' results — see the contract on `EditRule`.

**[ADDING_A_RULE.md](ADDING_A_RULE.md) walks through the whole process**, including conditional
rules, severity tiers, testing, and rolling a new rule out as a warning before enforcing it.

---

## Project layout

```
src/main/java/io/github/wosunkwo/fafsa/
├── domain/     Immutable records for the application payload
├── engine/     EditRule contract, ValidationEngine, report types, RuleProperties
├── rules/      The eight edits, one class each
├── api/        Controller, rule catalogue, exception handling
└── config/     Clock bean
```

## Testing

157 tests at 100% line and branch coverage (the gate requires 90%).

- **Rule tests** — one class per rule, exercising boundaries, missing data, and severity tiers.
  `StudentAgeRule` uses a fixed `Clock`, so birthday-boundary assertions don't rot over time.
- **Engine tests** — orchestration only, driven by purpose-built fake rules, so changing a
  business rule can never break them.
- **API tests** — full Spring context, asserting against **the brief's own two sample payloads**.
- **Configuration tests** — prove a rule can be disabled or downgraded from YAML alone.

## Time spent

Approximately 2 hours of active work across two sittings: 55 minutes to build the service, rules,
tests, and documentation, then about an hour the next morning reviewing the result against a running
instance — which turned up two real defects, both fixed with tests. The `(human review)` commits in
the git history are that second pass. See [DECISIONS.md](DECISIONS.md) for the detail.
