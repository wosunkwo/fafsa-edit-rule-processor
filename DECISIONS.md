# Design Decisions

Reasoning behind the FAFSA Edit Rule Processor: what I chose, what I traded away, and what would
change my mind. The brief left several questions open on purpose; each is answered below.

**Time spent:** approximately 2 hours, including tests and documentation.

---

## 1. Rule representation: typed Java rules, externalized policy

**Decision.** Each rule is a Spring `@Component` implementing a single interface. Spring injects
`List<EditRule>` into the engine, so adding a rule means adding one class — no registry to update,
no engine change, no wiring.

```java
public interface EditRule {
    String id();
    String description();
    Severity defaultSeverity();
    default boolean appliesTo(FafsaApplication application) { return true; }
    List<Violation> evaluate(FafsaApplication application);
}
```

Rule *logic* stays compiled and unit-tested. Rule *policy* — enabled, severity — lives in
`application.yml` under `fafsa.rules.*`, bound through `@ConfigurationProperties`.

**Why this split.** The brief says rules change during the year and must be applied *accurately*.
Those pull in opposite directions, and the split resolves them by asking what actually changes.
In practice a mid-year change is far more often "stop blocking on this edit" or "downgrade it to a
warning" than "here is a brand-new predicate". The first kind needs to be fast and low-risk, so
it's configuration. The second kind deserves a code review and a test, so it's code.

**What I gave up.** Authoring a genuinely new rule still requires a deploy.

**What would change my mind.** If non-engineers needed to author new predicates weekly, I'd add a
DSL behind this same interface — the seam already exists, since nothing outside `EditRule` knows
how a rule is implemented.

---

## 2. Rule priority and ordering: order cannot matter

**Decision.** Rules are pure functions of the application. They never read another rule's result,
so there is no priority graph and no ordering to maintain. `ValidationEngineTest` pins this with a
test asserting the same verdict when rules are registered in reverse.

**Why.** Ordering constraints are a maintenance tax that compounds: every new rule has to be
placed in an implicit sequence nobody wrote down. Making rules independent removes the question
rather than answering it, and buys two things for free — safe parallel batch evaluation, and rules
that can be understood one at a time.

Results *are* sorted by rule id before being returned, but that is presentation only: stable,
diffable responses. Evaluation order carries no meaning.

---

## 3. Error handling: collect everything, never stop at the first failure

**Decision.** Every applicable rule runs, and every violation is reported in one response.

**Why.** Fail-fast would mean an applicant fixes one error, resubmits, and discovers the next —
turning a single correction cycle into six. Real FAFSA processing returns all comment codes at
once for exactly this reason. The cost is negligible: rules are in-memory predicates with no I/O,
so running all eight costs no more than running one.

The same reasoning applies within a rule. EDIT-004 reports both a negative student income *and* a
negative parent income rather than stopping at the first.

---

## 4. Rule conflicts: prevented structurally, not resolved at runtime

**Decision.** No conflict-resolution machinery. Instead, each fact is asserted in exactly one
place:

- EDIT-007 checks spouse details are **present**; EDIT-002 checks a supplied SSN is **well-formed**.
- EDIT-003 owns whether a missing parent income is a problem; EDIT-004 only judges amounts that
  were actually supplied, and stays silent on nulls.

**Why.** Two rules that can disagree are a bug waiting for the day one of them changes. A conflict
*resolver* would let the contradiction exist and then paper over it. Assigning each question a
single owner means the contradiction cannot arise.

Multiple rules may still flag the same *field* — that's legitimate, and each violation carries its
own `ruleId` so the caller can tell them apart.

---

## 5. Severity: three levels, because two lose real information

**Decision.** `ERROR` (blocks), `WARNING` (accepted, flagged for review), `INFO`. Overall status
rolls up to `VALID`, `VALID_WITH_WARNINGS`, or `INVALID`.

**Why.** "Accepted, but somebody should look at this" is a real and common outcome in aid
processing, and a boolean valid/invalid destroys it. Two concrete cases:

- A student aged 121 is *possible* but almost certainly a typo. Rejecting is wrong; ignoring is
  worse. Flag it.
- An SSN of `000000000` is nine digits, so it passes the format rule — but the SSA never issues
  it, which usually means someone typed filler to get past a form.

Warnings also give operations a safety valve: an edit causing mass false rejections can be
downgraded to `WARNING` in configuration in seconds, rather than being switched off entirely and
losing the signal.

