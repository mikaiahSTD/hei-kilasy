# Kilasy refactoring report

Refactoring of the Kilasy application (Java 21 / Spring Boot 4.1.1 / JDBC / PostgreSQL) following
`PROMPT.md`: Stage 1 (clean code) then Stage 2 (design).

This document was written incrementally: the baseline is recorded in Step 0.1, the diagnosis in
Step 2.1, and the final summary in Step 5.1.

- **Branch:** `refactor/clean-code-and-design` (nothing was pushed).
- **Final state:** 127 tests green, `mvn -B clean verify` = **BUILD SUCCESS**, JaCoCo line coverage
  547/555 lines = **98,6 %** (gate: 70 %).

---

## 1. Baseline (Step 0.1)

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

The history before this refactoring (`a498f7f C1`, `567dc56 C2`, `98f4f92 C3`) already contained a
first partial cleaning of the application (a few constants, a little extraction); every finding of
the diagnosis below was checked against the actual code before being acted on.

---

## 2. Step 1.1 — Safety net (characterization tests)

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

## 3. Step 2.1 — Diagnosis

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
| D2 | `CsvExport` (controller) → SQL + grade calculation | Cohesion: the registrar's file format, the teachers' grading rules and the schema change for different reasons | Step 4.1 (export service), Step 4.2 (repository) |
| D3 | `GradeReport` (component) → SQL + grade calculation | Cohesion: the transcript format, the SQL and the grading rules in one class | Steps 4.1, 4.2, 4.5 |
| D4 | Column names (`raw_points`, `max_points`, `deadline`, `submitted_at`, `student_id`…) written as raw strings in six classes | Coupling / hidden dependency: the schema is known everywhere | Step 4.2 (one repository per aggregate, `JdbcTemplate` inside) |
| D5 | The notification is hard-coded in the grading method: an email is built inline and an SMS is simulated by a `println` | Open/closed: adding a channel means editing the grading code | Steps 4.3 (`GradeNotifier`), 4.4 (`EmailGradeNotifier`, `SmsGradeNotifier`) |
| D6 | The business layer would depend on `JavaMailSender` | Dependency inversion: the dependency arrow must point to the business layer | Step 4.3 (business interface, technical implementation) |
| D7 | The report needs only the exercises and the submissions of one student | Interface segregation: it would depend on a wide repository | Step 4.5 (narrow `StudentSubmissions` port) |
| D8 | `row.get("email")`, `exercises.get(0).get("deadline")`, `(String) row.get("full_name").split(" ")[0]` | Law of Demeter: chains through the internals of untyped maps | Steps 4.2, 4.6 |
| D9 | The submission window is two unrelated nullable columns (`deadline`, `duration_minutes`) | Composition, open/closed: the rules of the window cannot be extended | Step 4.7 (`SubmissionWindow`, `FixedDeadline`, `TimeLimit`) |
| D10 | No inheritance at all in the codebase | Liskov: nothing to violate | Already satisfied — Step 4.7 checks it again |
| D11 | One-off abstractions (for example a service interface with a single implementation) | Proportion | Step 4.8: only the abstractions that answer an observed need are kept |

---

## 4. What changed, per principle and per commit

Every commit below was made on `refactor/clean-code-and-design`, with the full suite green
(`mvn -B clean verify`) before the commit. Nothing was pushed and no history was rewritten.

### Phase 3 — clean code (one principle per commit)

| Commit | Step | Principle | What changed |
| --- | --- | --- | --- |
| `0c59ef7` | 3.1 | Naming | Cryptic and vague identifiers replaced (`n`, `e`, `max`, `raw`, `rows`, `duration`…). Every magic number that carries a domain meaning became a named constant: `GRADE_SCALE`, `PENALTY_PER_DAY`, `MAX_PENALTY_RATE`, `MINUTES_PER_DAY`, `GRADE_DECIMAL_FACTOR`, `DEFAULT_MAX_POINTS`, `DEFAULT_TEACHER_ID`. No public API renamed. |
| `e5eb14f` | 3.2 | Duplication and pure logic | Creation of `Grades` (final class, private constructor, static pure methods, `BigDecimal`, one rounding rule) and `Lateness` (late flag and penalty rate). The grade was computed four times in three different ways; it is now computed once and used by the grading, the reading of a submission, the transcript and the CSV export. 17 pure unit tests added. **Deliberate behaviour fix #1 applied here.** |
| `f5a35cb` | 3.3 | Focused functions | The 65-line grading method was split into focused methods (`findSubmissionToGrade`, `computeGrade`, `saveGrade`, `notifyStudent`, `sendGradeEmail`, `printGradeSms`, `gradeResponse`); the orchestration now reads like a sentence, each helper stays at one level of abstraction. |
| `30c8071` | 3.4 | Side effects | `System.out.println` replaced by SLF4J; the notification failure is caught specifically (`MailException`), logged, and no longer fails a grading whose grade is already saved. **Deliberate behaviour fix #2 applied here.** |
| `09d3c66` | 3.5 | Immutability and types | `Map<String, Object>` request and response bodies replaced by records (`Exercise`, `Submission`, `Grade`, `Transcript`, `TranscriptEntry`, `ExportedGrade`, `SubmissionRequest`, `ExerciseRequest`, `GradeRequest`, …); every unchecked cast disappeared; the JSON field names are now declared in the records, not inherited from the SQL columns. |
| `501f80b` | 3.6 | Errors | `catch (Exception)` replaced by the specific exception (`DateTimeParseException`), `null` used to mean "absent" replaced by `Optional` and by domain exceptions (`StudentNotFoundException`, `SubmissionNotFoundException`, `ExerciseNotFoundException`), and the error messages now describe the real cause. **Deliberate behaviour fix #3 completed here.** |

### Phase 4 — design (one principle per commit)

