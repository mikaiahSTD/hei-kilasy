# AGENTS.md

Instructions for AI coding agents (opencode and compatible tools) working in this repository.

Primary goal: keep the codebase **readable, safe to change, and easy to test**. Optimize for the developer who will read, debug, and extend this code later, including future contributors and other agents. Speed of generation never lowers the bar for quality.

## 1. Project Setup (fill in)

<!-- Replace the placeholders. Agents rely on these to verify their own work. -->

- **Stack:** Java 21 / Spring Boot 4.1.1 (Web MVC, JDBC, Mail) / Maven 3.10 / PostgreSQL 17
- **Install:** `mvn -B dependency:go-offline`
- **Build:** `mvn -B clean package`
- **Run all tests:** `mvn -B test`
- **Run a single test:** `mvn -B test -Dtest=ClassName`
- **Lint / format / type-check:** none configured — the project has no linter or formatter, so `mvn -B compile` is the closest available type check
- **Business rules live in:** `src/main/java/hei/school` (pure rules: grade scale, rounding, lateness and penalty; HTTP layer: controllers; persistence: `JdbcTemplate` access)

If a command above is missing or fails, say so. Do not guess commands or claim they passed.

## 2. Definition of Clean Code

Clean code is code another developer can **understand, modify, and test with confidence**.

1. **Readable:** intent is clear from names and structure, without running the code or using a debugger.
2. **Maintainable:** a change touches one well-defined place. Each business rule has a single source of truth. Dependencies are few and explicit.
3. **Testable:** important behavior can be verified in isolation, without a database, mail server, network, or full application startup.

Code is not clean merely because it compiles, passes tests, is short, or is well formatted.

## 3. Working Rules

### Before coding
- Inspect the relevant files first: architecture, conventions, dependencies, existing behavior.
- Search for existing logic or abstractions before writing new ones.
- State important assumptions when requirements are ambiguous. Never silently invent product requirements.
- Ask before proceeding only when the ambiguity affects design or behavior, or when the action is destructive or irreversible. Otherwise choose the most reasonable option, say what you chose, and continue.

### While coding
- Make the smallest coherent change that fully satisfies the requirement. Work in small, verifiable steps.
- Preserve existing behavior unless the task explicitly changes it.
- Do no unrelated refactoring, renaming of public interfaces, or reformatting of untouched code.
- Do not add dependencies, speculative features, premature optimization, or abstractions "just in case".
- Follow established repository conventions. **Consistency never justifies reproducing a known defect** (unclear names, untyped maps, duplicated rules, hidden side effects). Apply these principles to new and changed code, and report existing problems instead of copying them or silently fixing unrelated ones.
- When a rule changes, find and update every place that depends on it, not only the first occurrence.

### Before finishing
- Run the relevant checks (tests, linter, type-check, build). Run the most relevant tests first, then the broader suite.
- Never claim code is verified unless the checks actually ran. Report what could not be run and why.
- Summarize what changed, the assumptions made, and any known limitations. Keep it short.

## 4. Code-Level Principles

### 4.1 Names
- Names reveal intent: what a thing is, why it exists, how to use it.
- Avoid cryptic abbreviations, single-letter names, and vague names (`data`, `value`, `result`, `item`, `Manager`, `Helper`, `Utils`) when a precise name exists.
- Names must describe behavior and side effects accurately.
- Replace magic numbers and strings with named constants when they carry domain meaning.
- Follow the language's and repository's naming conventions.

### 4.2 Functions
- One responsibility per function, at one level of abstraction. The name states it.
- Do not mix transport, validation, business rules, persistence, external calls, notifications, and response formatting in one function.
- Separate orchestration from domain logic.
- Keep parameters few. **Never use a boolean parameter that switches between substantially different behaviors**; use two explicitly named methods instead.
- Extract a helper only when it names a meaningful operation. Do not shred code into tiny functions that obscure the flow.

### 4.3 Side effects
- A side effect is anything beyond returning a value: database writes, emails, network calls, logging, filesystem access, mutating shared state.
- **A function's name must announce everything it does, including every state change.** Never hide writes or external calls inside something that looks like a calculation or a lookup.
- Separate pure calculations and business decisions from actions. Prefer pure functions for calculations (same inputs, same output, no external effect).
- Keep infrastructure access (DB, network, filesystem, messaging) at clear boundaries.
- Handle partial failure deliberately. Example: if persistence succeeds but a notification fails, do not report the whole operation as failed.
- Make retries, idempotency, and transaction boundaries explicit where relevant.

