# How to Add a New Edit Rule

Adding a rule is **one new file**. There is no registry to update, no `switch` to extend, no
engine change, and no configuration required to turn it on.

That is the whole point of the design: `ValidationEngine` receives `List<EditRule>` from Spring,
so any `@Component` implementing `EditRule` is discovered, evaluated, reported, and published to
the rule catalogue automatically.

---

## The short version

1. Create `src/main/java/io/github/wosunkwo/fafsa/rules/YourRule.java` implementing `EditRule`.
2. Annotate it `@Component`.
3. Write `src/test/java/io/github/wosunkwo/fafsa/rules/YourRuleTest.java`.
4. Run `./mvnw verify`.

That's it. Steps 5 and 6 below are optional polish.

---

## Step 1 — Write the rule

Create the class in `src/main/java/io/github/wosunkwo/fafsa/rules/`:

```java
package io.github.wosunkwo.fafsa.rules;

import io.github.wosunkwo.fafsa.domain.FafsaApplication;
import io.github.wosunkwo.fafsa.domain.Household;
import io.github.wosunkwo.fafsa.engine.EditRule;
import io.github.wosunkwo.fafsa.engine.Severity;
import io.github.wosunkwo.fafsa.engine.Violation;
import org.springframework.stereotype.Component;

import java.util.List;

/** EDIT-008 — a student in college must be counted in their own household. */
@Component
public class StudentCountedInCollegeRule implements EditRule {

    @Override
    public String id() {
        return "EDIT-008";
    }

    @Override
    public String description() {
        return "At least one household member must be attending college";
    }

    @Override
    public Severity defaultSeverity() {
        return Severity.ERROR;
    }

    @Override
    public List<Violation> evaluate(FafsaApplication application) {
        Household household = application.household();
        if (household == null || household.numberInCollege() == null) {
            return List.of();   // another rule owns the missing-data question
        }

        if (household.numberInCollege() < 1) {
            return List.of(Violation.of(
                    "household.numberInCollege",                       // field path
                    "At least one household member must be in college", // what is wrong
                    "The student counts towards this total"));          // how to fix it
        }

        return List.of();       // empty means the rule passed
    }
}
```

### The four required methods

| Method | Purpose |
|--------|---------|
| `id()` | Stable identifier. Appears in responses and is the configuration key. Use the next free `EDIT-NNN`. |
| `description()` | One line, in plain language. Published by `GET /api/v1/rules`. |
| `defaultSeverity()` | `ERROR` blocks the application, `WARNING` flags it for review, `INFO` is advisory. Overridable in configuration. |
| `evaluate()` | Returns violations. **An empty list means the rule passed.** |

---

## Step 2 — Conditional rules: override `appliesTo`

If a rule only makes sense for certain applications, say so explicitly rather than returning an
empty list:

```java
@Override
public boolean appliesTo(FafsaApplication application) {
    return application.maritalStatus() == MaritalStatus.MARRIED;
}
```

A rule that doesn't apply is reported with status `SKIPPED`. This matters: `SKIPPED` says the rule
had no opinion, while `PASSED` says it looked and was satisfied. Collapsing the two loses audit
information a reviewer may need.

---

## Step 3 — Severity: per-rule, or per-finding

Most rules return violations that inherit the rule's `defaultSeverity()`, and those are the ones
operators can retune from configuration.

When a single rule detects qualitatively different problems, pin the severity on the violation
itself using the four-argument factory:

```java
// Blocks: this application cannot proceed.
Violation.of("field", "message", "remediation");

// Flags: legal, but a human should look.
Violation.of("field", "message", "remediation", Severity.WARNING);
```

`StudentAgeRule` uses both — under 14 is an `ERROR`, while over 120 is a `WARNING`, because one is
disqualifying and the other is probably a typo.

---

## Step 4 — Write the test

Every rule gets a test class. Use `ApplicationBuilder`, which starts from a fully valid
application so each test perturbs exactly the field under examination:

```java
package io.github.wosunkwo.fafsa.rules;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static io.github.wosunkwo.fafsa.support.ApplicationBuilder.anApplication;
import static org.assertj.core.api.Assertions.assertThat;

class StudentCountedInCollegeRuleTest {

    private final StudentCountedInCollegeRule rule = new StudentCountedInCollegeRule();

    @Test
    @DisplayName("passes when someone is in college")
    void passesWithCollegeAttendee() {
        assertThat(rule.evaluate(anApplication().withHousehold(4, 1).build())).isEmpty();
    }

    @Test
    @DisplayName("fails when nobody is in college")
    void failsWithNoCollegeAttendee() {
        assertThat(rule.evaluate(anApplication().withHousehold(4, 0).build()))
                .singleElement()
                .satisfies(v -> assertThat(v.field()).isEqualTo("household.numberInCollege"));
    }

    @Test
    @DisplayName("reports missing data rather than throwing")
    void toleratesMissingHousehold() {
        assertThat(rule.evaluate(anApplication().withHousehold((Household) null).build()))
                .isEmpty();
    }

    @Test
    @DisplayName("publishes its identity for the catalogue and configuration")
    void exposesMetadata() {
        assertThat(rule.id()).isEqualTo("EDIT-008");
        assertThat(rule.description()).isNotBlank();
        assertThat(rule.defaultSeverity()).isEqualTo(Severity.ERROR);
    }
}
```

**Cover every branch.** The build fails below 90% line *and* branch coverage, so each `if` needs a
test on both sides. Check `target/site/jacoco/index.html` if the gate trips.

If your rule needs today's date, take a `Clock` in the constructor as `StudentAgeRule` does, and
inject a fixed one in tests. A rule calling `LocalDate.now()` directly cannot be tested at a
boundary and its tests will silently rot.

---

## Step 5 — Optionally add a smoke-test case

Append to `smoke-tests/test-cases.json` and the harness will exercise your rule against a
running service:

```json
{
  "name": "failure-nobody-in-college",
  "description": "A household with no college attendee cannot receive aid.",
  "category": "failure",
  "body": {
    "studentInfo": {
      "firstName": "Test", "lastName": "Case",
      "ssn": "234567891", "dateOfBirth": "2000-01-01"
    },
    "dependencyStatus": "independent",
    "maritalStatus": "single",
    "household": { "numberInHousehold": 4, "numberInCollege": 0 },
    "income": { "studentIncome": 1000 },
    "stateOfResidence": "CA"
  },
  "expect": {
    "status": 200,
    "overallStatus": "INVALID",
    "violationRuleIds": ["EDIT-008"]
  }
}
```

Then:

```bash
./mvnw spring-boot:run                            # in one terminal
./smoke-tests/run-api-tests.py --filter college   # in another
```

---

## Step 6 — Optionally set policy in configuration

A new rule is enabled at its `defaultSeverity()` with no configuration at all. Override only if
you need to:

```yaml
# src/main/resources/application.yml
fafsa:
  rules:
    EDIT-008:
      severity: WARNING   # roll out as advisory before enforcing it
      enabled: true
```

This is the recommended way to introduce a rule to production: ship it as a `WARNING`, watch how
often it fires, then promote it to `ERROR` with a configuration change rather than a release.

---

## Verify

```bash
./mvnw verify
```

The build compiles, runs every test, and enforces the coverage gate. Then confirm the rule is live:

```bash
curl -s http://localhost:8080/api/v1/rules | grep EDIT-008
```

If it appears there, the engine is applying it. Nothing else was needed.

---

## Rules of the road

The `EditRule` contract requires three properties. Breaking any of them breaks guarantees the rest
of the system depends on:

1. **Stateless.** Rules are singletons shared across concurrent requests. Instance fields that
   change per evaluation will corrupt results under load, and would make the parallel batch
   endpoint unsafe.

2. **Independent.** A rule must never read another rule's result. This is what makes evaluation
   order irrelevant and lets rules be understood one at a time. If two rules seem to need each
   other, that is usually one rule.

3. **Null-tolerant.** Any field may be absent. A missing value is either your rule's finding to
   report or another rule's business — never a `NullPointerException`. The engine will catch a
   thrown exception and record `SYSTEM_ERROR`, but that is a safety net, not a design.

One more convention worth following: **one question, one owner.** EDIT-003 owns whether a missing
parent income is a problem; EDIT-004 only judges amounts that were supplied. Asserting the same
fact in two rules is how they start contradicting each other the day one of them changes.