| Commit | Step | Principle | What changed |
| --- | --- | --- | --- |
| `1d2ccba` | 4.1 | Cohesion and single responsibility | The application is now split by actor and by reason to change: `web` (thin controllers: `SubmissionController`, `GradingController`, `ExerciseController`, `StudentController`, `GradesExportController`, `ApiExceptionHandler`), `service` (`GradingService`, `SubmissionService`, `ExerciseService`, `TranscriptService`, `StudentService`, `GradesExportService`), `notification` (`EmailGradeNotifier`, `SmsGradeNotifier`) and `domain` (records, pure rules, business exceptions). The controllers no longer hold a rule, a query or an email. |
| `c9d1131` | 4.2 | Hidden dependencies | All SQL and all column names moved into `persistence`: `JdbcStudentRepository`, `JdbcExerciseRepository`, `JdbcSubmissionRepository`, `JdbcTranscriptRepository`, `JdbcGradesExportRepository`. `JdbcTemplate` appears nowhere else. The rows are mapped to typed records inside the repositories, and the inserted identifiers are read with `INSERT … RETURNING id` (no more `SELECT max(id)`). |
| `8ac0e51` | 4.3 | Dependency inversion | The business layer defines the abstractions it needs: `GradeNotifier` (`void gradePublished(Student, Grade)`) and `GradeableSubmissions` (`findToGrade`, `saveGrade`). The technical details implement them (`EmailGradeNotifier` owns `JavaMailSender`, `JdbcSubmissionRepository` owns the SQL). `GradingService` no longer imports `JavaMailSender` nor any JDBC class. `RecordingNotifier` fake + 8 unit tests prove the grading rules without database, mail server nor Spring context. |
| `33467a1` | 4.4 | Open/closed | `GradingService` receives `List<GradeNotifier>` and notifies every channel: adding a channel is a new implementation of the port, not a change of the grading. The SMS, which was hard-coded as a `println`, became `SmsGradeNotifier`. **No new channel was invented** (the prompt forbids it): the two existing ones are email and SMS, in the same order as before (`@Order`). A test proves a second channel is notified without touching `GradingService`. |
| `1ede338` | 4.5 | Interface segregation | The clients depend on narrow ports written in the business vocabulary: `StudentSubmissions` (`findByStudent`, for the transcript), `ExportedGrades` (`findAll`, for the registrar's export), `Submissions` (student side), `GradeableSubmissions` (teacher side), `Exercises` and `Students`. The repositories implement them; the dependency arrow now points to the business layer everywhere (web → service ← persistence, notification ← service). 12 unit tests added (transcript, export). |
| `33e024b` | 4.6 | Law of Demeter | The chains through business objects were removed: the intermediate objects are named (`Submission submission = …`, `SubmissionWithExercise work = …`, `SubmissionReview review = …`), and the chains through the untyped maps had already disappeared in Step 4.2. Only chains over plain immutable data remain (`BigDecimal.toPlainString()`, streams), which the law allows. |
| `37b119d` | 4.7 | Liskov and composition over inheritance | The submission window is now a composed object: `SubmissionWindow` (contract), `FixedDeadline` (the window that closes on a fixed day, which owns the lateness rule of Kilasy and is used by the grading, the transcript and the export), `TimeLimit` (the window that closes after a duration, pure and fully unit-tested, deliberately **not** wired into the API or the database). `Exercise.window()` answers for the window of the exercise. The static helper `Lateness` disappears: its rule lives in `FixedDeadline`, which stays the single source of truth. Liskov was re-checked: the only inheritance left is the exceptions (on `RuntimeException`) and the test base class — no throwing or empty override, no `instanceof` check. |
| `57368d1` | 4.8 | Proportion | Proportion check of every abstraction introduced since Step 4.1 (details in §8). **No abstraction was removed**: each one answers an observed need. The three ports that had no test proof (`Exercises`, `Students`, `Submissions`) now have one: 31 unit tests (`SubmissionServiceTest`, `ExerciseServiceTest`) run without database nor Spring context, with in-memory fakes. |

### Final architecture

```
hei.school
├── domain        26 types: records (Exercise, Submission, Grade, Student, Transcript…), pure rules
│                 (Grades, FixedDeadline, TimeLimit, SubmissionWindow), business exceptions
├── persistence   5 repositories: all the SQL, all the column names, JdbcTemplate inside
├── notification  EmailGradeNotifier, SmsGradeNotifier: the content and the channel of a notification
├── service       6 services (one actor each) + 7 ports written in the business vocabulary
└── web           5 thin controllers + ApiExceptionHandler + ErrorResponse
```

Dependencies: `web → service ← persistence`, `notification ← service`, `service → domain`. No
package of the business layer imports a technical one.

---

## 5. Deliberate behaviour changes

Only the three fixes allowed by `PROMPT.md` were made. Each one is in the body of its commit and
covered by a test.

| # | Defect (verified in the original code) | Fix | Where | Why |
| --- | --- | --- | --- | --- |
| 1 | The same grade was rounded three ways: `Math.round` (grading and reading a submission), `Math.floor` (CSV export) and `RoundingMode.HALF_UP` (transcript). With the demo data, 27.5/40 was `13.8` in the transcript and `13,7` in the export. | One rule: half-up to one decimal (`Grades.ROUNDING`), the rule of the transcript, used by the grading, the reading, the transcript and the export. The export characterization test was updated to the new value. | `e5eb14f` (Step 3.2) | One grade, one value: the registrar's file and the transcript can no longer disagree. |
| 2 | The grading saved the grade, then sent the mail: if the mail server was down the request failed although the grade was saved. | Only the mail failure (`MailException`) is caught, logged with SLF4J and the grading is reported as successful. | `30c8071` (Step 3.4) | The request reports what happened: the grade is published, the notification is a side effect that can fail alone. |
| 3 | `ExerciseController.create` caught `Exception` around the parsing of the deadline, so a JSON value of the wrong type was reported as a malformed date. | The typed request body removes the cast, and only `DateTimeParseException` is caught; the message says what is really wrong. | `09d3c66` + `501f80b` (Steps 3.5 and 3.6) | An error message must describe the real cause of the failure. |

A fourth, smaller behaviour change was documented in the body of `e5eb14f`: the grade is now
rounded on the scale of 20 **before** the late penalty is applied (the rule of the transcript)
instead of being rounded only at the end. The demo data is unchanged; a grade such as 12.25/20 with
a 10 % penalty goes from 11.0 to 11.1. This is the direct consequence of fix #1.

No other behaviour changed: the routes, the JSON field names and the status codes are the same as
the ones locked by the characterization tests.

---

## 6. Tests: what was added, and the counts

| Moment | Characterization (integration, Testcontainers) | Unit (no database, no Spring) | Total |
| --- | --- | --- | --- |
| Baseline (before Step 1.1) | 0 | 0 | **0** |
| After Step 1.1 | 48 | 0 | **48** |
| Final state | 53 | 74 | **127** |

Final suite:

| Test class | Tests | Kind |
| --- | --- | --- |
| `CsvExportCharacterizationTest` | 8 | integration (PostgreSQL) |
| `ExerciseCharacterizationTest` | 15 | integration |
| `SubmissionEndpointCharacterizationTest` | 12 | integration |
| `GradingEndpointCharacterizationTest` | 12 | integration |
| `GradeReportCharacterizationTest` | 6 | integration |
| `domain.GradesTest` | 10 | unit |
| `domain.FixedDeadlineTest` | 7 | unit |
| `domain.TimeLimitTest` | 5 | unit |
| `service.GradingServiceTest` | 9 | unit |
| `service.SubmissionServiceTest` | 15 | unit |
| `service.ExerciseServiceTest` | 16 | unit |
| `service.TranscriptServiceTest` | 6 | unit |
| `service.GradesExportServiceTest` | 6 | unit |

What the unit tests made possible (the goal of `PROMPT.md`): **the grading, the lateness, the
penalty, the transcript, the export, the submission rules and the exercise rules are now verified
without a database, without a mail server and without a Spring context.** The integration tests
still cover the HTTP contract and the SQL against a real PostgreSQL 17.

Test doubles used by the unit tests: `RecordingNotifier` (notification channel), `FakeStudents`,
`FakeExercises`, `FakeSubmissions` (storage). They live in `src/test/java/hei/school/service/`.

JaCoCo: 547 covered lines out of 555 = **98,6 %** (the gate of the build is 70 %).

---

## 7. Steps partly or entirely skipped, and why

| Step | What was skipped | Reason |
| --- | --- | --- |
| 2.1 (partly) | The diagnosis was written for the code as it was; the three pre-existing commits `C1`, `C2`, `C3` had already cleaned a few constants and extracted a little. | The rule of the prompt is to verify each finding in the actual code: every finding of the grids was confirmed before being acted on, and nothing was invented. |
| 3.6 (partly) | The "not found" business errors are domain exceptions, not `Optional`s, in the services. | `Optional` is used for the absence of a value inside the storage layer and in the repositories; at the service boundary an exception carries the business error and the `ApiExceptionHandler` maps it to the same status code and message as before. |
| 4.1 (adapted) | The prompt suggested a single repository; the code has one repository per aggregate (`student`, `exercise`, `submission`, transcript, export). | One repository per aggregate keeps the cohesion of each class and still concentrates every column name in the `persistence` package. The prompt allows the target shape to be adapted to the actual code. |
| 4.4 | No new notification channel was created. | The prompt forbids inventing channels. The SMS, which existed as a `println`, became a real `GradeNotifier`; the test proves the extension point with a fake. |
| 4.5 (partly) | The student repository and the exercise repository were **not** split further. | Their methods belong to the same aggregate and change for the same reason; splitting them into one-method interfaces would multiply the abstractions without a need (proportion rule). The `StudentSubmissions` split, which the prompt asked for, was done. |
| 4.7 | `TimeLimit` is not wired into the API nor into the database. | The prompt asks for it explicitly, as a demonstration of the extension without touching the existing code. |
| 4.8 | **No abstraction was removed.** | Every interface introduced since Step 4.1 answers an observed need: `GradeNotifier` has two implementations and a fake; `GradeableSubmissions`, `StudentSubmissions` and `ExportedGrades` have a testing need; `Exercises`, `Students` and `Submissions` have both a segregation need (different clients use different parts of the same repository) and a testing need, which this step made real with 31 unit tests; `SubmissionWindow` has two implementations, the second one being the planned alternative. |

---

## 8. Proportion check (Step 4.8), in detail

| Abstraction | Implementations | Observed need | Verdict |
| --- | --- | --- | --- |
| `GradeNotifier` | `EmailGradeNotifier`, `SmsGradeNotifier` (+ `RecordingNotifier` in the tests) | The notification channels vary: a new channel must not change the grading. | kept |
| `GradeableSubmissions` | `JdbcSubmissionRepository` | The grading needs only the submission to grade and the way to save the points; it is tested without a database. | kept |
| `StudentSubmissions` | `JdbcTranscriptRepository` | The transcript needs only the exercises of the school and what one student did with them. | kept |
| `ExportedGrades` | `JdbcGradesExportRepository` | The export needs only the submissions to export; the format of the file is tested without a database. | kept |
| `Exercises` | `JdbcExerciseRepository` | Two clients use different parts of it (the exercise service, the submission service); the services are tested with an in-memory fake. | kept |
| `Students` | `JdbcStudentRepository` | Four clients use different parts of it (`findAll`, `findById`, `existsById`); the services are tested with an in-memory fake. | kept |
| `Submissions` | `JdbcSubmissionRepository` | The student side of the submissions is not the teacher side: two different clients, two different parts. | kept |
| `SubmissionWindow` | `FixedDeadline`, `TimeLimit` | The window of an exercise is a rule that varies (a fixed day, a duration). | kept |
| `Students` / `Exercises` split into one-method interfaces | — | Would multiply the abstractions without a need. | **not done** |
| `XxxImpl` classes | — | None exist: the implementations are concrete classes with the name of what they hold (`JdbcSubmissionRepository`, `EmailGradeNotifier`). | not needed |

---

## 9. Assumptions

1. **The public HTTP contract is frozen**: routes (`GET /exercises`, `GET /exercises/{id}`,
   `POST /exercises`, `POST /exercises/{id}/start`, `POST /exercises/{id}/submissions`,
   `GET /submissions/{id}`, `PUT /submissions/{id}/grade`, `GET /students`,
   `GET /students/{id}/transcript`, `GET /exports/grades.csv`), JSON field names (including
   `full_name`) and status codes, except the three deliberate fixes.
2. **The transcript is the reference implementation of the rounding rule** (half-up to one
   decimal), as written in `PROMPT.md`.
3. **"Late" is a day-level notion**: a submission sent during the day of the deadline is not late,
   a submission sent after that day is. This rule is the one of the original code and was kept.
4. **The penalty is 10 % of the grade per started day of delay, capped at 50 %** — the rule of the
   original code, kept unchanged and now owned by `FixedDeadline`.
5. **The average of the transcript is rounded to two decimals**: it is an average of grades, not a
   grade, so it keeps its own rule (and its own characterization test).
6. **The default scale of an exercise is 20 points and the default teacher is 1**: kept from the
   original code because the API has no authentication yet (the `TODO` in `ExerciseService`).
7. **The format of the registrar's CSV is frozen**, including the `soumis_le` column written like
   `2026-11-09 18:00:00.0` and the trailing `;` of an ungraded line.
8. **The statuses of the transcript are part of the JSON contract** (`CORRIGÉ`,
   `EN ATTENTE DE CORRECTION`, `NON RENDU`, `À RENDRE`): kept in French and unchanged.
9. **The wiring is done by Spring component scanning and constructor injection**: no extra
   `@Configuration` class was introduced, because the components are already annotated and the
   constructor injection is explicit. `List<GradeNotifier>` is injected by type.
10. **The order of the notification channels is preserved** (email first, then SMS) with `@Order`.
11. **The test strategy** (Step 1.1) is kept for the whole refactoring: a real PostgreSQL 17 for
    the integration tests (the application uses joins, `::date` casts and `ON CONFLICT`), a mocked
    `JavaMailSender` (no test sends an email), and pure unit tests with in-memory fakes for the
    business rules.
12. **The tests that depend on the current date use fixtures with their own deadlines** rather than
    the demo data, so they stay stable whatever the day the suite runs.

---

## 10. Remaining issues seen but intentionally not changed

| Issue | Why it was not changed |
| --- | --- |
| No authentication: the teacher of an exercise is the one given in the request, or the default `1`; the student id is given in the body. | Out of the scope of a clean-code and design refactoring; adding authentication would change the public contract. The `TODO` in `ExerciseService` marks the spot. |
| The clock is not injected: `LocalDate.now()` and `LocalDateTime.now()` are used by the exercise and submission rules. | Injecting a clock would change the constructors of the services for a need that has not appeared yet (proportion rule). The tests avoid asserting on "now"-dependent values or use relative fixtures. |
| `TimeLimit` is not used by the API nor by the database: the countdown of the timed exercises is still handled by `duration_minutes` and the `exercise_start` table. | Asked explicitly by `PROMPT.md` (Step 4.7): a pure, fully tested demonstration of the extension point without changing the existing code. |
| The SMS notifier only writes a log: no SMS provider is chosen. | Same behaviour as before the refactoring (the SMS was a `println`), and no provider is part of the task. |
| The export and the student list are built in memory, without pagination. | The school has a few hundred students; the format of the file is a frozen contract. |
| The JaCoCo gate checks the line coverage only (70 %), not the branches. | The build configuration was not part of the task; the final line coverage is 98,6 %. |
| No explicit transaction boundary in the services: each JDBC statement commits on its own. | The only writes are single-statement writes (one grade, one submission), so a transaction would add nothing today. The grading deliberately saves before notifying. |
| The `api` package names are in English, the messages and the statuses in French. | The original code mixed both; changing one of them would touch the public contract (the messages) without a functional gain. |

---

## 11. Final verification (Step 5.1)

Command run at the end of the refactoring:

```
mvn -B clean verify
```

Real result:

```
[INFO] Tests run: 127, Failures: 0, Errors: 0, Skipped: 0
[INFO] Building jar: target/kilasy-1.3.0.jar
[INFO] All coverage checks have been met.
[INFO] BUILD SUCCESS
```

- 127 tests, 0 failure, 0 error, 0 skipped;
- JaCoCo line coverage 547/555 = 98,6 % (gate 70 %);
- the application starts and answers on the same routes, with the same JSON, as before the
  refactoring (checked by the characterization tests).

Nothing was pushed: the branch `refactor/clean-code-and-design` exists only locally.

---

# Part B — Error handling and request validation campaign

This part follows the second `PROMPT.md`: centralize the translation of errors to HTTP, make the
expected business failures explicit, validate request input at the boundary and manage the schema
with Flyway. The working tree already contained the `pom.xml` changes that add
`spring-boot-starter-validation`, `spring-boot-starter-flyway`, `flyway-database-postgresql` and
Lombok; they were committed first (`76e5343`) without changing the 127 green tests.

## 12. Error handling and validation campaign

### 12.1 Step 1 — inventory of current error production and translation

Audited commit: `76e5343` (`refactor/clean-code-and-design`). The inventory below was taken before
any change of this campaign.

#### A. Exceptions thrown by the application

All expected business failures are already explicit classes in `hei.school.domain`:

| Exception (`src/main/java/hei/school/domain/...`) | Thrown at | Message |
| --- | --- | --- |
| `DuplicateSubmissionException` | `SubmissionService.java:78` | `Cet étudiant a déjà soumis cet exercice` |
| `ExerciseNotFoundException` | `ExerciseService.java:57`, `SubmissionService.java:73` | `Exercice introuvable` |
| `ExerciseNotStartedException` | `SubmissionService.java:126` | `Cet exercice est minuté : démarrez-le avec POST /exercises/{id}/start avant de soumettre` |
| `ExerciseNotTimedException` | `ExerciseService.java:117` | `Cet exercice n'est pas minuté` |
| `ExerciseTimeExpiredException` | `SubmissionService.java:129` | `Temps écoulé : l'exercice durait {n} minutes et a été démarré à {date}` |
| `InvalidGradeException` | `GradingService.java:61` | `Les points doivent être entre 0 et {maxPoints}` |
| `InvalidRequestException` | `ExerciseService.java:75,78,83,87,112,143,146`; `GradingService.java:50`; `SubmissionService.java:63,66,69` | specific user-facing messages (title, deadline, duration, scale, studentId, points, code/link, GitHub link) |
| `StudentNotFoundException` | `ExerciseService.java:120`, `SubmissionService.java:75`, `TranscriptService.java:49` | `Étudiant introuvable` |
| `SubmissionNotFoundException` | `GradingService.java:53`, `SubmissionService.java:98` | `Soumission introuvable` |

The `orElseThrow` calls at `ExerciseService.java:57`, `GradingService.java:53`,
`SubmissionService.java:73,98` and `TranscriptService.java:49` are the same domain exceptions.

Technical/programming guards that are deliberately not business failures:

| Guard | Where | Treatment |
| --- | --- | --- |
| `IllegalArgumentException` on invalid grading preconditions | `Grades.java:37,40,55,58` | programming contract of the pure rule |
| `IllegalArgumentException` on invalid `TimeLimit` construction | `TimeLimit.java:21,24` | programming contract of the pure value |
| `IllegalStateException` when `INSERT ... RETURNING id` returns null | `JdbcExerciseRepository.java:91`, `JdbcSubmissionRepository.java:129` | unexpected persistence anomaly |
| `HttpMessageNotReadableException` | raised by Spring MVC when the JSON body cannot be deserialized (for example wrong field type) | translated at the web boundary |
| `DateTimeParseException` | caught at `ExerciseService.java:142` and converted to `InvalidRequestException` at `:143` | expected malformed deadline |
| `MailException` | caught at `EmailGradeNotifier.java:52` and logged at `:54` | notification failure must not fail an already saved grade |
| `DataAccessException` family (database down, constraint violation, e.g. unknown `teacherId` foreign key) | not caught anywhere | unexpected technical failure; currently falls through to Spring Boot's default error handling |

#### B. `try`/`catch` inventory

Only two `try`/`catch` blocks exist in production code:

1. `ExerciseService.parseDeadline` (`ExerciseService.java:140-144`): catches `DateTimeParseException`
   only and throws `InvalidRequestException("L'échéance doit être au format AAAA-MM-JJ")`; it does
   not catch `Exception`.
2. `EmailGradeNotifier.gradePublished` (`EmailGradeNotifier.java:49-55`): catches `MailException`
   only, logs a warning and lets the grading succeed.

Controllers contain no `try`/`catch` and no error-building code: every controller either returns a
success response or lets the exception propagate to `ApiExceptionHandler`.

#### C. HTTP error translation inventory

`ApiExceptionHandler` (`src/main/java/hei/school/web/ApiExceptionHandler.java`) is the single
`@RestControllerAdvice`. It has ten handlers, all returning the same `{"error": "..."}` shape
(`ErrorResponse.java:8`):

| Handler | Exception | Status | Body |
| --- | --- | --- | --- |
| `:32-36` | `HttpMessageNotReadableException` | 400 | `Le corps de la requête est invalide` |
| `:38-41` | `InvalidRequestException` | 400 | exception message |
| `:43-46` | `InvalidGradeException` | 400 | exception message |
| `:48-52` | `ExerciseNotTimedException` | 400 | exception message |
| `:54-58` | `SubmissionNotFoundException` | 404 | exception message |
| `:60-64` | `StudentNotFoundException` | 404 | exception message |
| `:66-70` | `ExerciseNotFoundException` | 404 | exception message |
| `:72-75` | `DuplicateSubmissionException` | 409 | exception message |
| `:77-80` | `ExerciseNotStartedException` | 422 | exception message |
| `:82-85` | `ExerciseTimeExpiredException` | 422 | exception message |

Success response branches in controllers are not error branches:
`ExerciseController.java:96-98,101-108,111-118`, `SubmissionController.java:67-75,78-91`,
`GradingController.java:46-55`, `StudentController.java:97-107`,
`GradesExportController.java:22-26`. There is no `ResponseEntity.status(4xx/5xx)` in a controller.

#### D. Findings from the inventory

1. **No catch-all translation.** `ApiExceptionHandler` has no `Exception.class` (or
   `DataAccessException`) handler. An unexpected technical failure (database error, null returned by
   a technical helper, `IllegalStateException`) bypasses the API error shape and is handled by
   Spring Boot's default `/error` response, which is not the `{"error": "..."}` contract of the API
   and logs outside the application advice. (Verified by reading all `@ExceptionHandler` methods;
   the runtime behavior will be locked by a test in Step 3.)
2. **Input validation is not at the boundary.** Request records (`ExerciseController.ExerciseRequest`
   at `ExerciseController.java:40-47`, `ExerciseStartRequest` at `:76-77`,
   `SubmissionController.SubmissionRequest` at `SubmissionController.java:39`,
   `GradingController.GradeRequest` at `GradingController.java:30`) have no Bean Validation
   annotations and the handlers have no `@Valid` (`ExerciseController.java:101,111-112`,
   `SubmissionController.java:67`, `GradingController.java:46`). Missing fields, malformed date
   syntax and non-positive numbers are therefore rejected only after entering the service
   (`ExerciseService.java:74-88,111-113`, `GradingService.java:49-51`,
   `SubmissionService.java:62-64`), with the transport still relying on hand-written checks.
3. **Some request rules belong to the business and stay there.** The upper bound of `points`
   depends on the exercise scale (`GradingService.java:57-62`), the deadline must be in the future
   (`ExerciseService.java:145-147`), a deadline or a duration is required (`ExerciseService.java:77-80`),
   and a submission needs code or a GitHub link (`SubmissionService.java:65-70`). These are not
   fixed per-field format rules and must not be duplicated as fixed DTO annotations.
4. **No duplicated controller error code to remove.** The earlier refactoring already moved all
   error translation into `ApiExceptionHandler`; the only remaining controller-side success
   branches are listed in §C. Step 3 therefore only needs to add the missing catch-all handler and
   its tests.
5. **The domain exceptions already exist.** The nine business exceptions required by Step 2 are
   in `hei.school.domain` and are thrown by the services; no controller imports a domain exception,
   and `ApiExceptionHandler` is the only web class that knows them. This will be confirmed in Step 2.

### 12.2 Step 2 — explicit business failures in `domain`

The inventory showed that the previous refactoring (commit `501f80b`) had already created the nine
business exceptions in `hei.school.domain` and had moved every expected failure to them:
`DuplicateSubmissionException`, `ExerciseNotFoundException`, `ExerciseNotStartedException`,
`ExerciseNotTimedException`, `ExerciseTimeExpiredException`, `InvalidGradeException`,
`InvalidRequestException`, `StudentNotFoundException` and `SubmissionNotFoundException`.

No new exception class was added: adding a second hierarchy or splitting `InvalidRequestException`
into one class per message would not answer an observed need, and the existing messages are the
frozen API contract (for example the integration tests assert them literally). The review confirmed
that:

- each expected business failure is thrown as one of those domain classes;
- none of the messages contains a stack trace, a SQL statement, a class name or a framework name;
- the technical failures (`IllegalArgumentException` in the pure rules, `IllegalStateException` in
  the repositories, database and mail errors) remain technical failures and are not disguised as
  business errors;
- `InvalidRequestException` is only used for invalid request content whose wording is already
  written for the API caller.

`DomainExceptionTest` locks those properties without needing a database or a Spring context.

### 12.3 Step 3 — one advice, including the catch-all

`ApiExceptionHandler` remains the single `@RestControllerAdvice` of the `web` package. The ten
existing mappings (status and JSON body) are unchanged. What was added:

- `@ExceptionHandler(Exception.class)` (`ApiExceptionHandler.java:87-91` after this step) logs the
  failure with its stack trace through SLF4J (`log.error("Échec inattendu lors du traitement de la requête", failure)`),
  and answers `500` with `{"error": "Erreur interne du serveur"}`. The response never contains the
  exception message, the SQL, the stack trace or a class name.
- The advice now uses Lombok's `@Slf4j` instead of a hand-written `LoggerFactory` field. This is
  the only Lombok annotation used: no domain record, DTO or domain object uses Lombok, and the
  explicit constructor injection of the services and controllers was left untouched because it is
  clear and already tested. The dependency was supplied in the working tree for this campaign.
- No controller contained duplicated try/catch or error-building code after the previous design
  refactoring: the search of `src/main/java/hei/school/web` shows no `try`/`catch` and only
  success `ResponseEntity` branches in the controllers. Nothing had to be removed there.

Tests added in `hei.school.web.ApiExceptionHandlerTest` (12 tests, no Spring context):

- every one of the ten existing mappings is asserted directly for its status and error body;
- the catch-all is asserted directly for its `500`, its generic body, the absence of the internal
  message in the body, and the `ERROR` log event carrying the original exception as cause;
- a standalone MockMvc test proves the advice actually translates an unexpected controller
  exception to `500` with the same `{"error": "..."}` shape.

All 127 previous tests still pass; the new tests do not need a database nor a mail server.

### 12.4 Step 4 — Bean Validation at the request boundary

The request records now declare the input shape rules that are known at the boundary, and the four
handlers validate them with `@Valid`:

| Request record | Annotations added | Handler |
| --- | --- | --- |
| `ExerciseController.ExerciseRequest` (`:40-55`) | `@NotBlank` title, `@Pattern` `AAAA-MM-JJ` deadline, `@Positive` durationMinutes, `@Positive` maxPoints | `ExerciseController.create` (`:109`) |
| `ExerciseController.ExerciseStartRequest` (`:83-85`) | `@NotNull` studentId | `ExerciseController.start` (`:120`) |
| `SubmissionController.SubmissionRequest` (`:42-46`) | `@NotNull` studentId | `SubmissionController.submit` (`:73-74`) |
| `GradingController.GradeRequest` (`:33-36`) | `@NotNull` points | `GradingController.grade` (`:51`) |

`ApiExceptionHandler` has one new mapping, `MethodArgumentNotValidException` (`:41-49`): it returns
`400` and the first field-error message in the same `{"error": "..."}` shape. The annotation messages
are exactly the existing API messages, so no existing response changed.

What was deliberately **not** annotated, and why:

- **the range of `points`** (`0 <= points <= maxPoints`): the upper bound depends on the exercise
  scale (`GradingService.java:57-62`). A fixed DTO annotation would either lie for an exercise out
  of 20 or duplicate a business rule; it stays in `GradingService` / `InvalidGradeException`;
- **the deadline must be in the future**: it depends on the current date and is a business decision
  (`ExerciseService.java:145-147`), not a syntax check; `@Pattern` only rejects a malformed shape;
- **"a deadline or a duration is required"** and **"code or a GitHub link is required"**:
  cross-field business rules (`ExerciseService.java:77-80`, `SubmissionService.java:65-70`);
- **the GitHub link prefix**: a business rule on the link (`SubmissionService.java:68-70`);
- **the service-side checks**: they remain in place as the authoritative business checks for direct
  calls (and for the cases above); Bean Validation only rejects malformed input before the service.
  The `studentId`/`points`/`title` presence checks that also exist in the services are intentional
  double protection at the two boundaries, not a second business rule.

Tests added in `hei.school.web.RequestValidationTest` (9 tests, standalone MockMvc with mocks) prove
that each DTO rule rejects with the expected status/message and that the service is not called, and
that the points range and the future-deadline rule still reach the services and are answered by
their domain exceptions. Two more tests in `ApiExceptionHandlerTest` cover the
`MethodArgumentNotValidException` mapping and its generic fallback. `mvn -B clean verify` after
this step: **151 tests, 0 failures, 0 errors, BUILD SUCCESS**.

### 12.5 Step 5 — package layout review

The packages are already the five target packages of the prompt plus the Spring Boot entry point:

| Package | Contents | Direction of dependencies |
| --- | --- | --- |
| `hei.school` | `KilasyApplication` only | starts Spring |
| `hei.school.domain` | 26 types: records, pure rules (`Grades`, `FixedDeadline`, `TimeLimit`, `SubmissionWindow`), the nine business exceptions | depends on Java/JDK only; no Spring, web, persistence or notification import |
| `hei.school.service` | 6 services and 7 ports written in the business vocabulary (`GradeNotifier`, `GradeableSubmissions`, `StudentSubmissions`, `ExportedGrades`, `Exercises`, `Students`, `Submissions`) | depends on `domain`; Spring stereotype annotations only |
| `hei.school.persistence` | 5 JDBC repositories implementing the ports | depends on `service` ports and `domain`; owns `JdbcTemplate` and SQL |
| `hei.school.notification` | `EmailGradeNotifier`, `SmsGradeNotifier` implementing `GradeNotifier` | depends on `service` port and `domain`; owns `JavaMailSender` and the channel content |
| `hei.school.web` | 5 controllers, the request/response records nested in them, `ApiExceptionHandler`, `ErrorResponse` | depends on `service` and on `domain` types/exceptions; owns HTTP annotations and Bean Validation |

`ApiExceptionHandler` was verified to be in `web` (not in `domain` or `service`), as required for HTTP
translation. The request records are transport records (they now carry `jakarta.validation`
annotations) and stay nested in their controllers; extracting each into a separate file would add
files without adding a responsibility. The business exceptions are in `domain`; the web package is
the only technical package that imports them for translation. No file was misplaced, and no new
package was created (the prompt forbids nearly empty folders). No move was made in this step.

### 12.6 Flyway migrations

The Flyway dependencies were already in the supplied `pom.xml` and were committed first (`76e5343`).
The database initialization is now owned by Flyway alone:

- `src/main/resources/schema.sql` was moved unchanged to
  `src/main/resources/db/migration/V1__create_schema.sql`;
- `src/main/resources/data.sql` was moved unchanged to
  `src/main/resources/db/migration/V2__seed_demo_data.sql` (the seed script is idempotent and resets
  the sequences after its explicit identifiers);
- `spring.sql.init.mode` and `spring.sql.init.encoding` were removed from
  `application.properties`. Spring Boot's Flyway starter runs the migrations on the application's
  `DataSource` before the application serves requests;
- `spring.flyway.baseline-on-migrate=true` was added so a database created before this campaign
  (schema and data already present, no `flyway_schema_history`) is baselined at version 1 and only
  runs the idempotent V2 seed instead of failing on a non-empty schema.

Real startup log against the fresh Testcontainers PostgreSQL 17:

```
Migrating schema "public" to version "1 - create schema"
Migrating schema "public" to version "2 - seed demo data"
Successfully applied 2 migrations to schema "public", now at version v2
```

The 53 integration tests pass on that migrated schema and seed data (151 tests total in the final
run). No dedicated migration test class was added: every integration test context starts a fresh
PostgreSQL container through Flyway, so a missing or broken migration fails the suite immediately.
**Not verified automatically:** the upgrade path of a pre-Flyway non-empty database; the baseline
option exists for it and V1 is unchanged from the old `schema.sql`, but no test starts a database
pre-populated by the old scripts.

### 12.7 Final verification and summary

Final command run on `2026-12-16` on branch `refactor/clean-code-and-design` (HEAD `ceae22a` plus
this report/checklist update):

```
mvn -B clean verify
```

Real result:

```
[INFO] Tests run: 151, Failures: 0, Errors: 0, Skipped: 0
[INFO] All coverage checks have been met.
[INFO] BUILD SUCCESS
```

- 151 tests: 53 integration against PostgreSQL 17 (same count as before; they now run on the
  Flyway-managed schema), 98 unit tests without database or mail server;
- 24 tests added in this campaign: 1 in `DomainExceptionTest`, 14 in `ApiExceptionHandlerTest`,
  9 in `RequestValidationTest`;
- JaCoCo line coverage 554/563 = 98,4 % (gate 70 % met); branch coverage 138/164 = 84,1 %,
  not enforced by the gate;
- the 127 tests that existed before the campaign are all still present and green.

Commits of the campaign:

| Commit | Change |
| --- | --- |
| `76e5343` | `build: add validation, Flyway and Lombok dependencies` |
| `82ecc98` | `docs: inventory error production and translation` (Step 1) |
| `7fef4a5` | `test(errors): lock explicit domain exception messages` (Step 2) |
| `b182da5` | `feat(errors): add catch-all translation in the web advice` (Step 3) |
| `44646c7` | `feat(validation): validate request bodies at the web boundary` (Step 4) |
| `765d93e` | `docs(structure): record the package layout review` (Step 5) |
| `ceae22a` | `build(db): manage schema and demo data with Flyway` |

#### Behavior changes

1. **Unexpected failures (Step 3):** a technical failure that is not a business exception now gets
   `500` with `{"error": "Erreur interne du serveur"}` instead of Spring Boot's default `/error`
   body. The cause is logged with its stack trace; no internal detail is returned. This is the
   deliberate change requested by the prompt.
2. **Boundary validation (Step 4):** malformed request fields (blank title, malformed deadline
   syntax, non-positive duration or scale, missing `studentId`, missing `points`) are rejected by
   Bean Validation before the service is called. The status and messages are the existing ones;
   the services keep their checks as authoritative business rules.
3. **Database initialization (Flyway):** `spring.sql.init` was replaced by Flyway migrations. A
   fresh database receives the same schema and demo data as before; a pre-Flyway database is
   baselined and keeps its data.

No route, success JSON, error JSON shape or intended HTTP status was changed.

#### Decisions and what was deliberately not added

- **No new exception class or hierarchy:** the nine existing domain exceptions already covered
  every expected business failure and adding one class per message would have been abstraction
  without a new behavior.
- **No per-technical-exception handlers:** `DataAccessException` and other unexpected failures go
  through the single logged catch-all instead of exposing database details or multiplying mappings.
- **No DTO annotations for business rules:** the points range (depends on the exercise scale), the
  future deadline, the "deadline or duration" rule, the "code or GitHub link" rule and the GitHub
  prefix stay in the services.
- **No move of request records:** they stay nested in their controllers; no new package was created.
- **Lombok limited to `@Slf4j` in `ApiExceptionHandler`:** it removes logger boilerplate without
  touching domain records, DTOs or constructor injection.
- **No legacy-database upgrade test:** the baseline path is configured and documented but not
  covered by an automated test, as stated above.
- **No separate seed profile:** the demo seed remains part of database initialization as it was
  with `data.sql`, to keep the demo and test behavior identical.

Nothing was pushed; the branch `refactor/clean-code-and-design` exists only locally.

---

# Part C — One role per file: controllers and HTTP records

This part follows the third `PROMPT.md`: controllers must contain only routes and the HTTP/service
translation, and every request and response record must live in its own file.

## 13. Controllers and HTTP records

### 13.1 Step 1 — inventory of controllers declaring nested records

Audited commit: `592c92e` on branch `main`. Every controller in `hei.school.web` was inspected:

| Controller | Nested records | Lines |
| --- | --- | --- |
| `ExerciseController` | `ExerciseRequest` | `:46-54` |
| | `ExerciseResponse` | `:59-67` |
| | `ExerciseCreatedResponse` | `:72-78` |
| | `ExerciseStartRequest` | `:83-85` |
| | `ExerciseStartResponse` | `:90-96` |
| `SubmissionController` | `SubmissionRequest` | `:42-46` |
| | `SubmissionResponse` | `:51-52` |
| | `SubmissionDetails` | `:59-70` |
| `GradingController` | `GradeRequest` | `:33-36` |
| | `GradeResponse` | `:41-48` |
| `StudentController` | `StudentSummary` | `:45-52` |
| | `TranscriptResponse` | `:57-64` |
| | `TranscriptLineResponse` | `:71-81` |
| `GradesExportController` | none — it only returns CSV text | — |

Findings:

- **Thirteen nested records** are declared inside four controllers. Four are request records
  (`ExerciseRequest`, `ExerciseStartRequest`, `SubmissionRequest`, `GradeRequest`) and nine are
  response records (`ExerciseResponse`, `ExerciseCreatedResponse`, `ExerciseStartResponse`,
  `SubmissionResponse`, `SubmissionDetails`, `GradeResponse`, `StudentSummary`,
  `TranscriptResponse`, `TranscriptLineResponse`).
- The validation annotations currently live on the request records (`@NotBlank`, `@Pattern`,
  `@NotNull`, `@Positive`) and the JSON annotations on some response records (`@JsonProperty`,
  `@JsonInclude`); their Javadoc documents the API fields.
- `ExerciseController` also owns two domain-to-response mappings: `responseOf(Exercise)` for
  `ExerciseResponse` and inline construction for the other responses. `SubmissionController`,
  `GradingController` and `StudentController` construct their response records inline.
- `ErrorResponse` is already a top-level record, but it still sits at the root of `hei.school.web`
  next to the controllers and the exception handler instead of with the other response records.
  It is used only by `ApiExceptionHandler` and its test.

### 13.2 Step 2 — one record per file in `hei.school.web.dto`

Commit `ff5d196` extracted every nested record into `src/main/java/hei/school/web/dto/`, one public
record per file, in package `hei.school.web.dto`:

| Record | Kind | Former location |
| --- | --- | --- |
| `ExerciseRequest` | request, validation annotations kept | `ExerciseController` |
| `ExerciseResponse` | response | `ExerciseController` |
| `ExerciseCreatedResponse` | response | `ExerciseController` |
| `ExerciseStartRequest` | request, validation annotation kept | `ExerciseController` |
| `ExerciseStartResponse` | response | `ExerciseController` |
| `SubmissionRequest` | request, validation annotation kept | `SubmissionController` |
| `SubmissionResponse` | response | `SubmissionController` |
| `SubmissionDetails` | response, `@JsonInclude` kept | `SubmissionController` |
| `GradeRequest` | request, validation annotation kept | `GradingController` |
| `GradeResponse` | response | `GradingController` |
| `StudentSummary` | response, `@JsonProperty("full_name")` kept | `StudentController` |
| `TranscriptResponse` | response | `StudentController` |
| `TranscriptLineResponse` | response, `@JsonInclude` fields kept | `StudentController` |
| `ErrorResponse` | response, already top-level | moved from `hei.school.web` to `hei.school.web.dto` |

The record Javadoc, validation annotations and messages, JSON annotations, field order, field names
and field types are unchanged. Every controller was updated to import the records from `web.dto`;
`ApiExceptionHandler` and `ApiExceptionHandlerTest` now import `hei.school.web.dto.ErrorResponse`.
`mvn -B clean verify` after this step: **151 tests, 0 failures, 0 errors, BUILD SUCCESS**.

### 13.3 Step 3 — domain-to-response mapping on response records

Commit `299f2b6` moved each domain-to-response mapping into a static `from(...)` factory on the
response record that owns the JSON shape:

| Response record | Factory | Source domain type |
| --- | --- | --- |
| `ExerciseResponse` | `from(Exercise)` | `Exercise` |
| `ExerciseCreatedResponse` | `from(Exercise)` | `Exercise` |
| `ExerciseStartResponse` | `from(ExerciseStart)` | `ExerciseStart` |
| `SubmissionResponse` | `from(SubmissionReceipt)` | `SubmissionReceipt` |
| `SubmissionDetails` | `from(SubmissionReview)` | `SubmissionReview` |
| `GradeResponse` | `from(Grade)` | `Grade` |
| `StudentSummary` | `from(Student)` | `Student` |
| `TranscriptResponse` | `from(Transcript)` | `Transcript` |
| `TranscriptLineResponse` | `from(TranscriptEntry)` | `TranscriptEntry` |

The two private mapping helpers in the controllers (`ExerciseController.responseOf(Exercise)` and
`StudentController.lineOf(TranscriptEntry)`) were removed, as were the inline field-by-field
response constructions. `SubmissionResponse.from` keeps the existing late/on-time message wording.
Request records and `ErrorResponse` have no domain mapping and no factory.

No mapper class was added: each mapping is needed in only one place (the response record), and the
static factory is the smallest coherent home for it. The dependency direction is now explicit:
`hei.school.web.dto` imports `hei.school.domain` for the read-side mapping, while `hei.school.domain`
imports nothing from `hei.school.web` (verified by search). The controllers only call the service,
choose the HTTP status and return the response record produced by its factory.
`mvn -B clean verify` after this step: **151 tests, 0 failures, 0 errors, BUILD SUCCESS**.

### 13.4 Step 4 — constraints and possible follow-ups

No route, JSON field name, field type, validation message or HTTP status was changed. In particular,
the request record fields explicitly mentioned by the prompt remain untouched:

- `ExerciseRequest.deadline` stays a `String` annotated with
  `@Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}", message = "L'échéance doit être au format AAAA-MM-JJ")`;
- `ExerciseRequest.maxPoints` stays a `Double` annotated with
  `@Positive(message = "Le barème doit être positif")`.

Possible follow-ups, deliberately not done because they would change the public contract:

1. **`ExerciseRequest.deadline` as `LocalDate`:** would move date-format parsing into Jackson and
   change the accepted JSON type and the deserialization error message/status path. Keep `String`
   until the API contract can change.
2. **`ExerciseRequest.maxPoints` (and response numeric fields) as `BigDecimal`:** would avoid
   `Double` to `BigDecimal` conversion (the service currently calls `BigDecimal.valueOf`), but it
   changes the request/response field type and JSON number handling. It should be treated as an API
   evolution, not a file-organization refactor.
3. `ExerciseRequest` still allows `null` deadline/duration individually because the "deadline or
   duration" rule is contextual and stays a business rule; adding `@NotNull` would duplicate or
   contradict that rule.

### 13.5 Final verification and controller design checklist

Final command run on `2026-12-16` on branch `main` (after commits `fe13726`, `ff5d196`, `299f2b6`):

```
mvn -B clean verify
```

Real result:

```
[INFO] Tests run: 151, Failures: 0, Errors: 0, Skipped: 0
[INFO] All coverage checks have been met.
[INFO] BUILD SUCCESS
```

- 151 tests, 0 failures, 0 errors, 0 skipped (53 integration on PostgreSQL 17, 98 unit);
- JaCoCo line coverage 565/574 = 98,4 % (gate 70 % met); branch coverage 138/164 = 84,1 %,
  not enforced by the gate;
- Flyway applied the 2 migrations on the fresh test database.

**AGENTS.md design checklist — controllers:**

- **Cohesion:** each controller now has one reason to change: the HTTP contract of its resource
  (routes, status codes, request validation trigger, response factory selection). The record
  definitions, validation annotations and domain-to-response field mappings no longer live in the
  controllers; the four controllers are 28–60 lines long. `StudentController` still coordinates the
  student list and transcript reads, and `SubmissionController` exposes both submit and read routes,
  because both belong to the same HTTP resource and to the existing service boundaries; splitting
  them would be a route-organization change outside this task.
- **Coupling:** controllers depend on their service, on the request records for binding/validation
  and on the response factories; changing a JSON field now touches only its `web.dto` record, and
  changing a domain field touches the relevant `from(...)` factory and compiler-visible call sites.
  The dependency `web -> service`/`domain` is one-way; `domain` still has no import from `web`.
- **Proportion:** no mapper class, no new service and no new HTTP layer were added. Static factories
  sit on the response records, reusing the existing records; request records keep their existing
  annotations and messages, and business rules remain in the services. `GradesExportController`
  returns raw CSV text and deliberately has no response record, since forcing a DTO there would be
  abstraction without a need.

---

# Part D — Comments and names

Task: remove comments that only restate what the code says. Keep or add a comment only when it
states a reason, a constraint, or a contract the signature cannot express (ordering, null meaning,
failure behavior, units, thread-safety, idempotency). This part changes no behavior, route or JSON.

## 14. Comment inventory across `src/main`

Verdicts: **remove** = restates the code; **keep** = states a reason, constraint or hidden contract;
**rename** = the comment reveals that the name does not say what the method does.

`KilasyApplication.java` and `V1__create_schema.sql` have no comments. The files without any
Javadoc or comment are listed at the end of this section.

### 14.1 `domain`

| File | Comment / Javadoc | Verdict | Reason / action |
| --- | --- | --- | --- |
| `DuplicateSubmissionException.java` | Class Javadoc (l.3-5): "The student already submitted this exercise." | remove | Restates the class name and the exception message. |
| `Exercise.java` | Class Javadoc summary (l.7): "An exercise published by a teacher." | remove | Restates the record name and `teacherId`. |
| `Exercise.java` | `@param id`, `@param teacherId`, `@param title`, `@param description` | remove | Trivial restatement of the component names. |
| `Exercise.java` | `@param maxPoints` "the scale of the exercise, the points are counted on it" | keep | Domain meaning/scale of the field. |
| `Exercise.java` | `@param deadline` "the day after which a submission is late, `null` when the exercise has none" | keep | Null meaning and lateness boundary. |
| `Exercise.java` | `@param durationMinutes` "the duration of a timed exercise, `null` when the exercise is not timed" | keep | Null meaning; field name carries the unit. |
| `Exercise.java` | `window()` Javadoc (l.26-30) | remove | Restates `return new FixedDeadline(deadline)` and the method name. |
| `ExerciseNotFoundException.java` | Class Javadoc (l.3-5) "The exercise does not exist." | remove | Restates class name and message. |
| `ExerciseNotStartedException.java` | Class Javadoc (l.3-5) | remove | Restates class name and message. |
| `ExerciseNotTimedException.java` | Class Javadoc (l.3-5) | remove | Restates class name and message. |
| `ExerciseStart.java` | Class Javadoc summary (l.6) | remove | Restates the record name. |
| `ExerciseStart.java` | `@param exerciseId`, `@param studentId`, `@param startedAt` | remove | Trivial restatement of component names. |
| `ExerciseStart.java` | `@param durationMinutes` "the duration of the exercise, in minutes" | keep | Unit. |
| `ExerciseStart.java` | `@param endsAt` "the moment the student must have finished" | keep | Meaning of the computed end moment. |
| `ExerciseStart.java` | `@param newlyStarted` "whether the exercise was started by this very request" | keep | Boolean contract that the status selection depends on. |
| `ExerciseTimeExpiredException.java` | Class Javadoc (l.5-7) | remove | Restates class name and message. |
| `ExportedGrade.java` | Class Javadoc summary (l.8) "A graded submission..." | keep, corrected | States the export purpose; the wording is corrected because ungraded submissions are also exported (`rawPoints` may be null). |
| `ExportedGrade.java` | `@param reference`, `studentName`, `email`, `cohort`, `exerciseTitle`, `deadline`, `submittedAt` | remove | Trivial restatement of component names. |
| `ExportedGrade.java` | `@param rawPoints` "`null` when the submission is not graded yet" | keep | Null meaning. |
| `ExportedGrade.java` | `@param maxPoints` "the scale of the exercise" | keep | Domain scale needed to interpret the points. |
| `FixedDeadline.java` | Class Javadoc (l.8-16): fixed-day window and the lateness rule (10 % per started day, 50 % cap, no deadline = no late submission) | keep | Domain rule and reason for the record. |
| `FixedDeadline.java` | `@param deadline` "`null` when the exercise has none" | keep | Null meaning. |
| `FixedDeadline.java` | `PENALTY_PER_DAY` comment | keep | Domain meaning of the constant. |
| `FixedDeadline.java` | `MAX_PENALTY_DAYS` comment | keep | Domain meaning/cap of the constant. |
| `FixedDeadline.java` | `penaltyRate` description (10 %/50 % rule) | keep | States the exact penalty contract. |
| `FixedDeadline.java` | `penaltyRate` `@param submittedAt` | remove | Trivial restatement of the parameter name. |
| `FixedDeadline.java` | `penaltyRate` `@return` "between 0 and 0.5" | keep | Range contract not expressible by `BigDecimal`. |
| `Grade.java` | Class Javadoc summary (l.6) | remove | Restates the record name. |
| `Grade.java` | `@param submissionId`, `@param exerciseTitle`, `@param feedback` | remove | Trivial restatement of component names. |
| `Grade.java` | `@param rawPoints`, `@param maxPoints`, `@param gradeOutOf20`, `@param late` | keep | Scale, out-of-20 and lateness semantics that the types do not express. |
| `Grades.java` | Class Javadoc (l.6-12) | keep | Single source of truth, scale 20, half-up rounding rule, purity. |
| `Grades.java` | `GRADE_SCALE`, `DECIMALS`, `ROUNDING` comments | keep | Domain meaning/unit/single rounding rule. |
| `Grades.java` | `gradeOutOf20` description and `@param rawPoints`/`@param maxPoints` constraints | keep | Formula, rounding and strict-positivity constraint. |
| `Grades.java` | `gradeOutOf20` `@return` | remove | The method name already says out of 20. |
| `Grades.java` | `gradeOutOf20` `@throws IllegalArgumentException` | keep | Failure condition. |
| `Grades.java` | `applyPenalty` description, `@param grade`, `@param penaltyRate` and `@throws` | keep | Rounding rule, input units/range and failure condition. |
| `Grades.java` | `applyPenalty` `@return` | keep | Adds the out-of-20 result scale. |
| `InvalidGradeException.java` | Class Javadoc (l.5-7) | keep | States what "invalid grade" means (outside the exercise scale), which the constructor signature does not. |
| `InvalidRequestException.java` | Class Javadoc (l.3-7) | keep | States the user-facing message contract (translated by the advice). |
| `Student.java` | Class Javadoc summary (l.3) | remove | Restates the record name. |
| `Student.java` | `@param id`, `@param fullName` | remove | Trivial restatement of component names. |
| `Student.java` | `@param reference` "school reference", `email` "used to send the grades", `phone` "used to send the SMS", `cohort` "promotion" | keep | Domain meaning/why the fields exist. |
| `Student.java` | `firstName()` Javadoc (l.21) | keep | States the notification purpose; implementation `split(" ")[0]` matches the sample data. |
| `StudentExercise.java` | Class Javadoc summary (l.6-7) | remove | Restates the record name and components. |
| `StudentExercise.java` | `@param exercise` | remove | Trivial restatement. |
| `StudentExercise.java` | `@param submission` "empty when the student did not submit" and `@param startedAt` "empty when it was never started" | keep | Empty `Optional` meaning. |
| `StudentNotFoundException.java` | Class Javadoc (l.3-5) | remove | Restates class name and message. |
| `Submission.java` | Class Javadoc summary (l.6-7) | remove | Restates the record name/fields. |
| `Submission.java` | `@param id`, `exerciseId`, `studentId`, `submittedAt`, `feedback` | remove | Trivial restatement of component names. |
| `Submission.java` | `@param content` "the code of the student", `@param repoUrl` "the link to the repository" | keep | Clarifies the meaning of ambiguous field names. |
| `Submission.java` | `@param rawPoints` "`null` when the submission is not graded yet" | keep | Null meaning. |
| `SubmissionNotFoundException.java` | Class Javadoc (l.3-5) "The submission to grade does not exist." | remove | Restates the class name; "to grade" is also inaccurate because `SubmissionService.read` throws it too. |
| `SubmissionReceipt.java` | Class Javadoc summary (l.5-6) | remove | Restates the record name/purpose. |
| `SubmissionReceipt.java` | `@param id`, `@param submittedAt` | remove | Trivial restatement. |
| `SubmissionReceipt.java` | `@param late` "sent after the deadline" | keep | Meaning of the boolean. |
| `SubmissionReview.java` | Class Javadoc (l.5-8) | keep | States the purpose of the aggregate (what the teacher reads before grading); trivial `@param submission`/`@param exercise` removed. |
| `SubmissionReview.java` | `@param gradeOutOf20` "`null` when not graded yet" and `@param late` "sent after the deadline" | keep | Null meaning and lateness meaning. |
| `SubmissionToGrade.java` | Whole class Javadoc (l.3-7) | remove | Restates the record name and components; purpose is carried by the name. |
| `SubmissionWindow.java` | Class Javadoc (l.5-10) | keep | Composition design reason ("composed, not inherited"). |
| `SubmissionWindow.java` | `isLate` Javadoc (l.13-18) | remove | Restates the method name and parameters. |
| `SubmissionWithExercise.java` | Whole class Javadoc (l.3-8) | remove | Restates the record name and components. |
| `TimeLimit.java` | Class Javadoc (l.6-16) | keep | Semantics, and the explicit fact that it is not wired into API/DB (reason/limitation). |
| `TimeLimit.java` | `@param startedAt` | remove | Trivial restatement. |
| `TimeLimit.java` | `@param limit` "the duration of the exercise" | keep | Meaning of `limit`. |
| `TimeLimit.java` | `endsAt()` Javadoc (l.33-37) | remove | Restates the method name/body. |
| `Transcript.java` | Class Javadoc summary (l.8-9) | keep | States the structural contract "one line per exercise of the school". |
| `Transcript.java` | `@param reference`, `student`, `email`, `cohort`, `exercises` | remove | Trivial restatement of component names. |
| `Transcript.java` | `@param average` "`null` when nothing is graded yet" | keep | Null meaning. |
| `TranscriptEntry.java` | Whole class Javadoc (l.7-11) | remove | Summary restates the record; the paragraph "fields ... absent, not null" is factually wrong for the domain record (the fields are null; only `TranscriptLineResponse` omits them from JSON). |

### 14.2 `notification`

| File | Comment / Javadoc | Verdict | Reason / action |
| --- | --- | --- | --- |
| `EmailGradeNotifier.java` | Class Javadoc (l.15-20) | keep | Responsibility, and the failure contract: a mail server down is logged and does not fail grading because the grade is saved. |
| `EmailGradeNotifier.java` | `gradePublished` Javadoc (l.35-40) | remove | Restates the interface method and parameter names. |
| `EmailGradeNotifier.java` | Inline catch comment (l.53) "The grade is saved: a failing notification must not fail the grading." | keep | Why the `MailException` is caught and logged. |
| `SmsGradeNotifier.java` | Class Javadoc (l.12-16) | keep | States why it only logs: the SMS provider is not chosen yet. |
| `SmsGradeNotifier.java` | `gradePublished` Javadoc (l.23-28) | remove | Restates the method and is misleading (the body logs, it does not send an SMS). |

### 14.3 `persistence`

| File | Comment / Javadoc | Verdict | Reason / action |
| --- | --- | --- | --- |
| `JdbcExerciseRepository.java` | Class Javadoc (l.15-20) | keep | Design constraint: only place that knows the columns of `exercise`/`exercise_start`. |
| `JdbcExerciseRepository.java` | `findAll` description "closest deadline first" | keep | Ordering contract (`ORDER BY deadline`). `@return` restates the return type and is removed. |
| `JdbcExerciseRepository.java` | `findById` summary and `@param` | remove | Restates the method name/parameter. |
| `JdbcExerciseRepository.java` | `findById` `@return` "empty when it does not exist" | keep | Empty `Optional` meaning. |
| `JdbcExerciseRepository.java` | `insert` Javadoc "Publishes an exercise and gives its identifier." | rename | Name `insert` hides the domain operation: rename `publish` in Step 3. Keep `@return` identifier and `durationMinutes` unit; remove trivial parameter tags. |
| `JdbcExerciseRepository.java` | `findStart` summary and `@param` | remove | Restates the method name/parameters. |
| `JdbcExerciseRepository.java` | `findStart` `@return` "empty when the student did not start" | keep | Empty `Optional` meaning. |
| `JdbcExerciseRepository.java` | `recordStart` Javadoc (l.111-117) | remove | Restates the method name and parameters. |
| `JdbcGradesExportRepository.java` | Class Javadoc (l.13-18) | keep | Design constraint: only place that knows the queried columns. |
| `JdbcGradesExportRepository.java` | `findAll` description and `@return` | remove | Restates the method/return type; replace with the ordering contract on `ExportedGrades` (verified `ORDER BY st.full_name, e.deadline`). |
| `JdbcStudentRepository.java` | Class Javadoc (l.12-16) | keep | Design constraint on the `student` columns. |
| `JdbcStudentRepository.java` | `findAll` description "by name" | keep | Ordering contract (`ORDER BY full_name`). `@return` removed. |
| `JdbcStudentRepository.java` | `findById` summary and `@param` | remove | Restates the method name/parameter. |
| `JdbcStudentRepository.java` | `findById` `@return` "empty when it does not exist" | keep | Empty `Optional` meaning. |
| `JdbcStudentRepository.java` | `existsById` Javadoc (l.61-66) | remove | Restates the method name/boolean return. |
| `JdbcSubmissionRepository.java` | Class Javadoc (l.19-23) | keep | Design constraint on the `submission` columns. |
| `JdbcSubmissionRepository.java` | `findToGrade` summary and `@param` | remove | Restates the method name/parameter. |
| `JdbcSubmissionRepository.java` | `findToGrade` `@return` "empty when it does not exist" | keep | Empty `Optional` meaning. |
| `JdbcSubmissionRepository.java` | `findById` summary and `@param` | remove | Restates the method name/parameter. |
| `JdbcSubmissionRepository.java` | `findById` `@return` "empty when it does not exist" | keep | Empty `Optional` meaning. |
| `JdbcSubmissionRepository.java` | `existsFor` summary "already submitted an exercise" | keep | States the uniqueness rule; `@param`/`@return` removed as restatements. |
| `JdbcSubmissionRepository.java` | `saveGrade` Javadoc (l.99-105) | remove | Restates the method name and parameters. |
| `JdbcSubmissionRepository.java` | `insert` Javadoc "Records a submission and gives its identifier." | rename | Name `insert` hides the domain operation: rename `recordSubmission` in Step 3. Keep `@return` identifier; remove trivial parameter tags. |
| `JdbcTranscriptRepository.java` | Class Javadoc (l.14-19) | keep | Design constraint on the joined columns. |
| `JdbcTranscriptRepository.java` | `findByStudent` summary and `@param` | remove | Restates the method name/parameters. |
| `JdbcTranscriptRepository.java` | `findByStudent` `@return` "one entry per exercise of the school" | keep, completed | Structural contract; add the verified ordering (`ORDER BY e.deadline`). |

### 14.4 `service`

| File | Comment / Javadoc | Verdict | Reason / action |
| --- | --- | --- | --- |
| `Exercises.java` | Class Javadoc (l.11-13) | keep | States that the port covers both exercises and countdowns, which the name alone does not. |
| `Exercises.java` | `findAll` description "closest deadline first" | keep | Ordering contract; `@return` removed. |
| `Exercises.java` | `findById` summary and `@param` | remove | Restates the method name/parameter. |
| `Exercises.java` | `findById` `@return` "empty when it does not exist" | keep | Empty `Optional` meaning. |
| `Exercises.java` | `insert` Javadoc "Publishes an exercise and gives its identifier." | rename | The example given by the prompt: documented as publishing but named `insert`. Rename to `publish`; keep `@return` identifier and `durationMinutes` unit. |
| `Exercises.java` | `findStart` summary and `@param` | remove | Restates the method name/parameters. |
| `Exercises.java` | `findStart` `@return` "empty when the student did not start" | keep | Empty `Optional` meaning. |
| `Exercises.java` | `recordStart` Javadoc (l.54-60) | remove | Restates the method name and parameters. |
| `ExerciseService.java` | Class Javadoc (l.19-24) | keep, trimmed | "The exercise rules of the school" and actor summary restate the class; the idempotency contract ("starting twice keeps the first start") is real and is kept on `start()`. |
| `ExerciseService.java` | `list` description "closest deadline first" | keep | Ordering contract; `@return` removed. |
| `ExerciseService.java` | `read` summary/`@param`/`@return` | remove | Trivial restatement. |
| `ExerciseService.java` | `read` `@throws ExerciseNotFoundException` | keep | Failure behavior. |
| `ExerciseService.java` | `create` Javadoc summary "Publishes an exercise." | rename | Rename `create` to `publish` to match the domain operation; the one-line summary then restates the name and is removed. |
| `ExerciseService.java` | `create` `@param title` mandatory, `deadline` format, `durationMinutes` unit, `maxPoints` default 20, `@throws InvalidRequestException` | keep | Constraints/default/failure behavior not expressible by the types. |
| `ExerciseService.java` | `create` `@param description`, `@param teacherId`, `@return` | remove | Restate the parameters/return type. |
| `ExerciseService.java` | Inline TODO (l.89) on default teacher until authentication exists | keep | States why the default owner exists. |
| `ExerciseService.java` | `start` description "Starts a timed exercise for a student." | remove | Restates the method name. |
| `ExerciseService.java` | `start` paragraph "Starting an exercise already started keeps the first start." | keep | Idempotency contract. |
| `ExerciseService.java` | `start` `@param` and `@return` | remove | Trivial restatement of parameters/return. |
| `ExerciseService.java` | `start` `@throws` lines | keep | Failure conditions. |
| `ExportedGrades.java` | Class Javadoc (l.7-9) | remove | Restates the interface name. |
| `ExportedGrades.java` | `findAll` Javadoc (l.12-16) | replace | Existing text restates the method/return type; replaced by the verified ordering contract on the interface (`ORDER BY st.full_name, e.deadline`). |
| `GradeableSubmissions.java` | Class Javadoc summary (l.9) | remove | Restates the interface name. |
| `GradeableSubmissions.java` | Class Javadoc paragraph (l.11-12) | keep | States why the port is segregated (what grading needs from storage). |
| `GradeableSubmissions.java` | `findToGrade` summary and `@param` | remove | Restates the method name/parameter. |
| `GradeableSubmissions.java` | `findToGrade` `@return` "empty when it does not exist" | keep | Empty `Optional` meaning. |
| `GradeableSubmissions.java` | `saveGrade` Javadoc (l.24-30) | remove | Restates the method name and parameters. |
| `GradeNotifier.java` | Class Javadoc (l.6-11) | keep | Business-vocabulary port and why it knows nothing of a channel. |
| `GradeNotifier.java` | `gradePublished` Javadoc (l.14-19) | remove | Restates the method name and parameters. |
| `GradesExportService.java` | Class Javadoc (l.15-17) | keep | Reason: the registrar's file is opened in Excel with a semicolon separator. |
| `GradesExportService.java` | `exportAsCsv` Javadoc (l.32-36) | remove | Restates the method name/return type. |
| `GradesExportService.java` | `noteOf` comment "empty when it is not graded yet" | keep, completed | Null-to-empty contract; wording completed to mention CSV formatting. |
| `GradesExportService.java` | `formatSubmittedAt` Javadoc (l.71-74) | keep, corrected | Explains the historical file format; corrected because the implementation always writes a dot and at least `0` (`.0` when there is no fraction), as the unit test shows (`2026-11-09 18:00:00.0`). |
| `GradingService.java` | Class Javadoc (l.20-26) | remove | Restates the class/flow; the overbroad "notification never fails grading" claim is not true for arbitrary notifiers and is replaced by the exact save-then-notify order on `grade`. |
| `GradingService.java` | `grade` description "Grades a submission and notifies the student." | keep, completed | Side-effect contract; completed to state that the grade is saved before notifying. |
| `GradingService.java` | `grade` `@param submissionId`, `@param feedback`, `@return` | remove | Trivial restatement. |
| `GradingService.java` | `grade` `@param points` "on the scale of the exercise" | keep | Scale/unit. |
| `GradingService.java` | `grade` `@throws` lines | keep | Failure conditions. |
| `Students.java` | Class Javadoc (l.8-10) | remove | Restates the interface name. |
| `Students.java` | `findAll` description "by name" | keep | Ordering contract; `@return` removed. |
| `Students.java` | `findById` summary and `@param` | remove | Restates the method name/parameter. |
| `Students.java` | `findById` `@return` "empty when it does not exist" | keep | Empty `Optional` meaning. |
| `Students.java` | `existsById` Javadoc (l.28-33) | remove | Restates the method name/boolean return. |
| `StudentService.java` | Class Javadoc (l.9-11) | remove | Restates the class name. |
| `StudentService.java` | `list` description "by name" | keep | Ordering contract; `@return` removed. |
| `StudentSubmissions.java` | Class Javadoc (l.7-12) | keep | States the transcript port's scope (every school exercise plus one student's work). |
| `StudentSubmissions.java` | `findByStudent` summary and `@param` | remove | Restates the method name/parameter. |
| `StudentSubmissions.java` | `findByStudent` `@return` "one entry per exercise of the school" | keep, completed | Structural contract; add the verified ordering (`ORDER BY e.deadline`). |
| `Submissions.java` | Class Javadoc summary (l.8-9) | remove | Restates the interface name. |
| `Submissions.java` | Class Javadoc paragraph (l.11-12) | keep | States why the port is segregated (uniqueness and recording). |
| `Submissions.java` | `existsFor` summary "already submitted an exercise" | keep | Uniqueness rule; `@param`/`@return` removed. |
| `Submissions.java` | `insert` Javadoc "Records a submission and gives its identifier." | rename | Name `insert` is technical: rename to `recordSubmission`. Keep `content`/`repoUrl` meanings and `@return` identifier; remove trivial parameters. |
| `Submissions.java` | `findById` summary and `@param` | remove | Restates the method name/parameter. |
| `Submissions.java` | `findById` `@return` "empty when it does not exist" | keep | Empty `Optional` meaning. |
| `SubmissionService.java` | Class Javadoc (l.23-29) | remove | Restates the class name and the method flows. |
| `SubmissionService.java` | `submit` summary/`@param`/`@return` | remove | Restates the method name/parameters/return type. |
| `SubmissionService.java` | `submit` `@throws` lines | keep | Failure conditions (invalid request, unknown exercise/student, duplicate, not started, expired). |
| `SubmissionService.java` | `read` description "with the grade it has, if it has one" | keep | States that the grade may be absent; trivial `@param`/`@return` removed. |
| `SubmissionService.java` | `read` `@throws SubmissionNotFoundException` | keep | Failure behavior. |
| `SubmissionService.java` | `gradeOf` comment "`null` when the submission is not graded yet" | keep | Null meaning. |
| `TranscriptService.java` | Class Javadoc (l.24-26) | remove | Restates the class name and the transcript completeness already stated on `build`. |
| `TranscriptService.java` | `build` summary and `@param` | remove | Restates the method name/parameter. |
| `TranscriptService.java` | `build` `@return` "one line per exercise of the school" | keep | Structural contract. |
| `TranscriptService.java` | `build` `@throws StudentNotFoundException` | keep | Failure behavior. |