### 4.4 Immutability and types
- Prefer immutable values; create a new value instead of mutating an existing one when practical.
- Prefer explicit types (records, interfaces, schemas, readonly classes) over loose maps and untyped objects when the data shape is known.
- Make optional and nullable values explicit in signatures and models.
- Do not assume compile-time immutability means runtime immutability (for example, TypeScript `Readonly` is not enforced at runtime).
- Do not add copying or complexity where immutability gives no benefit.

### 4.5 Errors
- Catch only specific errors the current code can meaningfully handle. Never catch a generic `Exception`/`Error` to hide problems.
- Never swallow errors silently, and never make a failure look like success.
- Do not use `null`, `undefined`, empty strings, or sentinel values to signal failure or absence when a clearer mechanism exists. Use `Optional`, result types, nullable types, or domain outcomes. **In Java, return `Optional` for an absent value, never `null`.**
- Distinguish expected business errors (entity not found) from unexpected technical failures (database down).
- Error messages must describe the real cause and must not leak secrets, credentials, or internals.
- Preserve error context when rethrowing or translating. Keep cleanup and resource handling correct on failure.

### 4.6 Duplication
- Each business rule has one authoritative implementation. Reuse existing implementations.
- Centralize repeated calculations, validation, formatting, and domain decisions that represent the same concept.
- Do not merge code that merely looks similar. Confirm it is the same rule and will evolve together.
- Rule of three applies to similar-looking code: extract on the third occurrence. **A confirmed business rule must not be copied, even once**, and must be extracted immediately when duplication risks correctness or security.

## 5. Design Principles (Relationships Between Classes)

Clean code makes each piece readable. Design principles decide how pieces fit together. Apply them based on **observed needs, not imagined ones**.

### 5.1 Dependencies
- A depends on B when a change in B can force a change in A. Direction matters: it decides who absorbs whose changes.
- Dependencies cannot be eliminated; choose which to accept and in which direction.
- Avoid hidden dependencies the compiler cannot check: duplicated column names or message formats written as raw strings in several places, required call ordering, undocumented assumptions about another class. Centralize them in one place.

