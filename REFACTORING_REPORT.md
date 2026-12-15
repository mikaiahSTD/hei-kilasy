# Kilasy refactoring report

Refactoring of the Kilasy application (Java 21 / Spring Boot 4.1.1 / JDBC / PostgreSQL) following
`PROMPT.md`: Stage 1 (clean code) then Stage 2 (design).

This document is written incrementally: the baseline is recorded in Step 0.1, the diagnosis in Step 2.1,
and the final summary in Step 5.1.

---

## Baseline (Step 0.1)

### Environment

| Tool | Version |
| --- | --- |
| JDK | OpenJDK 21.0.11 (Microsoft) |
| Maven | 3.10.1 |
| Docker | 29.4.1 (server available, `postgres:17` image already pulled) |

### Build and tests before the refactoring

Command run: `mvn -B clean verify`

Result: **BUILD SUCCESS**, but **no test existed at all** (`No tests to run.` for both Surefire and
Failsafe). The application had 7 production classes and no `src/test` directory.

Consequences of that baseline:

- no safety net: every behaviour was unguarded by an executable specification;
- the real mail sender (`JavaMailSender` → Mailpit on `localhost:1025`) was used in the grading
  request path, so any test of the grading endpoint needed a mail server;
- the database was only reachable through a running PostgreSQL instance (`docker compose up -d`).

### Starting point of the working tree

Before Step 0.1 the working tree already contained an uncommitted `pom.xml` change (not made by me)
adding the test tooling: `spring-boot-starter-test`, `spring-boot-starter-webmvc-test`,
`spring-boot-testcontainers`, `testcontainers-postgresql`, `testcontainers-junit-jupiter`,
`greenmail-junit5`, plus the Surefire, Failsafe and JaCoCo (70 % line coverage gate) plugins.
These changes are required by Step 1.1 (there is no test tooling without them), so they are
committed together with the characterization tests.

---

## Step 1.1 — Safety net (characterization tests)

48 tests, all green on the untouched production code (`mvn -B clean verify`, JaCoCo line coverage
gate met).

| Test class | Tests | What it locks |
| --- | --- | --- |
| `GradingEndpointCharacterizationTest` | 11 | status and JSON body of `PUT /submissions/{id}/grade`, validation errors, late penalty (10 % per started day, capped at 50 %), conversion to the scale of 20, saved points and feedback, email content (recipient, subject, body), 404 on an unknown submission |
| `SubmissionEndpointCharacterizationTest` | 12 | `POST /exercises/{id}/submissions` (201 body shape, late message, missing student, empty submission, non-GitHub link, unknown exercise, unknown student, duplicate) and `GET /submissions/{id}` (graded, late, not graded yet, unknown) |
| `GradeReportCharacterizationTest` | 5 | `GET /students/{id}/transcript`: student header, five exercise lines, shape of a graded and of a missing line, average, half-up rounding, 404 on an unknown student |
| `CsvExportCharacterizationTest` | 7 | `GET /exports/grades.csv`: headers, one line per submission, grade of a graded submission, empty grade of an ungraded one, late flag, and the **current behaviour**: the export truncates the grade (`13,7`) where the transcript rounds it half-up (`13,8`) |
| `ExerciseCharacterizationTest` | 13 | `POST /exercises` (creation, title required, deadline or duration required, malformed deadline, non-string deadline, past deadline, non-positive duration, non-positive scale) and the timed exercises (`POST /exercises/{id}/start`, countdown, submission refused before the start, submission refused after the time is over) |

Test tooling:

- a real PostgreSQL started by Testcontainers (production `schema.sql` and `data.sql`), because the
  application uses joins, `::date` casts and `ON CONFLICT` that no in-memory database reproduces
  faithfully;
- `JavaMailSender` replaced by a Mockito mock (`@MockitoBean`): no test sends an email and no mail
  server is needed;
- `@Transactional` on the mutating tests, so every test starts from the same data.

---

## Step 2.1 — Diagnosis