### 14.5 `web` and `web.dto`

| File | Comment / Javadoc | Verdict | Reason / action |
| --- | --- | --- | --- |
| `ApiExceptionHandler.java` | Class Javadoc (l.24-31) | keep | HTTP failure contract and security constraint (generic 500 without internal detail, logged with cause). |
| `ExerciseController.java` | Class Javadoc (l.23-25) | remove | Restates the controller's routes/actors. |
| `GradesExportController.java` | Class Javadoc (l.9-11) | remove | Restates the class name. |
| `GradingController.java` | Class Javadoc (l.16-18) | remove | Restates the class name. |
| `StudentController.java` | Class Javadoc (l.16-18) | remove | Restates the routes. |
| `SubmissionController.java` | Class Javadoc (l.19-21) | remove | Restates the routes/actors. |
| `ErrorResponse.java` | Class Javadoc summary (l.3-5) | remove | Restates the record name. |
| `ErrorResponse.java` | `@param error` "the reason of the rejection, written for the user" | keep | Contract: the message is user-facing. |
| `ExerciseCreatedResponse.java` | Class Javadoc (l.7-9) | remove | Restates the record name. |
| `ExerciseRequest.java` | Class Javadoc summary (l.7-9) | remove | Restates the record name. |
| `ExerciseRequest.java` | `@param title` mandatory, `@param description` | remove | Restates the Bean Validation annotation/component name. |
| `ExerciseRequest.java` | `@param deadline` format AAAA-MM-JJ | remove | Restates the `@Pattern` annotation and its message. |
| `ExerciseRequest.java` | `@param durationMinutes` "in minutes" and `@param maxPoints` "20 by default" | keep | Unit and service default not visible in the record. |
| `ExerciseRequest.java` | `@param teacherId` "the teacher who owns the exercise" | keep | Domain ownership meaning. |
| `ExerciseResponse.java` | Class Javadoc (l.7-9) | remove | Restates the record name. |
| `ExerciseStartRequest.java` | Class Javadoc (l.5-7) | remove | Restates the record name. |
| `ExerciseStartResponse.java` | Class Javadoc (l.7-9) | remove | Restates the record name. |
| `GradeRequest.java` | Class Javadoc summary (l.5-7) | remove | Restates the record name. |
| `GradeRequest.java` | `@param points` "on the scale of the exercise" and `@param feedback` "the comment of the teacher" | keep | Scale/meaning of the fields. |
| `GradeResponse.java` | Class Javadoc (l.5-7) | remove | Restates the record name. |
| `StudentSummary.java` | Class Javadoc summary (l.7-9) | remove | Restates the record name. |
| `StudentSummary.java` | `@param id`, `reference`, `email`, `phone`, `cohort` | remove | Trivial restatement of component names. |
| `StudentSummary.java` | `@param fullName` "published under the historical field name `full_name`" | keep | Reason for the preserved JSON name (`@JsonProperty`). |
| `SubmissionDetails.java` | Class Javadoc summary (l.11-13) | remove | Restates the record name. |
| `SubmissionDetails.java` | Class Javadoc paragraph (l.14) "fields of the grade are absent from the JSON when not graded yet" | keep | JSON contract (verified by `@JsonInclude(NON_NULL)` and `from` setting them null when `!review.isGraded()`). |
| `SubmissionRequest.java` | Class Javadoc summary (l.5-7) | remove | Restates the record name. |
| `SubmissionRequest.java` | `@param studentId` mandatory | remove | Already expressed by `@NotNull` and its message. |
| `SubmissionRequest.java` | `@param content` "the code of the student" and `@param repoUrl` "the link to the repository" | keep | Clarifies ambiguous field names. |
| `SubmissionResponse.java` | Class Javadoc (l.7-9) | remove | Restates the record name. |
| `TranscriptLineResponse.java` | Class Javadoc summary (l.11-13) | remove | Restates the record name. |
| `TranscriptLineResponse.java` | Class Javadoc paragraph (l.14) "fields that do not apply ... absent from the JSON, not null" | keep | JSON contract (verified with `@JsonInclude(NON_NULL)`). |
| `TranscriptResponse.java` | Class Javadoc (l.8-10) | remove | Restates the record name. |