**Scope disclosure — these warning conditions are mine, not the brief's.** Three rules emit a
`WARNING` for a condition the requirements never specified: an implausible age over 120
(EDIT-001), an SSN the SSA would never issue (EDIT-002), and a dependent reporting exactly zero
parent income (EDIT-003). The seven required rules themselves behave exactly as written — these
warnings add information and never change a required verdict.

I added them because the brief asked me to decide how violations are categorized, and a severity
model in which every rule is `ERROR` answers that question with dead code: `WARNING`,
`VALID_WITH_WARNINGS`, and the entire roll-up would be unreachable. Demonstrating a three-tier
model requires something in the middle tier.

**On a real project I would not do this.** Inventing validation conditions in financial-aid
software — where a wrong edit means a real applicant is wrongly flagged or wrongly cleared — is
not a developer's call to make alone. I would take these three to the project SMEs and business
owners, get the thresholds and the severity assignments confirmed in writing, and implement only
what came back signed off. Here, with no SME to consult and an explicit instruction to make and
document my own judgment calls, I made them and am flagging them rather than leaving a reviewer
to discover them.

---

## 6. Conditional rules: `SKIPPED` is not `PASSED`

**Decision.** Conditional rules declare `appliesTo()`, and rules that don't apply are reported
with status `SKIPPED` rather than omitted from the response.

**Why.** "This rule examined the application and was satisfied" and "this rule had no opinion" are
different claims, and collapsing them loses audit information. In a compliance setting a reviewer
should be able to see that an edit was considered — inferring it from absence is guesswork. The
same reasoning applies to `DISABLED`: a suppressed rule still appears, so the report remains a
complete record of what was applied.

---

## 7. An invalid application is a successful request

**Decision.** Validation returns `200 OK` with an `INVALID` report. `400` is reserved for input
the service could not read at all.

**Why.** The service was asked whether an application is valid and answered. The answer being "no"
is a business outcome, not a protocol error. Returning `400` for business violations forces every
client to parse error bodies just to distinguish "your data is wrong" from "your request is
wrong", and makes HTTP error-rate monitoring useless — a spike in `4xx` would mean applicants are
making ordinary mistakes rather than something being broken.

**A `400` says where, never what.** The problem detail carries the line and column the parser
stopped at, as RFC 9457 extension members:

```json
{ "title": "Malformed request body", "status": 400, "line": 13, "column": 27 }
```

This was added after a malformed body — one missing closing quote in a nested object — produced
only "check that the JSON is well formed". That is not a usable answer for a 40-line payload; the
caller is left bisecting their own request. Jackson knows the exact position, and the original
handler discarded it.

What it still refuses to return is Jackson's own message, because that message *quotes the text it
choked on*, and in this service that text is applicant data — names and SSNs. Echoing it would put
PII in the response body and from there into the caller's logs and any error-tracking service they
use. A line and column describe the request's shape rather than its contents, which is what makes
them safe to hand back. `ApiExceptionHandler` reads only `getLineNr()` and `getColumnNr()`, never
`JsonLocation.toString()` or its content reference, both of which can embed a source snippet; a
test asserts the response contains no body content, so the property is pinned rather than merely
intended.

Position is omitted rather than faked when Jackson reports none — a missing body has no line 0.

---

## 8. Resilience: one bad rule cannot fail an application

**Decision.** The engine wraps each rule in a try/catch, records a failure as `SYSTEM_ERROR`, and
continues with the rest.

**Why.** With rules added throughout the year, a defect in a new edit is a question of when. The
blast radius should be one rule's result, not every application submitted that day. The failure
stays visible — logged with full stack trace, and surfaced in the response as `SYSTEM_ERROR`
rather than silently swallowed.

---

## 9. Performance

Rules are stateless singletons doing in-memory field comparisons with no I/O, no reflection, and
no regex backtracking risk. Cost is `O(rules)` per application, and validating one application
takes well under a millisecond.

The batch endpoint uses `parallelStream()`, which is safe **only** because rules are stateless and
independent — the same property from decision 2. It is capped at 1000 applications so one request
can't exhaust memory.

If throughput ever became the binding constraint, the fix is horizontal: the service holds no
per-request state, so instances scale out freely. I did not add caching — there is nothing
expensive to cache.

---

## 10. Testing strategy

127 tests, 100% line and branch coverage, with the build failing below 90% (`jacoco:check` bound
to `verify`).

The layers are deliberately separate:

- **Rule tests** treat each rule as a pure function — boundaries, missing data, severity tiers.
- **Engine tests** use purpose-built *fake* rules, not the real eight. The engine's job is
  orchestration, so testing it against real business rules would couple two concerns and make
  every rule change a potential engine-test failure.
- **API tests** run the full Spring context against **the brief's own two sample payloads**,
  asserting the invalid one yields exactly the seven documented violations.
- **Configuration tests** prove a rule can be disabled or downgraded from YAML alone.

Two details worth noting. `StudentAgeRule` takes an injected `Clock`, so birthday-boundary tests
are deterministic — a test using `LocalDate.now()` would silently start failing years later. And
the coverage gate excludes the boot class and the domain records, which are data with no branches;
including them would inflate the number without testing anything.

---

## 11. EDIT-008: a completeness rule rather than a "missing" severity

This one is a bug fix, and I am recording it because how it was found matters as much as the fix.

**Why an eighth rule when the brief listed seven.** The brief specified seven edits and said "some
ambiguity is intentional — use your best judgment and document your assumptions." Required-field
presence is one of those intentional gaps: the brief defines what each field must *contain* without
ever saying which fields must be *answered*. Two readings are available. The narrow one implements
exactly seven edits and treats an unanswered question as nothing to report. The broader one says a
validator whose job is to decide whether an application can be accepted cannot return `VALID` for
an application that is missing answers it needs.

I took the broader reading, for a reason that is specific rather than general: under the narrow
reading the seven specified edits **do not hold**. EDIT-003 says parent income is required for a
dependent student, but with no `dependencyStatus` supplied it never ran, so the requirement it
states was not enforced. Declining to validate presence did not leave the seven rules intact — it
quietly punched a hole in two of them. Adding EDIT-008 is what makes the specified edits mean what
they say.

Two things kept the judgment call narrow. It only claims fields **no specified rule already owns**,
so it adds no opinion the brief did not already imply — nothing here invents a threshold or a
business condition, unlike the `WARNING` conditions in §5 which genuinely do. And it is one
`@Component`, disableable from `application.yml` with `fafsa.rules.EDIT-008.enabled=false`, so a
reviewer who prefers the narrow reading can switch it off and get the original seven-rule behaviour
back without touching code. That is the cheapest possible way to disagree with me.

**On a real project** this is a question for the business owner, not the developer: "is a blank
dependency status a rejection or a request for more information?" is policy, not engineering. I
would ask. With no SME available and an explicit instruction to use judgment and document it, I
made the call in the direction that fails safe and wrote down how to reverse it.

**The bug.** Six of the seven original rules report their own missing field, so absence looked
well covered. But two fields had no owner: `dependencyStatus` and `maritalStatus`. Those are
exactly the fields the conditional edits gate on in `appliesTo`, so omitting one did not produce a
violation — it made the rule it gated report `SKIPPED`:

| Request | Before | After |
|---|---|---|
| `dependencyStatus: DEPENDENT`, no parent income | `INVALID` | `INVALID` |
| `dependencyStatus` omitted, no parent income | **`VALID`** | `INVALID` |
| `maritalStatus` omitted, no spouse info | **`VALID`** | `INVALID` |

Dropping a single field was enough to make a materially incomplete application pass clean. That is
a fail-open, and the wrong direction to fail when the output decides eligibility for federal aid.
The comment in `DependentParentIncomeRule` — "an unstated dependency status is not this rule's
problem to report" — was reasonable in isolation; it assumed some other rule owned the field, and
none did. `income.studentIncome` and the student's first and last name were unowned for the same
reason.

**Why not a new severity level.** The obvious-looking fix is a `MISSING` severity. I rejected it:

- Severity answers *how much does this matter*; "missing" answers *what kind of finding is this*.
  Collapsing the two makes neither expressible.
- A third value has no defined behaviour in the overall-status calculation — `VALID_WITH_MISSING`
  would have to be invented alongside it.
- It is redundant. A missing required field is already an `ERROR` and a missing advisory one a
  `WARNING`, which is what the existing rules do.
- It breaks the configuration story in §1, where severity is the dial an operator turns. Nobody
  wants to downgrade an entire *category* to a warning.

The gap was field **ownership**, not a missing severity, so the fix is a rule that owns the
orphaned fields. It cost one `@Component` and no engine change, which is the extensibility claim in
§1 being paid out on a real defect rather than a hypothetical one.