### Clean code grid

| # | File and method | Violated principle | Planned fix |
| --- | --- | --- | --- |
| C1 | `SubmissionController.grade` (lines 127-193) | Functions, side effects: 65 lines that parse the body, read three joined tables, validate, compute the grade, write the database, send an email, print to the console and build the response | Step 3.3 (split by responsibility), Step 3.4 (named side effects), Step 4.1 (`GradingService`) |
| C2 | `SubmissionController.submit` (33-91), `ExerciseController.create` (60-113) | Functions: validation, SQL access, business rules and response building in the same method | Step 3.3, Step 4.1 |
| C3 | Grade scale: `SubmissionController.get:121`, `SubmissionController.grade:161`, `CsvExport:36`, `GradeReport:78` | Duplication: the rule "grade out of 20" is written four times | Step 3.2 (`Grades`, one authoritative pure class) |
| C4 | Late penalty: `SubmissionController.get:117-121`, `SubmissionController.grade:157-161`, `CsvExport:40-44`, `GradeReport:74-79` | Duplication: the penalty (10 % per started day, capped at 50 %) and the "days late" computation (1440/1439 minutes) are written four times | Step 3.2 (single lateness rule), Step 4.7 (`FixedDeadline` owns it) |
| C5 | Rounding: `Math.round` in the controllers, `Math.floor` in `CsvExport:44`, `RoundingMode.HALF_UP` in `GradeReport:78-79` | Duplication / inconsistent behaviour: three rounding rules for the same grade | Step 3.2 (one rule: half-up to one decimal, as the report does) — **deliberate behaviour fix #1** |
| C6 | `CsvExport:35` (`double n`), `ExerciseController:26,41` (`e`, `rs`, `i`), `SubmissionController:144,152` (`max`, `raw`), `GradeReport:46` | Naming: cryptic names (`n`, `e`) and vague ones (`max`, `raw`, `rows`) | Step 3.1 |
| C7 | `SubmissionController:33-39,128-133`, `ExerciseController:60-97,116-120` | Types: `Map<String, Object>` bodies with unchecked casts (`(Number)`, `(String)`) | Step 3.5 (typed records, no cast) |
| C8 | `SubmissionController:85-90,185-192`, `ExerciseController:105-112,145-151`, `GradeReport:45,90` | Types / immutability: responses built by hand in `HashMap`/`LinkedHashMap` | Step 3.5 (records) |
| C9 | `ExerciseController:72` (`catch (Exception ex)`) | Errors: a `ClassCastException` (the JSON value is not a string) is reported as "L'échéance doit être au format AAAA-MM-JJ" | Step 3.5 (the cast disappears with the typed body) and Step 3.6 (`DateTimeParseException` only) — **deliberate behaviour fix #3** |
| C10 | `GradeReport.build:29-31` returns `null`, `StudentController:29-33` checks it | Errors: `null` used to mean "absent" | Step 3.6 (`Optional`) |
| C11 | `SubmissionController:179,182-183`, `ExerciseController:111` | Side effects: `System.out.println` used as a logger, inside a business method | Step 3.4 (SLF4J) |
| C12 | `SubmissionController:149-178` | Side effects: the grade is saved, then the mail is sent, then the SMS is printed; if the mail fails the request fails although the grade is saved | Step 3.4 — **deliberate behaviour fix #2** |
| C13 | `SubmissionController:61-62,102,152`, `GradeReport:46,61-62` | Duplication / hidden dependency: `((java.sql.Date) row.get("deadline")).toLocalDate()` six times, `((Timestamp) row.get("submitted_at")).toLocalDateTime()` four times | Step 4.2 (the repository maps the rows to typed records) |
| C14 | `ExerciseController:103`, `SubmissionController:83` (`SELECT max(id) FROM ...`) | Errors / hidden dependency: the identifier of the inserted row is read with a second query on the table, which is wrong as soon as two rows are inserted concurrently | Step 4.2 (`INSERT ... RETURNING id` inside the repository) |
| C15 | `Exercise` (bean with setters) | Immutability: a mutable bean used both as a domain object and as a JSON payload | Step 3.5 (record) |
| C16 | `StudentController.list:24` returns `List<Map<String, Object>>` with the column names (`full_name`) | Types / hidden dependency: the JSON field names of the API depend on the SQL column names | Step 3.5 (record with explicit JSON names, unchanged) |