### 14.6 Resources

| File | Comment | Verdict | Reason / action |
| --- | --- | --- | --- |
| `application.properties` | l.8 "Flyway owns the schema and the demo data (src/main/resources/db/migration)." | keep | Reason/constraint: source of schema/data. |
| `application.properties` | l.9 "Existing databases created before the migrations are baselined and keep their data." | keep | Explains `baseline-on-migrate=true`. |
| `V2__seed_demo_data.sql` | `-- Teachers (ids 1 and 2)`, `-- Students (ids 1 to 6)`, `-- Exercises (ids 1 to 5)` | remove | Restate the table and ids in the rows immediately below. |
| `V2__seed_demo_data.sql` | `-- Submissions: Bubble sort (deadline 10/11, max 20)`, `Stack and queue (deadline 14/11, max 10)`, `SQL queries with joins (deadline 17/11, max 40)` | keep | Add the exercise/deadline/scale context of each seed scenario. |
| `V2__seed_demo_data.sql` | `-- Realign the sequences after inserting explicit ids` | keep | Why the sequence reset runs after explicit id inserts. |

Files with no comments at all: `KilasyApplication.java` and `V1__create_schema.sql`.

## 15. Step 2 — restating comments removed, kept contracts verified

Commit `c629f3c` applied the **remove** and **keep** verdicts of the inventory. The removed comments
were the exception, record, controller, DTO and method Javadoc that only repeated names, types or
messages, plus the trivial `@param`/`@return` tags. Kept comments were checked against the
implementation before staying; four of them had to be corrected or completed:

1. `ExportedGrade`: "A graded submission" was inaccurate because ungraded submissions are exported
   with `rawPoints == null`; corrected to "A submission, as the registrar's office needs it...".
2. `TranscriptEntry`: the paragraph "The fields that do not apply to the line are absent, not null"
   described the JSON DTO, not the domain record. Removed from `TranscriptEntry`; the contract stays
   on `TranscriptLineResponse`, where `@JsonInclude(NON_NULL)` makes it true.
3. `GradingService`: the class Javadoc claimed "The notification never fails the grading", which the
   service does not enforce for arbitrary notifiers. The exact contract is kept on `grade()`:
   "Computes the grade of a submission, saves it, then notifies the student." The mail-failure
   contract remains on `EmailGradeNotifier` and its catch comment.
4. `GradesExportService.formatSubmittedAt`: corrected because the implementation always writes a
   dot and at least `0` (`2026-11-09 18:00:00.0` in `GradesExportServiceTest`), not only when a
   fraction exists. Also completed the CSV formatting wording on `noteOf`.

Ordering contracts were checked against the SQL and stated where they add information:
`ExportedGrades.findAll` / `JdbcGradesExportRepository` (`ORDER BY st.full_name, e.deadline`),
`StudentSubmissions.findByStudent` / `JdbcTranscriptRepository` (`ORDER BY e.deadline`), alongside
the existing orderings on exercises and students. The inaccurate "submission to grade" wording of
`SubmissionNotFoundException` was removed with its restating Javadoc.