**Scope boundaries.** EDIT-008 checks only fields no other rule owns — duplicating a check is how
two rules come to disagree. Spouse details stay with EDIT-007, which already requires a married
student's spouse first name, last name, and SSN. `applicationId` is deliberately *not* required,
per Assumption 1: the submitting system assigns it for correlation, and the brief's own samples
omit it, so requiring it would reject them.

**Reporting shape.** Violations name the leaf field (`studentInfo.firstName`) even when the parent
object is absent entirely, matching EDIT-001 through EDIT-003. An applicant needs to know which
answer is missing, not which JSON object is.

**Note on `SKIPPED`.** EDIT-003 still reports `SKIPPED` when dependency status is absent. That is
correct and now safe: the reason it skipped is itself reported as a violation, so `SKIPPED` can no
longer hide a rule that should have fired.

---

## Alternatives considered

Each of these is a legitimate tool that solves a problem this system does not have at eight
independent rules.

**Rule DSL / SpEL-backed config rules.** Rules as interpreted data
(`when: "household.numberInCollege > household.numberInHousehold"`) so policy staff edit them
without a deploy. *Rejected:* it loses the compiler — a typo in a field path fails at runtime on a
live applicant rather than at build time. Expression strings can't be unit-tested or debugged like
classes, and their branch coverage is unmeasurable, which conflicts directly with a 90% branch
target. *Adopted compromise:* the logic/policy split in decision 1. *Would revisit if:*
non-engineers needed to author new rules weekly.

**Drools.** Red Hat's business rules engine — `.drl` rule language, Rete pattern matching, common
in government and insurance Java. *Rejected:* a heavy dependency, a second language in code
review, and its own tooling, for eight rules. Rete pays off when rules chain and re-fire against
changing facts; these are eight pure functions over one immutable object, where a plain loop is
faster and more obvious. *Would revisit if:* the rule set reached the low hundreds with genuine
interdependencies.

**Chain of Responsibility.** *Rejected:* wrong shape. It is built to **stop** at the first handler
that matches, but the requirement is to run every rule and collect everything (decision 3). It
also reintroduces exactly the ordering coupling decision 2 removes.

**Builder / Lombok `@Builder`.** *Rejected in production code:* records already provide
immutability, `equals`/`hashCode`/`toString`, and readable construction with no dependencies;
Lombok would add an annotation processor and IDE-plugin requirements for a reviewer, to save
keystrokes on five-field objects. *Adopted where it pays:* a hand-written `ApplicationBuilder` in
`src/test`, which keeps ~30 near-identical rule tests readable at no cost to production code.

---

## Assumptions

1. **`applicationId` is optional.** The brief's samples omit it. It's accepted when supplied and
   echoed into the report for correlation.
2. **Missing business data is a finding, not a parse error.** Every domain field is nullable, so
   an applicant who omits their income gets an actionable message rather than an opaque `400`.
3. **An unanswered required question is a violation, not silence.** The brief specifies what fields
   must contain, not which must be answered; EDIT-008 fills that gap. Without it the specified
   edits do not hold — an omitted `dependencyStatus` stopped EDIT-003 from ever running. Disableable
   via `fafsa.rules.EDIT-008.enabled=false` for anyone who reads the brief more narrowly. See §11.
4. **US territories count as valid states.** Their residents are eligible for federal aid; a
   50-state list would wrongly reject real applicants from Puerto Rico and Guam.
5. **Casing and surrounding whitespace are not business errors.** `"ca"` is the same answer as
   `"CA"`, and `"married"` the same as `"MARRIED"`. Treating presentation as a violation generates
   noise that hides genuine problems.
6. **Age is computed in UTC.** Sufficient here; a real deployment would pin the aid-year time zone,
   which is why the `Clock` is injected rather than read statically.
7. **No persistence.** The brief asks for validation, not storage. Adding a database would mean
   schema, migrations, and transactions without serving a stated requirement.

---

## What I would add next

In rough priority order:

1. **OpenAPI specification** (`springdoc-openapi`) — generated from the controllers, so client
   teams get a contract that cannot drift from the implementation.
2. **Micrometer counters** per rule id and severity. Knowing *which* edit fires most is what tells
   you a form is confusing or an edit is miscalibrated; the timing logs are only a start.
3. **Correlation IDs** through MDC, so a single application's journey is traceable across services.
4. **Rule versioning and effective dates.** Aid rules change between award years, and reprocessing
   an old application should apply the edits in force when it was submitted. This is the largest
   real gap, and the one I would tackle first in production.
5. **Property-based tests** (jqwik) over the numeric rules, to probe boundaries I didn't think to
   enumerate by hand.