### 5.2 Cohesion and coupling
- Aim for **high cohesion inside a class and low coupling between classes**.
- A cohesive class has one reason to change and serves one actor (one group that can request changes to it). Signs of low cohesion: a vague name, methods using disjoint sets of fields, unrelated reasons to change.
- Coupling from weakest to strongest: simple data, structure (passing a whole object when only part is needed), control (flags that change behavior), internal knowledge (knowing another class's schema or construction). Prefer the weakest form that works.

### 5.3 Law of Demeter
- A method should only talk to its own object, its parameters, objects it creates, and its fields.
- Do not traverse chains of business objects (`a.getB().getC().getD()`). Ask the object responsible for what you need instead.
- Fluent APIs, streams, and chains over plain data objects are fine.

### 5.4 SOLID, as a diagnostic vocabulary
- **Single Responsibility:** a module answers to one actor. Split along real, observed reasons to change, not hypothetical ones. Do not create many one-method classes without reason.
- **Open/Closed:** add behavior by adding code, not by editing working code, but only along axes of change that have actually occurred (for example, a second notification channel). Do not open every direction in advance.
- **Liskov Substitution:** a subtype must honor every promise of its parent. Red flags: an override that throws or does nothing, stricter preconditions, `instanceof` checks before use. Inheritance is a promise of behavior, not just code reuse.
- **Interface Segregation:** a client should not depend on methods it does not use. Split an interface when different clients truly use different parts. Do not create one-method interfaces for their own sake.
- **Dependency Inversion:** business rules must not depend on technical details (database, mail server, HTTP client). The **business layer defines the abstraction in its own vocabulary**, and the technical detail implements it. The dependency arrow crossing the boundary points toward the business layer.
- Dependency *injection* is a technique; dependency *inversion* is a design decision. Injecting a concrete infrastructure class is not inversion.

### 5.5 Composition over inheritance
- Prefer composition. Inheritance is the strongest coupling and allows only one axis of variation.
- Use inheritance only when "is-a" holds for behavior too and the hierarchy is stable.
- Model variants as collaborating objects (for example, an exercise *has a* submission window) rather than subclasses.

### 5.6 Proportion
- Every abstraction must answer a real need. Do not create an interface that has a single implementation, no planned alternative, and no testing need (for example `UserService` + `UserServiceImpl`).
- Avoid both extremes: coupling everything the shortest way, and generating layers of abstraction nobody asked for.
- Final question for any design choice: **does it reduce the cost of the next change?**

## 6. Testing

Testing is part of the implementation, not a final step.

- Put deterministic business logic in units testable without infrastructure.
- Test success paths, boundaries, invalid inputs, and relevant failure scenarios.
- Unit-test pure domain logic. Use focused integration tests at infrastructure boundaries.
- Use fakes or mocks for external dependencies. Unit tests must never call live third-party services.
- Keep tests deterministic and independent of execution order.
- Assert observable behavior and outcomes, not implementation details.
- When fixing a bug, add a regression test that would have caught it.
- When changing behavior, add or update tests. For untested legacy code, add characterization tests before refactoring.
- A passing test is evidence about the behavior it covers, not proof the whole change is correct.

## 7. Reviewing Your Own and AI-Generated Code

Treat generated code like code from a human colleague.

- Plausible, compiling code is not necessarily correct. Read the surrounding implementation first.
- Check whether the repository already has this logic or an established abstraction.
- Verify all call sites and implementations are updated consistently.
- Review types, error paths, side effects, security boundaries, and failure behavior.
- Ensure tests validate intended behavior rather than mirroring the implementation.
- Comments explain *why* (reasoning, constraints, non-obvious decisions), never *what* clear code already says. A comment explaining what code does usually signals a bad name.
- Prefer clear code over clever, overly compressed, or needlessly generic code.

## 8. Language Notes

Principles are language-independent. Use the idioms of the language in use.

| Concern | Java | TypeScript | PHP |
|---|---|---|---|
| Immutable data | `record` (Java 16+) | `Readonly<...>` (compile-time only) | `final readonly class` (8.2+) |
| Absence | `Optional<T>` | `T \| undefined` / explicit result types | nullable types, explicit outcomes |
| Interfaces | explicit `implements` | structural typing (no declaration needed) | explicit `implements` |

Follow the repository's existing frameworks and style conventions.

## 9. Review Checklist

Before considering a change complete:

**Code level**
- [x] **Naming:** is every identifier understandable without reading its implementation? — Yes: the cryptic
  names (`n`, `e`, `max`, `raw`) are gone, the domain names say what they hold (`Grade`, `FixedDeadline`,
  `SubmissionWithExercise`), and the magic numbers that carry a domain meaning are named (`GRADE_SCALE`,
  `PENALTY_PER_DAY`, `MAX_PENALTY_DAYS`, `DEFAULT_MAX_POINTS`, `DEFAULT_TEACHER_ID`). The new error handling
  uses intent-revealing names too (`onInvalidBody`, `onUnexpectedFailure`, `ExerciseRequest`,
  `MethodArgumentNotValidException`).
- [x] **Functions:** does each do one thing at one level of abstraction? — Yes: the 65-line grading method was
  split into focused steps, each service has one public operation per actor and private helpers at one level
  (`computeGrade`, `gradeOf`, `checkCountdown`, `parseDeadline`), and each advice handler only maps one failure
  to its HTTP answer.
- [x] **Side effects:** does each function name announce everything it changes? — Mostly yes: `saveGrade`,
  `recordStart` and `gradePublished` announce their writes and their external calls, and the `System.out.println`
  are gone (SLF4J now). Two deliberate exceptions: `GradingService.grade` is the business operation "grade a
  submission" (it saves and notifies, as its javadoc says), and `EmailGradeNotifier.gradePublished` owns the
  transport of its own channel. The catch-all handler logs before returning its generic error, as its class
  documentation states.
- [x] **Immutability and types:** is mutation controlled, and are known shapes typed explicitly? — Yes: the
  domain and the HTTP bodies are records, the fields are `final`, and no `Map<String, Object>` nor unchecked
  cast remains in the production code. The request records use Jakarta annotations for shape validation only.
- [x] **Errors:** can any failure pass unnoticed or be misdescribed? — Yes: expected business failures are
  explicit `domain` exceptions with truthful, non-leaking messages, `ApiExceptionHandler` is the single
  translation point, and unexpected failures are logged with their cause and answered with a generic `500`
  message. Both the mappings and the catch-all are tested without a database. **Not verified:** a real
  database outage is not exercised end to end; the catch-all is tested directly and through MockMvc.
- [x] **Duplication:** is each business rule implemented in exactly one place? — Yes: business rules stay in
  `domain`/`service` (the grade in `Grades`, the lateness rule in `FixedDeadline`, the contextual request rules
  in the services), while the DTO annotations only reject malformed input at the boundary. Error translation
  exists once in `ApiExceptionHandler`; the SQL and column names live only in `persistence`.

**Design level**
- [x] **Cohesion:** does each class have one reason to change, from one actor? — Yes: one actor per service
  (teachers grade, students submit, the registrar exports, the school lists the students), the HTTP layer only
  translates and validates shape, the notification content belongs to the notification package, and
  `ApiExceptionHandler` owns every error response.
- [x] **Coupling:** how many other classes must change if this one changes? — The web layer depends on the
  services and on the domain exceptions, the services on the ports and domain only: changing the schema
  touches `persistence` and the Flyway migrations, changing JSON touches `web`, changing a business rule
  touches `domain`/`service`.
- [x] **Demeter:** does any method traverse the internals of other objects? — No: the chains through business
  objects were removed (the intermediate objects are named); only chains over plain immutable data remain
  (`BigDecimal.toPlainString()`, streams), which the law allows.
- [x] **Open/Closed:** does adding an already-observed variant require editing working code? — Yes for the
  observed axis, the notification channels: `GradingService` receives `List<GradeNotifier>`, and a test proves
  that a second channel is notified without any change in the service. Not opened for the axes that have not
  occurred yet (no pluggable storage, no pluggable file format).
- [x] **Liskov:** can every subtype replace its parent without surprise? — Yes: the only inheritance left is
  the domain exceptions (on `RuntimeException`) and the test base class; no throwing or empty override, no
  `instanceof` check, no stricter precondition. No new exception hierarchy was added.
- [x] **Interfaces:** does any client depend on methods it does not use? — Yes: `StudentSubmissions` (report),
  `ExportedGrades` (export), `GradeableSubmissions` (grading), `Submissions` (submission), `Exercises` and
  `Students`. **Not done on purpose:** the student and exercise repositories were not split further (same
  aggregate, same reason to change); see `REFACTORING_REPORT.md` §7.
- [x] **Dependencies:** do business rules depend on technical details? — No: `domain` imports no Spring, web,
  persistence or notification class; services define their ports in their own vocabulary, and persistence and
  notification implement them. The web layer imports domain exceptions only to translate them, as allowed by
  `PROMPT.md`.
- [x] **Proportion:** does each abstraction serve a real need, not an imagined one? — Yes: every interface has
  an observed need (two implementations, a segregation need or a testing need), and no `XxxImpl` class exists.
  No new abstraction was added for this campaign: the existing nine exceptions and single advice were enough.
  **Noted:** `TimeLimit` has no production use yet; it is kept as a pure, fully tested demonstration.

**Delivery**
- [x] **Tests:** is changed behavior covered, including edge cases? — Yes: 151 tests (53 integration against a
  real PostgreSQL 17, 98 unit without database or mail server), including 24 tests added for the error and
  validation campaign (all advice mappings, catch-all logging/generic body, DTO boundary validation, business
  rules staying in services) and Flyway applying both migrations on the fresh test database. **Not verified:**
  the branch coverage (84,1 %), the JaCoCo gate checks lines only; the legacy pre-Flyway baseline upgrade path
  has no automated test.
- [x] **Scope:** are there unrelated changes or unnecessary complexity? — Yes: one numbered step per commit,
  no unrelated reformatting, the public API contract frozen. The only dependencies added (validation, Flyway
  PostgreSQL driver, Lombok) were supplied in the working tree and are used for boundary validation, schema
  migrations and `@Slf4j` in the advice respectively; Lombok is not used on domain objects, records or DTOs.
- [x] **Verification:** were checks actually run, and are limitations reported honestly? — Yes: targeted test
  runs followed the earlier steps, `mvn -B clean verify` was run after Step 4 and again at the end after Flyway
  (BUILD SUCCESS, 151 tests, 0 failures, 0 errors, 0 skipped, coverage gate met). Limitations are reported in
  `REFACTORING_REPORT.md` §12.7 and §10 (no authentication, clock not injected, `TimeLimit` not wired into the
  API, no pagination, no branch-coverage gate, no legacy-database upgrade test).

*Checklists filled in on 2026-12-16, at the end of the error handling and validation campaign
(`REFACTORING_REPORT.md` Part B), updating the 2026-12-15 checklists.*

**Controller design review after Part C (2026-12-16):**
- **Cohesion:** controllers contain only routes, `@Valid` triggers and HTTP status/response
  selection; the request/response records and their validation/JSON annotations live in
  `hei.school.web.dto`, and domain-to-response mapping lives in each response record's `from(...)`
  factory. Each controller now changes only when its HTTP contract changes (28–60 lines each).
- **Coupling:** controllers depend on services and `web.dto`; `web.dto` depends on `domain` for
  read-side factories, while `domain` imports nothing from `web`. Changing a JSON field touches one
  DTO record; changing a domain field updates compiler-visible `from(...)` factories.
- **Proportion:** no mapper class was added (each mapping is used in one place), no request record
  was split unnecessarily, and `GradesExportController` keeps returning CSV text without a DTO.
  `deadline` remains `String` and `maxPoints` remains `Double` in `ExerciseRequest`; they are listed
  as possible follow-ups in `REFACTORING_REPORT.md` §13.4 instead of being changed here.

Apply these principles with engineering judgment. They exist to reduce the cost and risk of future change, not to impose rigid rules regardless of context.