### Design grid

| # | Relationship | Violated principle | Planned fix |
| --- | --- | --- | --- |
| D1 | `SubmissionController` → `JdbcTemplate`, `JavaMailSender` | Dependency inversion, cohesion: the HTTP layer talks to the database and to the mail server, and holds the grading rules | Steps 4.1, 4.2, 4.3 |
| D2 | `CsvExport` (controller) → SQL + grade calculation | Cohesion: the registrar's file format, the teachers' grading rules and the schema change for different reasons | Steps 4.1 (export service), 4.2 (repository) |
| D3 | `GradeReport` (component) → SQL + grade calculation | Cohesion: the transcript format, the SQL and the grading rules in one class | Steps 4.1, 4.2, 4.5 |
| D4 | Column names (`raw_points`, `max_points`, `deadline`, `submitted_at`, `student_id`…) written as raw strings in six classes | Coupling / hidden dependency: the schema is known everywhere | Step 4.2 (one repository per aggregate, `JdbcTemplate` inside) |
| D5 | The notification is hard-coded in the grading method: an email is built inline and an SMS is simulated by a `println` | Open/closed: adding a channel means editing the grading code | Steps 4.3 (`GradeNotifier`), 4.4 (`EmailGradeNotifier`, `SmsGradeNotifier`) |
| D6 | The business layer would depend on `JavaMailSender` | Dependency inversion: the dependency arrow must point to the business layer | Step 4.3 (business interface, technical implementation) |
| D7 | The report needs only the exercises and the submissions of one student | Interface segregation: it would depend on a wide repository | Step 4.5 (narrow `StudentTranscript` port) |
| D8 | `row.get("email")`, `exercises.get(0).get("deadline")`, `(String) row.get("full_name").split(" ")[0]` | Law of Demeter: chains through the internals of untyped maps | Steps 4.2, 4.6 |
| D9 | The submission window is two unrelated nullable columns (`deadline`, `duration_minutes`) | Composition, open/closed: the rules of the window cannot be extended | Step 4.7 (`SubmissionWindow`, `FixedDeadline`, `TimeLimit`) |
| D10 | No inheritance at all in the codebase | Liskov: nothing to violate | Already satisfied — Step 4.7 checks it again |
| D11 | One-off abstractions (for example a service interface with a single implementation) | Proportion | Step 4.8: only the abstractions that answer an observed need are kept |

### Deliberate behaviour fixes (verified in the actual code)

1. **Rounding.** The same grade is rounded three ways: `Math.round` (grading and reading a
   submission), `Math.floor` (CSV export) and `RoundingMode.HALF_UP` (transcript). With the demo
   data, the transcript gives `13.8` for 27.5/40 while the export gives `13,7`. Fixed in Step 3.2 by
   one rule (half-up to one decimal, as the transcript does).
2. **Notification failure.** `SubmissionController.grade` saves the grade, then sends the mail: if
   the mail server is down the request fails although the grade is saved
   (`currentBehaviorFailsTheRequestWhenTheNotificationFails`). Fixed in Step 3.4.
3. **Error messages.** `ExerciseController.create` catches `Exception` around the parsing of the
   deadline, so a JSON value of the wrong type is reported as a malformed date. Fixed in Steps 3.5
   and 3.6.

### Assumptions recorded now

- The public HTTP contract (routes, JSON field names, status codes) is frozen, except the three
  deliberate fixes above.
- The transcript is the reference implementation of the rounding rule.
- The tests that depend on the current date use fixtures with their own deadlines rather than the
  demo data.