`mvn -B clean verify` after Step 2: **151 tests, 0 failures, 0 errors, BUILD SUCCESS**.

## 16. Step 3 — names revealed by the comments

Commit the Step 3 change (this commit) renamed only internal Java methods; no route, JSON field,
field type, validation message or HTTP status changed.

| Old name | New name | Where | Why |
| --- | --- | --- | --- |
| `Exercises.insert(...)` | `Exercises.publish(...)` | `service/Exercises.java` | Documented "Publishes an exercise and gives its identifier": `insert` named the SQL detail, not the domain operation. |
| `JdbcExerciseRepository.insert(...)` | `JdbcExerciseRepository.publish(...)` | `persistence/JdbcExerciseRepository.java` | Same port implementation. |
| `ExerciseService.create(...)` | `ExerciseService.publish(...)` | `service/ExerciseService.java`, `web/ExerciseController.java`, `ExerciseServiceTest`, `RequestValidationTest` | The service operation is publishing an exercise; the Javadoc said "Publishes an exercise". |
| `Submissions.insert(...)` | `Submissions.recordSubmission(...)` | `service/Submissions.java` | Documented "Records a submission and gives its identifier": `insert` named persistence, not the operation. |
| `JdbcSubmissionRepository.insert(...)` | `JdbcSubmissionRepository.recordSubmission(...)` | `persistence/JdbcSubmissionRepository.java` | Same port implementation. |
| `FakeSubmissions.insert(...)` | `FakeSubmissions.recordSubmission(...)` | test fake | Keeps the test double implementing the renamed port. |

After the renames, the one-line summaries "Publishes an exercise and gives its identifier." and
"Records a submission and gives its identifier." only repeated the new names; they were removed and
the informative tags (`durationMinutes` unit, `content`/`repoUrl` meanings, identifier return) stay.

## 17. Final verification

Final command on `2026-12-16` on branch `main` (after the inventory commit `19c8d9c`, the comment
removal commit `c629f3c` and the Step 3 commit):

```
mvn -B clean verify
```

Real result:

```
[INFO] Tests run: 151, Failures: 0, Errors: 0, Skipped: 0
[INFO] All coverage checks have been met.
[INFO] BUILD SUCCESS
```

- 151 tests, 0 failures, 0 errors, 0 skipped;
- JaCoCo line coverage 565/574 = 98,4 % (70 % gate met); branch coverage 138/164 = 84,1 %;
- Flyway applied the 2 migrations on the fresh PostgreSQL 17 test database.

No behavior, route, JSON field, field type, validation message or HTTP status was changed. Nothing
was pushed.
