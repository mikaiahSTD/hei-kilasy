# Audit of commit C1 — Late penalty

> Scope: the repository **as it is at commit C1** (`a498f7f`, message `C1`).
> Method: read-only audit; every claim is labelled **[Verified]** (ran it, or traced it to a precise line) or **[Inferred]** (reasoned from reading). No file outside `docs/audit/english/` was modified. The previous commit is the initial release `0d10872` (`feat: initial release of Kilasy 1.3.0`); its lighter but scored analysis is in the **Appendix** at the end of this file.
> Build check at C1: `mvn -B clean package` (run in a worktree at `a498f7f`) ended in `BUILD SUCCESS`; the Surefire step printed `No tests to run` **[Verified]**. The runtime scenarios below were run against a PostgreSQL 17 container and Mailpit started with the project's own `compose.yaml` **[Verified]**.

## Table of contents

- [0. TL;DR](#0-tldr)
- [1. Snapshot](#1-snapshot)
- [2. Acceptance criteria check](#2-acceptance-criteria-check)
- [3. Code inventory and responsibility map](#3-code-inventory-and-responsibility-map)
- [4. Findings register](#4-findings-register)
  - [4.1 Summary table](#41-summary-table)
  - [4.2 Detailed entries](#42-detailed-entries)
  - [4.3 Coverage checklist](#43-coverage-checklist)
  - [4.4 Beyond the course](#44-beyond-the-course)
- [5. Course conformity matrix](#5-course-conformity-matrix)
  - [5.1 Chapter 1 — Clean code](#51-chapter-1--clean-code)
  - [5.2 Chapter 2 — Design](#52-chapter-2--design)
  - [5.3 CUPID per letter](#53-cupid-per-letter)
  - [5.4 Eight-question design grid, proportion, and what is sound](#54-eight-question-design-grid-proportion-and-what-is-sound)
- [6. Progress dashboard](#6-progress-dashboard)
- [7. Improvement plan](#7-improvement-plan)
- [8. Exam preparation](#8-exam-preparation)
- [Appendix — Initial commit (`0d10872`)](#appendix--initial-commit-0d10872)

---

## 0. TL;DR

**Five most important weaknesses of C1**

1. **The penalty rule is copied four times with three different roundings** (`src/main/java/hei/school/SubmissionController.java:102-105`, `:141-144`, `GradeReport.java:66-70`, `CsvExport.java:39-42`). The demo student Emma (27.5/40) already shows the defect at C1: the grading endpoint answers `13.8` and the CSV export writes `13,7` for the same submission [Verified: ran both endpoints at C1]. This breaks the "same value in grading, report and export" criterion and violates the single-source-of-truth rule (`source unique de vérité`).
2. **A confirmed business rule (`règle métier confirmée`) was copied instead of extracted.** C1 had to touch three classes for one rule; it edited the three existing copies instead of creating one authoritative calculation, so the next change to the percentage or cap will again require four edits with three roundings.
3. **`grade()` is a 62-line method with five reasons to change** (`SubmissionController.java:111-172`): HTTP validation, SQL persistence, penalty and grade computation, email notification, JSON response. This is a textbook single-responsibility (`responsabilité unique`) and focused-function (`fonction ciblée`) failure.
4. **The grading write is followed by an unguarded email send** (`SubmissionController.java:133-134` then `:161`). The grade row is committed before `mailSender.send(...)`; if the mail server is down the client gets HTTP 500 although the grade is saved, and no transaction or compensation exists. The same pattern was observed on the sibling C2 commit at the identical lines [Verified runtime at C2; C1 lines identical by code trace].
5. **Hidden dependencies (`dépendances cachées`) and untyped data are everywhere**: raw column names (`raw_points`, `max_points`, `deadline`, `submitted_at`) are strings repeated in three classes, rows are `Map<String, Object>` with unchecked casts such as `(BigDecimal) row.get("raw_points")`, and a single-column schema change breaks code the compiler never checks.

**The one thing C1 does well**

The **arithmetic of the business requirement is right for the requested examples** and is actually runnable end to end: the 10 % per started day of delay (`jour entamé`), the 50 % cap and the "late starts after the deadline day" interpretation produce exactly `16.0 → 14.4 → 11.2 → 8.0` in grading, and the zero floor is guaranteed structurally (penalty capped at 0.5, points validated to `0..max`). There is no gratuitous abstraction (`sur-abstraction`) and no inheritance.

**Overall verdict**

C1 is a **functional but non-conforming local patch (`correctif local`)**. It satisfies the numeric examples and the "never negative" criterion, fails the cross-channel consistency criterion, and lowers the course scores compared with the initial commit: maintainability, duplication, SRP, open/closed and naming all regress because the rule was duplicated in place. **Overall score at C1: 2.00 / 5** (initial commit: 2.36 / 5).

---

## 1. Snapshot

### 1.1 Commit and change set

| Item | Value |
| --- | --- |
| Commit | `a498f7f` — message `C1` **[Verified: `git log`]** |
| Previous commit | `0d10872` — `feat: initial release of Kilasy 1.3.0` |
| Files changed | `src/main/java/hei/school/CsvExport.java` (+5 / -0) **[Verified: `git diff --numstat`]** |
| | `src/main/java/hei/school/GradeReport.java` (+5 / -1) |
| | `src/main/java/hei/school/SubmissionController.java` (+10 / -4) |
| Total | 3 files, 20 insertions, 5 deletions. No file added or removed, **no test file**, `pom.xml` unchanged (still identical from the initial commit through C3) |
| Purpose per file | `SubmissionController`: apply the penalty in `GET /submissions/{id}` (`:102-105`) and in `PUT /submissions/{id}/grade` (`:141-144`). `GradeReport`: apply the penalty to each graded line of the transcript (`:66-70`). `CsvExport`: read the deadline and the submission timestamp and apply the penalty to the exported grade (`:37-42`). No other line of behaviour changed [Verified: full `git diff 0d10872 a498f7f` read]. |

### 1.2 Mechanism of the change request

The client asked: *late submissions are penalised by 10 % of the grade per started day of delay, capped at 50 %; the result must be the same in grading, grade report and CSV export; an on-time submission is not penalised; a grade is never negative.*

The implementation computes the rule **from scratch in every place that converts `raw_points` to a grade out of 20**:

1. A deadline is a SQL `DATE`, so the end of the deadline day is `deadline.plusDays(1).atStartOfDay()` (`SubmissionController.java:102`, `:141`, `GradeReport.java:66`, `CsvExport.java:40`).
2. `minutesLate = Duration.between(deadline + 1 day at 00:00, submittedAt).toMinutes()`.
3. `daysLate = minutesLate <= 0 ? 0 : (minutesLate + 1439) / 1440` — a ceiling division on minutes.
4. `penalty = min(daysLate * 0.10, 0.50)` — in `GradeReport` written as `min(daysLate, 5) * 0.1` (`GradeReport.java:68`).
5. `grade = raw / max * 20 * (1 - penalty)`, then rounded: `Math.round(x * 10) / 10.0` in the two controller places (`SubmissionController.java:105`, `:144`), `BigDecimal` HALF_UP twice in the report (`GradeReport.java:69-70`), `Math.floor(n * 10) / 10` in the export (`CsvExport.java:42`).

Call flow for `PUT /submissions/{id}/grade` at C1 (`SubmissionController.java:111-172`):

```
HTTP PUT /submissions/{id}/grade {points, feedback}
  -> SubmissionController.grade(id, body)                       [lines 111-172]
     -> validate points present / Number                        [113-117]
     -> jdbcTemplate.queryForList(SELECT s.*, e.*, st.* ...)    [119-123]  (DB read)
        -> 404 if empty                                         [124-126]
     -> validate 0 <= points <= max_points                      [128-131]
     -> jdbcTemplate.update(UPDATE submission SET raw_points…)  [133-134]  (DB write, already visible)
     -> recompute deadline/submittedAt/late                     [136-138]  (read from first query)
     -> compute minutesLate, daysLate, penalty, grade           [141-144]  (rule inlined)
     -> build SimpleMailMessage (fixed wording)                 [146-160]
     -> mailSender.send(message)                                [161]      (SMTP side effect)
     -> System.out.println("Email de note envoyé à …")         [162]      (log)
     -> build HashMap response, return 200                      [164-171]
```

`GET /submissions/{id}` (lines 78-109) and `GradeReport.build` (lines 27-89) and `CsvExport.export` (lines 22-60) each contain a **fourth/third/second copy** of the same formula instead of calling a shared rule.

### 1.3 Dependency diagram

Legend: `-->` solid = visible dependency (in the Java source, field type, method call); `-.->` dashed = hidden dependency (`dépendance cachée`: raw SQL column/table names, PostgreSQL-specific syntax, row-map value types that the compiler cannot check). Arrows point from dependent to dependency. The **business / technical boundary** is drawn between the controllers/`GradeReport` (which currently *contain* the business rules) and the technical details at the bottom. C1 has no domain layer between them.

```
                 HTTP clients: student, teacher, registrar
                                     |
        +----------------------------+-------------------------------+
        |                            |                               |
        v                            v                               v
 StudentController          SubmissionController              CsvExport (registrar)
   |          |               |         |        |                  |
   |          |               |         |        |                  |
   |          v               v         v        v                  v
   |     GradeReport     JdbcTemplate JavaMailSender           JdbcTemplate
   |          |               |         |        |                  |
   |          +---------> JdbcTemplate <-------+---------------------+
   |                          |              |
   |                          |              v
   |                          |       SMTP (Mailpit :1025)
   |                          |
   +----> JdbcTemplate -------+-----> PostgreSQL (kilasy)
                              ^
                              :  hidden (dashed) from every SQL-using class:
                              :  table/column names: student, exercise, submission,
                              :  raw_points, max_points, deadline, submitted_at,
                              :  full_name, email, phone, feedback;
                              :  SELECT *, row order "first row" assumption,
                              :  column Java types (BigDecimal, Timestamp, java.sql.Date),
                              :  PostgreSQL cast submitted_at::date (CsvExport),
                              :  schema.sql column constraints.

  ====================== business / technical boundary ======================
  ABOVE (as written at C1): HTTP + SQL + penalty rule + email template all inside
  the controllers and GradeReport; the "business" rule is not separated from the
  technical details below.
  BELOW: JdbcTemplate, PostgreSQL, JavaMailSender, Mailpit, Spring MVC, Tomcat.
```

There is no inheritance arrow at C1 (`Exercise` is a plain mutable bean; see `src/main/java/hei/school/Exercise.java:5-61`).

---

## 2. Acceptance criteria check

### 2.1 Criteria table

| # | Criterion from the client request | Verdict | Evidence |
| --- | --- | --- | --- |
| 1 | 10 % of the grade per started day of delay, capped at 50 %; for 16/20: on time 16, 2 h late (1 started day) 14.4, 3 days late 11.2, 8 days late 8 | **Met** for the given examples | Ran `GET /submissions/1..4` at C1 against the demo data (`data.sql:21-24`: `submitted_at` 2026-11-09 18:00, 2026-11-11 02:00, 2026-11-13 10:00, 2026-11-18 15:00 with deadline 2026-11-10, raw 16/20). Responses: `grade: 16.0` (on time), `14.4` (late `true`), `11.2`, `8.0` **[Verified: runtime at C1]**. |
| 2 | The penalised grade is **the same** in grading, grade report and CSV export | **Not met** | Demo submission 11 (Emma, 27.5/40, deadline 2026-11-17, submitted 2026-11-17 18:30): `PUT /submissions/11/grade` with `{"points":27.5}` returned `"grade":13.8` **[Verified: runtime at C1]**; `GET /exports/grades.csv` wrote `…;non;13,7` for Emma **[Verified: runtime at C1]**; `GradeReport.java:69-70` computes `13.8` by `BigDecimal` HALF_UP **[Verified: code trace at C1]** (and the same `BigDecimal` trace reproduces the updated report value). The 16/20 examples agree only because the numbers are exact in binary/decimal; non-exact values diverge (see 2.2). |
| 3 | An on-time submission is not penalised | **Met** | `minutesLate <= 0` gives `daysLate = 0` in all four places (`SubmissionController.java:103`, `:142`, `GradeReport.java:67`, `CsvExport.java:40`); Alice's submission 1 returned `"late":false,"grade":16.0` **[Verified: runtime at C1]**. The `late` flag itself is computed as `submittedAt.toLocalDate().isAfter(deadline)`/`submitted_at::date > deadline`, consistent with the penalty start at the day after the deadline. |
| 4 | A grade is never negative | **Met** | `points` is validated `0 <= points <= max` before update (`SubmissionController.java:129-131`), `max_points` is `NUMERIC(5,2) NOT NULL DEFAULT 20` (`schema.sql:25`), and the penalty is capped at `0.50` (`Math.min(..., 0.50)`), so the factor `(1 - penalty)` stays in `[0.5, 1]`. Ran the 8-days-late case: `8.0` **[Verified: runtime at C1]**; no code path can produce a negative value while points >= 0 **[Verified: code trace]**. |

**Honest nuance on criterion 2:** it is met for all four exact examples of the request (16/20 gives identical 16.0, 14.4, 11.2, 8.0 in grading, report and export **[Verified: code trace on the same formula for exact decimals; runtime for grading and export]**). It fails in general because rounding is implemented three different ways in four copies. The bug predates C1 in the plain "out of 20" conversion (Emma was already `13.8` in the controller and `13.7` in the export at the initial commit), but **C1 repeated the defect four times** instead of fixing it with a shared calculation.

### 2.2 Functional bugs and edge cases

| Edge case | What C1 does | Finding |
| --- | --- | --- |
| **Rounding of non-exact values** | `Math.round(x*10)/10.0` (half-up for positive doubles), `BigDecimal` HALF_UP after an intermediate rounding to 1 decimal, `Math.floor` truncation. Example: 27.5/40 on time → grading 13.8, report 13.8, export 13.7; 27.5/40 one day late → grading `Math.round(12.375*10)/10 = 12.4`, report `13.8*0.9 = 12.42 → 12.4`, export `Math.floor(12.375*10)/10 = 12.3` [Verified: code trace; the 13.8/13.7 split was run at C1]. | C1-F01, C1-F02 |
| **Partial day / "started day"** | Delay is measured from `deadline.plusDays(1).atStartOfDay()`; any positive minute after that day's midnight counts as 1 started day via `(minutes + 1439) / 1440`; exactly midnight next day is 0 days late (and `late` is false). This matches the request's "2 hours late = 1 started day" example when 2 h late means 02:00 on the day after the deadline date. A submission 1 minute after midnight the next day counts 1 day; 24 h + 1 min counts 2 [Verified: code trace lines `SubmissionController.java:102-104`, `GradeReport.java:66-68`, `CsvExport.java:39-41`]. | C1-F11 (rule should be extractable and tested) |
| **Time zone** | `LocalDateTime.now()` (server default zone) is stored as `TIMESTAMP` (without time zone) via `Timestamp.valueOf(now)` (`SubmissionController.java:62`, `:67`, schema `schema.sql:37`), and compared with `java.sql.Date`/`Timestamp` read back the same way. `CsvExport` additionally casts `s.submitted_at::date` in SQL (`CsvExport.java:26`), which uses the **database session** time zone. If application and database time zones differ, `late` in the export can disagree with the other endpoints [Inferred from lines `SubmissionController.java:86-97`, `CsvExport.java:26`; not run under a shifted DB timezone]. | C1-F10, 4.4 |
| **Null / missing deadline** | At C1, `exercise.deadline` is `DATE NOT NULL` (`schema.sql:26`), so the direct unboxing casts `((java.sql.Date) row.get("deadline")).toLocalDate()` (`SubmissionController.java:61`, `:87`, `:136`, `GradeReport.java:45`, `CsvExport.java:37`) cannot NPE on the current schema. They are still unchecked assumptions: any future nullable deadline (C3 makes it nullable) breaks these casts [Verified: trace at C1; the C3 change is visible at `98f4f92`]. There is no validation of a null deadline in `grade()` either. | C1-F08, C1-F10 |
| **Double submission** | Check-then-insert: `SELECT count(*)` (`SubmissionController.java:55-59`) then `INSERT` (`:65-67`) with only the DB `UNIQUE (exercise_id, student_id)` (`schema.sql:41`) as guard. Two concurrent requests both see count 0; one insert succeeds, the other fails with a DB exception returning HTTP 500 instead of 409 [Inferred from lines; not run concurrently]. | 4.4 |
| **Concurrency on new id** | `Long submissionId = jdbcTemplate.queryForObject("SELECT max(id) FROM submission", Long.class)` after INSERT (`SubmissionController.java:68`). Under concurrency the response can report another request's id [Inferred; not run]. Same pattern in `ExerciseController.java:89`. | C1-F08 / 4.4 |
| **Restarting a timed exercise** | Not applicable at C1: no timed exercise exists (only `deadline`), the concept is introduced by C3. | — |
| **Penalty calculation duplicated for reads** | `GET /submissions/{id}` recomputes the penalty (`SubmissionController.java:102-105`) instead of reading a stored grade, so changing the rule silently changes historical grades displayed by GET and the transcript [Verified: code trace]. | C1-F01 |

---

## 3. Code inventory and responsibility map

The repository has 14 tracked files at C1 (identical set from the initial commit through C3), **no test source directory and no test dependency in `pom.xml`** (dependencies are only `spring-boot-starter-webmvc`, `-jdbc`, `-mail`, `postgresql`; `pom.xml:25-43`) **[Verified]**.

| File | Purpose | Actors who can ask to change it | Distinct reasons to change | Collaborators (direct) |
| --- | --- | --- | --- | --- |
| `src/main/java/hei/school/KilasyApplication.java` (12 lines) | Spring Boot entry point | Ops/platform | 1 | Spring Boot |
| `src/main/java/hei/school/SubmissionController.java` (173 lines) | HTTP endpoints: submit, read submission, grade; contains validation, SQL, penalty rule, email | Students (submission rules), teachers (grading, points range, penalty), communication (email wording/channel), API consumers (response shape), ops/schema (SQL, DB types) | **5+** (per method: `grade()` alone has 5: API validation/shape, persistence, penalty policy, notification content/channel, HTTP response) | `JdbcTemplate`, `JavaMailSender` |
| `src/main/java/hei/school/GradeReport.java` (90 lines) | Builds a student's transcript (`Map`), average; contains grade conversion and penalty copy | Registrar/administration (transcript shape, status labels, average), teachers (grading scale, penalty rule), schema/DBA | 3 | `JdbcTemplate` |
| `src/main/java/hei/school/CsvExport.java` (61 lines) | CSV export for the registrar's office; contains grade conversion and penalty copy | Registrar (columns, separator, ordering, filename), teachers (grade scale, penalty), schema/DBA | 3 | `JdbcTemplate` |
| `src/main/java/hei/school/ExerciseController.java` (99 lines) | List/get/create exercises | Teachers (fields, validation), API consumers, ops/schema | 3 | `JdbcTemplate`, `Exercise` |
| `src/main/java/hei/school/StudentController.java` (35 lines) | List students; delegate transcript to `GradeReport` | Registrar (student fields exposed), API consumers | 2 | `JdbcTemplate`, `GradeReport` |
| `src/main/java/hei/school/Exercise.java` (61 lines) | Mutable bean for exercise JSON/row mapping | Teachers (fields), schema/DBA (columns mirrored) | 2 | used by `ExerciseController` |
| `src/main/resources/schema.sql` (42 lines) | DDL: teacher, student, exercise, submission | DBA/ops, teachers (data model), security/compliance | 3 | PostgreSQL via Spring SQL init |
| `src/main/resources/data.sql` (42 lines) | Demo data (2 teachers, 6 students, 5 exercises, 12 submissions) | Demo/maintenance, QA | 1 | PostgreSQL |
| `src/main/resources/application.properties` (13 lines) | Datasource and mail configuration, SQL init | Ops | 1 | Spring Boot |
| `pom.xml` (53 lines) | Maven build and dependencies (no test tooling) | Ops/build, developers adding libraries or tests | 2 | Maven |
| `compose.yaml` (17 lines) | Local PostgreSQL and Mailpit services | Ops/developers | 1 | Docker |
| `README.md` (85 lines at C1) | API documentation, business rules, examples; states "no authentication yet" (`README.md:45`) | Teachers/students (API users), support | 1–2 | — |
| `.gitignore` | Ignore build/IDE files | Developers | 1 | — |

**The grading method `SubmissionController.grade` (`SubmissionController.java:111-172`)** has **five distinct reasons to change**:

1. **Grading input contract and validation** — clients/teachers send `points` and `feedback`; validation of presence/type/range lives at `:113-117` and `:129-131`.
2. **Persistence / schema** — SQL query and update with raw column names at `:119-123` and `:133-134`; changing a column (e.g. renaming `raw_points`) forces an edit here.
3. **Penalty and conversion policy** — grade out of 20 and 10 %/day capped at 50 % at `:141-144`; a teacher or programme rule change edits this method.
4. **Notification content and channel** — email sender, subject, wording, feedback inclusion, greeting at `:146-162`; the communication team changes this.
5. **HTTP response contract** — `HashMap` keys `id`, `rawPoints`, `maxPoints`, `grade`, `late`, `feedback` and status 200 at `:164-171`.

`GET /submissions/{id}` (`SubmissionController.java:78-109`) duplicates reasons 2, 3 and 5, so the penalty policy currently has **four code sites** (two in `SubmissionController`, one in `GradeReport`, one in `CsvExport`). `CsvExport.export` and `GradeReport.build` each mix three reasons (persistence/schema, teacher grading policy, and their own presentation/output contract), which is why a teacher rule change currently edits a **registrar** class and a **transcript** class.

---

## 4. Findings register

### 4.1 Summary table

| ID | Severity | Location | Course principle violated | Short summary |
| --- | --- | --- | --- | --- |
| C1-F01 | High | `SubmissionController.java:102-105`, `:141-144`, `GradeReport.java:66-70`, `CsvExport.java:39-42` | Ch.1 P6 duplication (`duplication`); Ch.2 2.1 hidden dependencies | The late-penalty rule is implemented four times; a confirmed business rule was copied |
| C1-F02 | High | `SubmissionController.java:105`, `:144` vs `GradeReport.java:69-70` vs `CsvExport.java:42` | Ch.1 P6, one authoritative rounding | Same grade, three roundings: `13.8` in grading/report vs `13.7` in the CSV export |
| C1-F03 | High | `SubmissionController.java:111-172` | Ch.1 P2 focused functions; Ch.2 2.2 SRP (`responsabilité unique`) | `grade()` is 62 lines with five reasons to change (validation, SQL, rule, notification, response) |
| C1-F04 | High | `SubmissionController.java:133-134` + `:161` | Ch.1 P3 explicit side effects (`effet de bord`), partial failure | Grade is committed, then the email is sent unguarded: a mail outage returns HTTP 500 although the grade is saved |
| C1-F05 | Medium | `SubmissionController.java:102-105`, `GradeReport.java:66-70` | Ch.1 P3 (pure vs acting code), Ch.1 P1 naming | The rule is recomputed inline in read paths and its output is not named (no `Grade` value, no `Penalty` type) |
| C1-F06 | Medium | `SubmissionController.java:37-39, 99-100, 114-115, 128, 147, 152`; `GradeReport.java:28-38, 45, 64-65`; `CsvExport.java:35-39, 47-52` | Ch.1 P4 immutability and explicit types (`types explicites`) | `Map<String, Object>` rows with unchecked casts; no record, no value object |
| C1-F07 | Medium | `GradeReport.java:29-31`; `StudentController.java:29-32` | Ch.1 P5 errors, no `null` as absence | Unknown student is signalled by `return null` and a `null` check in the caller |
| C1-F08 | Medium | `SubmissionController.java:80-82, 119-123, 133-134`; `GradeReport.java:34-38`; `CsvExport.java:24-28`; `schema.sql:19-42` | Ch.2 2.1 hidden dependency (`dépendance cachée`), internal knowledge coupling | Column and table names are raw strings repeated in three classes; `SELECT *` + "first row" ordering assumption |
| C1-F09 | Medium | `ExerciseController.java:64-69` | Ch.1 P5 error handling (`gestion des erreurs`) | `catch (Exception)` with a misleading message ("deadline is mandatory") for a format error |
| C1-F10 | Medium | `SubmissionController.java:62, 67`; `CsvExport.java:26`; `schema.sql:37` | Ch.2 2.1 hidden dependency; Ch.1 P5 truthful behaviour | Server local time is stored as `TIMESTAMP`; the export computes "late" with the **database** session time zone |
| C1-F11 | Medium | `SubmissionController.java:103-105, 141-144`; `GradeReport.java:66-68`; `CsvExport.java:40-42` | Ch.1 P1 naming, magic numbers (`nombres magiques`) | `20`, `0.10`, `0.50`, `1439`, `1440`, `10`, `5` are unnamed literals |
| C1-F12 | Low | `SubmissionController.java:79`; `GradeReport.java:27`; `CsvExport.java:35`; `CsvExport.java:17` | Ch.1 P1 naming | `get`, `build`, `n`, `CsvExport` do not say what they do; `late` is an ambiguous flag |
| C1-F13 | Medium | `pom.xml:25-43`; whole repository (no `src/test`) | Ch.1 P0 testability (`testabilité`) | No test tooling and no test: the new rule can only be checked by starting the whole application with a DB and a mail server |
| C1-F14 | Low | `SubmissionController.java:68`; `ExerciseController.java:89` | Ch.2 2.1 internal knowledge coupling | New id obtained with `SELECT max(id)` after the INSERT |
| C1-F15 | Low | `SubmissionController.java:120` (`st.phone`) | Ch.1 P1 naming / minimal dependencies | The grading query fetches `phone` although C1 never uses it (it is used by C2) |
| C1-F16 | Medium | `SubmissionController.java:37, 116` | Ch.1 P5 errors; Ch.1 P4 explicit types | Unchecked casts turn a bad payload into HTTP 500 (`ClassCastException`) instead of a 400 |

### 4.2 Detailed entries

#### C1-F01 — The late-penalty rule exists in four copies (High)

* **Location:** `src/main/java/hei/school/SubmissionController.java:102-105` and `:141-144`; `src/main/java/hei/school/GradeReport.java:66-70`; `src/main/java/hei/school/CsvExport.java:39-42`.
* **Course principle:** Chapter 1, principle 6 — duplication (`duplication`): *one authoritative implementation per business rule; a confirmed business rule must not be copied, even once*. Chapter 2, 2.1 — hidden dependencies.
* **Evidence:**

```java
// SubmissionController.java:141-144  (copy 1: grading)
long minutesLate = java.time.Duration.between(deadline.plusDays(1).atStartOfDay(), submittedAt).toMinutes();
long daysLate = minutesLate <= 0 ? 0 : (minutesLate + 1439) / 1440;
double penalty = Math.min(daysLate * 0.10, 0.50);
double grade = Math.round(points / max * 20 * (1 - penalty) * 10) / 10.0;
```

```java
// GradeReport.java:66-70  (copy 2: transcript)
long minutesLate = java.time.Duration.between(deadline.plusDays(1).atStartOfDay(), submittedAt).toMinutes();
long daysLate = minutesLate <= 0 ? 0 : (minutesLate + 1439) / 1440;
BigDecimal penalty = BigDecimal.valueOf(Math.min(daysLate, 5)).multiply(new BigDecimal("0.1"));
BigDecimal grade = raw.multiply(new BigDecimal("20")).divide(max, 1, RoundingMode.HALF_UP)
        .multiply(BigDecimal.ONE.subtract(penalty)).setScale(1, RoundingMode.HALF_UP);
```

```java
// CsvExport.java:39-42  (copy 3: CSV export)
long minutesLate = deadline == null ? 0
        : java.time.Duration.between(deadline.plusDays(1).atStartOfDay(), submittedAt).toMinutes();
long daysLate = minutesLate <= 0 ? 0 : (minutesLate + 1439) / 1440;
n = n * (1 - Math.min(daysLate * 0.10, 0.50));
```

* **Why it is a problem (cost of change):** the *cost of the next change* is the criterion. Changing the penalty from 10 % to 15 %, or the cap from 50 % to 60 %, or the "started day" definition, requires editing **four** places in **three** classes, and nothing tells the developer that the rule exists in the other three (the compiler cannot check it). A missed copy is a silent divergence between what a teacher sees, what the student sees, and what the registrar exports.
* **Concrete consequence:** the four exact examples of the request happen to agree, but the demo data already diverges (see C1-F02). A teacher who asks "why does the CSV say 13,7 and the screen say 13,8?" has no single place to look; the answer is "it depends which of the four copies you are reading".
* **Recommended fix:** extract one pure calculation (a `Grade`/`Grades` value object plus a `GradingService` that owns the penalty policy) and make all three readers call it — see section 7 (structural change S1).

#### C1-F02 — Same grade, three roundings (High)

* **Location:** `SubmissionController.java:105` and `:144` (`Math.round(... * 10) / 10.0`), `GradeReport.java:69-70` (`BigDecimal` HALF_UP, applied twice: once to the raw conversion, once after the penalty), `CsvExport.java:42` (`Math.floor(n * 10) / 10`).
* **Course principle:** Chapter 1, principle 6 — one authoritative implementation of a rule; principle 5 — messages/behaviour must be truthful (the export is a false statement if it truncates instead of rounding).
* **Evidence:** run at C1 on demo submission 11 (Emma, `raw_points = 27.5`, `max_points = 40`, `data.sql:35`):

```
PUT /submissions/11/grade  {"points":27.5,"feedback":"Bien."}
-> {"feedback":"Bien.","late":false,"maxPoints":40.0,"grade":13.8,"rawPoints":27.5,"id":11}

GET /exports/grades.csv
-> STD24005;Emma;emma@etu.kilasy.test;L3-B;Requêtes SQL avec jointures;2026-11-17;2026-11-17 18:30:00.0;non;13,7
```

  The transcript (`GradeReport.java:69-70`) computes `13.8` [Verified: code trace; `27.5 * 20 / 40 = 13.75` → HALF_UP to 1 decimal → `13.8`].
* **Why it is a problem:** the client explicitly required *"the penalized grade is the same in grading, grade report and CSV export"*. Three rounding conventions satisfy the letter of the request only for values that are exact in decimal. The export is the official document of the registrar's office; a grade that differs from the transcript is a factual error, not a formatting preference.
* **Concrete consequence:** one point of 0.1 on a scale of 20 (0,5 % of the grade) is enough to make the three channels disagree. With a late Emma (one started day) the three values become 12.4 (grading), 12.4 (report), 12.3 (export) [Verified: code trace].
* **Recommended fix:** one `BigDecimal`-based (or integer-scaled) calculation with a single `RoundingMode`, named as a constant; never round an intermediate value twice (the report rounds the raw conversion to 1 decimal *before* applying the penalty, then rounds again — a second, invisible rounding).

#### C1-F03 — `grade()` has five reasons to change (High)

* **Location:** `SubmissionController.java:111-172` (62 lines).
* **Course principle:** Chapter 1, principle 2 — focused functions (`fonctions ciblées`); Chapter 2, 2.2 — single responsibility (`responsabilité unique`), reasoned by actors (`acteurs`).
* **Evidence:** the method validates the payload (`:113-117`, `:129-131`), queries (`:119-123`) and updates the database (`:133-134`), computes the penalty and the grade (`:141-144`), builds and sends an email with its wording (`:146-162`), and shapes the JSON response (`:164-171`).
* **Why it is a problem:** five different actors can ask for a change here (teacher API consumer, teacher/registrar rule owner, communication team, DBA, student reading the response), and each actor forces an edit in the same method. The method mixes three levels of abstraction: transport (HTTP), persistence (SQL), and business rule (penalty).
* **Concrete consequence:** a communication change ("use the student's full name") and a penalty change ("15 % instead of 10 %") are edited in the same 62-line block, in the same commit, by the same person — which is exactly how the C1 rule was copied instead of extracted.
* **Recommended fix:** split into `GradingService` (business), `SubmissionRepository` (persistence), `GradeNotifier` implementations (communication) and a thin controller that validates and maps (transport) — see section 7 (design change D1, D2).

#### C1-F04 — The grade is committed before the email is sent, with no protection (High)

* **Location:** `SubmissionController.java:133-134` (UPDATE) then `:161` (`mailSender.send(message)`).
* **Course principle:** Chapter 1, principle 3 — explicit side effects (`effet de bord`) and deliberate partial-failure handling; Chapter 2, 2.3 — the business must not depend directly on a technical detail (`JavaMailSender`).
* **Evidence (code):** the UPDATE is executed and committed by the auto-commit connection before the SMTP call; there is no `try/catch`, no `@Transactional`, no retry and no compensation around `:161`.
* **Evidence (runtime, sibling commit C2 with identical lines):** with Mailpit stopped, `PUT /submissions/1/grade` answered `HTTP/1.1 500` and the error body `{"status":500,"error":"Internal Server Error"}` while the grade had been written to the database [Verified at C2; C1 lines `:133-134`/`:161` are byte-identical by code trace [Verified]].
* **Why it is a problem:** the method's name (`grade`) announces a state change, but the response also depends on an external mail server. The failure of a technical detail is reported as the failure of a business operation, so the caller cannot know whether the grade was published — the opposite of a truthful error message.
* **Concrete consequence:** the teacher retries after the 500; the grade is saved twice (a second UPDATE, a second email attempt when the server is back) and the transcript shows no sign that the first call already succeeded. From the teacher's point of view the system "lost" a grade that it actually stored.
* **Recommended fix:** publish the grade in its own transaction, then notify through a `GradeNotifier` port; decide explicitly what happens when a notification fails (log + return 200 with a `notification: "failed"` flag, or queue it), instead of letting a mail exception abort the whole request.

#### C1-F05 — The rule is not named, and it is recomputed on every read (Medium)

* **Location:** `SubmissionController.java:102-105` (GET), `GradeReport.java:66-70`, `CsvExport.java:39-42`.
* **Course principle:** Chapter 1, principle 3 — separate what computes from what acts, and name what a value means; principle 1 — naming (`nommage`).
* **Evidence:** the computation is inlined into a query-and-format method and produces a bare `double` (`result.put("grade", …)`) or a `BigDecimal`; nothing in the code says "this is the final grade of this submission" or "this is the penalty".
* **Why it is a problem:** a reader of `GET /submissions/{id}` cannot tell whether the returned value is the teacher's raw mark, the converted mark, or the penalised mark, because the meaning is carried only by the key name in a `Map`. Recomputing on read also means the displayed grade of an old submission changes when the rule changes — history is not stable.
* **Concrete consequence:** a future change of the penalty silently rewrites the grades displayed for submissions graded last year, and no migration or audit trail is needed (or possible).
* **Recommended fix:** introduce a `Grade` value (record) with `rawPoints`, `maxPoints`, `penalty`, `finalValue`; compute it once at grading time and persist it, or make the computation a single named pure function used everywhere.

#### C1-F06 — `Map<String, Object>` rows and unchecked casts (Medium)

* **Location:** `SubmissionController.java:37-39` (`((Number) body.get("studentId")).longValue()`, `(String) body.get("content")`), `:99-100` (`((BigDecimal) row.get("raw_points")).doubleValue()`), `:116-117`, `:128`, `:147`, `:152`; `GradeReport.java:28-38`, `:45`, `:64-65`, `:72-73`; `CsvExport.java:35-39`, `:47-52`.
* **Course principle:** Chapter 1, principle 4 — immutability and explicit data structures (`structures de données explicites`): prefer records over `Map<String, Object>`.
* **Evidence:** every query result is a `List<Map<String, Object>>`; the column type is re-asserted by a cast at each use; the JSON response is a `HashMap<String, Object>` whose keys are strings.
* **Why it is a problem:** the shape of the data is a **hidden dependency** the compiler cannot check. A column renamed in PostgreSQL, or a JDBC driver returning `Double` instead of `BigDecimal`, produces a `ClassCastException` at runtime in one specific line rather than a compile error. `Map<String, Object>` also allows impossible states (a "grade" key holding a `String`).
* **Concrete consequence:** `SELECT *` plus a cast means the code depends on the *order and type* of the columns as well as their names; the first person to add a column to `submission` can break the export.
* **Recommended fix:** map rows to records (`Submission`, `Exercise`, `Student`, `Grade`) in a repository layer; return those records to the business code and map them to DTOs at the HTTP boundary.

#### C1-F07 — `return null` to signal "student not found" (Medium)

* **Location:** `GradeReport.java:29-31` (`if (students.isEmpty()) { return null; }`), `StudentController.java:29-32` (`if (report == null) { return 404 … }`).
* **Course principle:** Chapter 1, principle 5 — errors: do not use `null` to signal absence; distinguish an expected business error (entity not found) from a technical failure.
* **Evidence:** the absence of a student is propagated as `null` and must be re-interpreted by the caller; the method's signature (`Map<String, Object>`) does not say that `null` is a possible, meaningful result.
* **Why it is a problem:** every new caller of `GradeReport.build` must remember the null convention, or it will throw a `NullPointerException` at a random later line. The failure is detected far from its cause.
* **Concrete consequence:** a second consumer of the report (for example a PDF export planned for the registrar) would have to duplicate the `null` check, or crash with a 500 for an unknown student.
* **Recommended fix:** return `Optional<Transcript>` (or throw a typed `StudentNotFoundException` handled by an `@ExceptionHandler`), so the absence is part of the contract.

#### C1-F08 — Raw column names and "first row" assumptions (hidden dependency) (Medium)

* **Location:** `SubmissionController.java:80-82` (`SELECT s.*, e.title, e.deadline, e.max_points`), `:119-123` (`st.full_name, st.email, st.phone`), `:133-134` (`UPDATE submission SET raw_points = ?, feedback = ?, graded_at = now()`), `GradeReport.java:34-38`, `CsvExport.java:24-28`; schema at `src/main/resources/schema.sql:19-42`.
* **Course principle:** Chapter 2, 2.1 — hidden dependencies are the most dangerous because the compiler cannot check them; coupling by internal knowledge (`connaissance interne`).
* **Evidence:** the string `raw_points` appears in `SubmissionController.java:81` (via `s.*` plus the update at `:133`), `GradeReport.java:35`, `CsvExport.java:25`; `max_points` appears in the same three files; `deadline`/`submitted_at` in all three. The schema is a separate artefact that no code validates against.
* **Why it is a problem:** `CsvExport` and `GradeReport` depend on the *schema of another part of the system* — they know that `submission` has `raw_points`, that `exercise` has `max_points`, and that a `LEFT JOIN` produces one row per exercise. That is internal-knowledge coupling, the strongest kind after control coupling, and it is invisible to the compiler.
* **Concrete consequence:** renaming `raw_points` to `points` (a plausible request from the DBA) requires editing three classes; forgetting one produces a runtime `SQLException` or a `NullPointerException` in the export, and the CSV silently exports empty grades if the value is simply absent.
* **Recommended fix:** one `SubmissionRepository` that owns the SQL and the column names; the rest of the code asks for domain objects.

#### C1-F09 — `catch (Exception)` with a misleading message (Medium, inherited)

* **Location:** `src/main/java/hei/school/ExerciseController.java:64-69` (unchanged by C1, but part of the audited code base at C1).
* **Course principle:** Chapter 1, principle 5 — error handling: catch only specific errors, and make messages describe the real cause.
* **Evidence:**

```java
try {
    deadline = LocalDate.parse((String) body.get("deadline"));
} catch (Exception ex) {
    return ResponseEntity.badRequest().body(Map.of("error", "L'échéance est obligatoire (format AAAA-MM-JJ)"));
}
```

* **Why it is a problem:** the catch covers every possible exception (including the `ClassCastException` of a numeric `deadline`, `DateTimeParseException`, and `NullPointerException`), and the message says the deadline is *mandatory* when the real problem is a *format*. The user is told to supply a deadline when they did supply one.
* **Concrete consequence:** a teacher who types `10/11/2026` is told the deadline is missing; the same message is returned for `deadline: 123`. The real cause is never logged (no logging at all).
* **Recommended fix:** catch `DateTimeParseException` (and validate the type before casting) and answer "the deadline must use the format YYYY-MM-JJ"; log the technical detail.

#### C1-F10 — Two time zones in one decision (Medium)

* **Location:** `SubmissionController.java:62` (`LocalDateTime.now()`), `:67` (`Timestamp.valueOf(now)`), `CsvExport.java:26` (`(s.submitted_at::date > e.deadline) AS late`), `schema.sql:37` (`submitted_at TIMESTAMP`).
* **Course principle:** Chapter 2, 2.1 — hidden dependency; Chapter 1, principle 5 — truthful behaviour.
* **Evidence:** the application writes local server time into a column **without** time zone and computes "late" in Java with the server's local zone; the export computes the same flag in SQL, where `::date` uses the **database session** time zone.
* **Why it is a problem:** the same business question ("is this submission late?") is answered by two different clocks, and the compiler cannot see it. The rule is only correct while the application server, the database server and the JVM all share one zone.
* **Concrete consequence:** on a server deployed in a different zone from the database (a common production setup), the CSV can mark a submission "non" late while the transcript marks it "late" — the same disagreement family as C1-F02, but caused by infrastructure rather than by rounding [Inferred; not reproduced with mismatched zones].
* **Recommended fix:** store timestamps with time zone (`TIMESTAMPTZ`) or fix one explicit `ZoneId` in one place, and compute "late" in Java only.

#### C1-F11 — Magic numbers (Medium)

* **Location:** `SubmissionController.java:103-105`, `:141-144`; `GradeReport.java:66-68`; `CsvExport.java:40-42`.
* **Course principle:** Chapter 1, principle 1 — naming: replace magic numbers with named constants when they carry domain meaning.
* **Evidence:** the literals `20` (grade scale), `0.10` (penalty per day), `0.50` (cap), `1439` and `1440` (minutes in a day minus one), `10` (one decimal place) and `5` (maximum penalised days, in `GradeReport.java:68`) appear inline, with no name and no explanation.
* **Why it is a problem:** `1439` is the most opaque of them: it encodes "round the remaining minutes up to a started day". A reader (or an AI) cannot tell whether it is a typo for `1440`. The penalty parameters (`0.10`, `0.50`) are *business* constants that a teacher or programme owner will change; hiding them in an expression is what makes them get copied.
* **Concrete consequence:** "change the cap to 60 %" becomes a search for `0.50` across four files, two of which express it as `Math.min(daysLate, 5)` instead.
* **Recommended fix:** `PENALTY_PER_STARTED_DAY`, `MAX_PENALTY`, `GRADE_SCALE`, `MINUTES_PER_DAY` as named constants in one place.

#### C1-F12 — Vague names (Low)

* **Location:** `SubmissionController.java:79` (`public ResponseEntity<?> get(@PathVariable long id)`), `GradeReport.java:27` (`public Map<String, Object> build(long studentId)`), `CsvExport.java:35` (`double n`), `CsvExport.java:17` (class named `CsvExport` but annotated `@RestController`), `SubmissionController.java:97`/`:138` (`late` flag).
* **Course principle:** Chapter 1, principle 1 — naming: names reveal intent.
* **Evidence:** `get` returns a graded submission (it is not a getter of a field); `build` builds a transcript; `n` is an intermediate grade; `CsvExport` is an HTTP controller; `late` means "submitted after the deadline day" but the name does not say that.
* **Why it is a problem:** names are the cheapest documentation; a vague name forces the reader to keep the whole method in their head, which is exactly what the 62-line `grade()` asks for.
* **Concrete consequence:** a developer searching for "where is the penalty computed?" finds nothing named `penalty` or `grade`; they have to read four methods.
* **Recommended fix:** `getSubmission`, `buildTranscript`, `normalizedGrade`, `GradesCsvController` (or `GradeCsvExport` as a service), `isLate` / `LateStatus`.

#### C1-F13 — Nothing is testable in isolation (Medium)

* **Location:** `pom.xml:25-43` (no `spring-boot-starter-test`), repository root (no `src/test` directory at C1) [Verified: `git ls-tree -r 0d10872` and `98f4f92` list 14 files, none under `src/test`].
* **Course principle:** Chapter 1, criterion 0 — testability (`testabilité`): important behaviour must be verifiable in isolation, without a database, mail server or full application startup.
* **Evidence:** `mvn -B clean package` at C1 ends with `BUILD SUCCESS` and the Surefire line `No tests to run` [Verified: run in the C1 worktree].
* **Why it is a problem:** a unit test of the penalty rule at C1 would have to start Spring, connect to PostgreSQL, and send a real email, because the rule lives inside methods that query the database and call SMTP. The C1 change therefore shipped four copies of a rule with **zero** automated check that they agree — which is precisely how the 13.8/13.7 divergence survived.
* **Concrete consequence:** every future change of the rule is a manual, error-prone ritual (start the stack, call three endpoints, compare by eye). C2 and C3 add more behaviour with the same blind spot.
* **Recommended fix:** make the rule a pure function (`Grade finalGrade(RawPoints raw, Deadline deadline, Instant submittedAt)`), then test it with plain JUnit — no Spring, no DB, no mail.

#### C1-F14 — New id read with `SELECT max(id)` (Low)

* **Location:** `SubmissionController.java:68`, `ExerciseController.java:89`.
* **Course principle:** Chapter 2, 2.1 — internal-knowledge coupling (the code assumes it is the only writer and that ids are monotonic).
* **Evidence:** `Long submissionId = jdbcTemplate.queryForObject("SELECT max(id) FROM submission", Long.class);` executed after the INSERT.
* **Why it is a problem:** the identifier of the row just written is not returned by the write; the code guesses it from the table's current maximum. Two concurrent submissions can produce the same reported id.
* **Concrete consequence:** the student receives an id that may belong to another submission, and `GET /submissions/{id}` then shows the wrong submission [Inferred; not reproduced with concurrent requests].
* **Recommended fix:** use `INSERT … RETURNING id` (PostgreSQL) or `KeyHolder` with `JdbcTemplate.update(PreparedStatementCreator, …)`.

#### C1-F15 — Unused personal-data column in the grading query (Low)

* **Location:** `SubmissionController.java:119-121` — the grading query selects `st.full_name, st.email, st.phone`.
* **Course principle:** Chapter 1, principle 1 — naming/minimal dependencies; principle 3 — side effects should be explicit.
* **Evidence:** at C1 `st.phone` is never read (grep of the file shows no other use); C2 is the commit that starts using it. `st.email` is used at `:169`, `st.full_name` at `:147`.
* **Why it is a problem:** the query already collects the phone number of a student in a grading request although no notification channel needs it yet — a small, but real, widening of the data each code path touches (see 4.4 on personal data).
* **Concrete consequence:** minor today; it shows that the query was prepared for a future feature, which is how a "temporary" coupling survives.
* **Recommended fix:** select only what the operation uses; add `phone` in the commit that needs it, in a notification-specific query.

#### C1-F16 — Unchecked casts turn bad input into HTTP 500 (Medium)

* **Location:** `SubmissionController.java:37` (`((Number) body.get("studentId")).longValue()`), `:116` (`((Number) body.get("points")).doubleValue()`).
* **Course principle:** Chapter 1, principle 5 — errors: expected business errors must be distinguished from technical failures, with truthful messages; principle 4 — explicit types.
* **Evidence:** `points` is only checked for presence (`:113-115`); if the client sends `{"points":"12"}` or `{"points":"abc"}`, the cast throws `ClassCastException`, which Spring turns into an HTTP 500 [Inferred from the lines; the exception type follows directly from the cast].
* **Why it is a problem:** a malformed request is a **client** error and should be answered with 400 and a precise message; a 500 says "the server is broken" and hides the real cause.
* **Concrete consequence:** an integration script that sends points as a string gets an opaque 500 and the teacher believes grading is unavailable.
* **Recommended fix:** bind the payload to a typed request record (`record GradeRequest(Double points, String feedback)`) so Spring answers 400 on a type mismatch, and validate the range explicitly.

### 4.3 Coverage checklist

| Required category | Where it is covered at C1 |
| --- | --- |
| Duplicated rules | C1-F01 (table below); the raw column names repeated in three classes are covered by C1-F08 |
| Hidden side effects | C1-F04 (DB write then e-mail, unguarded); the `System.out.println` used as a logging side effect in a "grade" call is covered by C1-F05 and 4.4; the read paths that recompute a rule are covered by C1-F05 |
| Every `Map` / cast | C1-F06 (with the exhaustive list of lines), C1-F16 (casts on request payloads) |
| Every `try/catch` | C1-F09 — the **only** `try/catch` in the code base at C1 is `ExerciseController.java:64-69` [Verified: grep of the 7 Java files at C1] |
| Every `null` return | C1-F07 — the only `null` return of a domain method is `GradeReport.java:30` [Verified]; `null` is also used as a *value* (`GradeReport.java:55, 62, 70`) and an empty string as a sentinel (`CsvExport.java:33`) |
| Magic numbers | C1-F11 |
| Hidden dependencies | C1-F08 (columns/tables/order/types), C1-F10 (time zone), C1-F02 (rounding convention as an unwritten convention) |
| Law of Demeter (`loi de Déméter`) chains | **None found.** There is no business-object chain such as `exercise.getTeacher().getDepartment().getName()`; the data is flat `Map`s, so the code does not traverse other objects' internals [Verified: all 7 Java files read]. The related smell is the opposite one — reaching into string-keyed maps instead of asking an object (`row.get("raw_points")` at `SubmissionController.java:99`) |
| Inheritance | **None.** `Exercise` is a plain mutable bean (`Exercise.java:5-61`); there is no `extends` in the code base at C1 [Verified]. Consequently there is no Liskov violation and no composition opportunity at C1 |

**Duplicated rules table (as required):**

| Rule | Locations | Differences between the copies |
| --- | --- | --- |
| Late penalty (10 % per started day, cap 50 %) | `SubmissionController.java:102-105`; `SubmissionController.java:141-144`; `GradeReport.java:66-70`; `CsvExport.java:39-42` | `GradeReport` expresses the cap as `Math.min(daysLate, 5) * 0.1`; the three others use `Math.min(daysLate * 0.10, 0.50)`. `CsvExport` multiplies a `double` that was already converted from `BigDecimal`; `GradeReport` works on `BigDecimal`; the two controller copies work on `double` |
| Conversion of raw points to a grade out of 20 | `SubmissionController.java:105`; `SubmissionController.java:144`; `GradeReport.java:69`; `CsvExport.java:35-36` | `Math.round(x*10)/10.0` (twice), `BigDecimal` HALF_UP at scale 1, `double` division followed by `Math.floor` truncation |
| "Is this submission late?" | `SubmissionController.java:63`; `SubmissionController.java:97`; `SubmissionController.java:138`; `GradeReport.java:59`; `CsvExport.java:26` (SQL) | Java: `submittedAt.toLocalDate().isAfter(deadline)`; SQL: `s.submitted_at::date > e.deadline` (different clock, see C1-F10) |
| Grade email wording | `SubmissionController.java:146-160` | Single copy (sound), but it lives inside the controller together with the SQL and the rule (C1-F03) |
| Deadline → end-of-day | `deadline.plusDays(1).atStartOfDay()` in four places | Same expression, four copies — a rule ("the deadline is valid until the end of that day") expressed as a literal expression rather than as a named concept |

### 4.4 Beyond the course

These points are security and robustness issues, not course-conformity issues. They are listed separately so they do not blur the Chapter 1/2 analysis.

* **No authentication and no authorisation** (`README.md:45`: *"There is no authentication yet: the student or teacher identifier is passed in the request body"*). `POST /exercises` silently uses teacher 1 when no teacher is given (`ExerciseController.java:80-84`), and `POST /exercises/{id}/submissions` accepts any `studentId` (`SubmissionController.java:34-37`). Consequence: anyone who can reach the port can grade any submission or read any transcript. Severity: **High** in production.
* **CSV injection**: the export concatenates database values into a semicolon-separated file without escaping or quoting (`CsvExport.java:45-53`); a student name of `=cmd|calc;A1` is written verbatim [Verified at C3 with the same code path; the C1 code is identical]. Opening the file in Excel can execute the formula. Fix: prefix cells starting with `= + - @` or quote/escape the field.
* **Personal data in logs**: `System.out.println("Email de note envoyé à " + row.get("email"))` (`SubmissionController.java:162`) writes a student's email address to stdout, and from the C2 commit on the phone number is printed as well (the SMS log line added in C2). Logs are usually kept longer and shared more widely than the database. Fix: use a logger with a pseudonymised identifier, or log only the submission id.
* **No input limits**: `content` and `feedback` are unbounded `TEXT` columns (`schema.sql:35, 39`); a client can post megabytes.
* **Double-submission race** and **`SELECT max(id)` race** (see C1-F14 and section 2.2): the uniqueness constraint is the only real guard, and the resulting error is a 500 instead of a 409.
* **Credentials in the repository**: `application.properties:5-6` contains the database user and password (`kilasy/kilasy`). Acceptable for a local dev stack, but it must not be the production configuration; use environment variables or a secret store.
* **SQL injection**: not found. Every value is bound with a placeholder (`SubmissionController.java:66-67`, `:133-134`, `GradeReport.java:28`, `CsvExport.java:24`) [Verified: all SQL strings read at C1]. The only string concatenation is in the SQL text itself, not in user input.

---

## 5. Course conformity matrix

Rubric: **0** = the opposite of the principle is present and causes problems; **1** = strongly violated; **2** = mostly violated with a few good points; **3** = mixed; **4** = mostly conforming with gaps; **5** = fully conforming. Status words: *Conforms*, *Partly*, *Does not conform*, *Not applicable*.

### 5.1 Chapter 1 — Clean code

#### 1.0 The three criteria, judged separately

| Criterion | Status | Score | What the course asks | What this commit does | Why | Impact | How to improve | Exam angle |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Readable (lisible)** | Partly | **2** (initial 3) | Another developer must understand the code without running it or using a debugger. | The three files are short and the SQL is visible, but the penalty is now written four times with unnamed literals `0.10`, `0.50`, `1439`, `1440` and three different roundings (`SubmissionController.java:103-105`, `GradeReport.java:66-70`, `CsvExport.java:40-42`). | The reader must re-derive, for each copy, what "started day" means and which rounding is intended; nothing names the rule. | A reviewer cannot check the four copies against each other in one reading; a reader who fixes one copy believes the rule is fixed. | Name the rule and its parameters, and compute it in one place. | "Why is C1 less readable than the initial commit even though it added only 20 lines?" |
| **Maintainable / modifiable (maintenable)** | Does not conform | **1** (initial 2) | One change touches one place; one source of truth per rule. | One client request (penalty) required edits in `SubmissionController` (twice), `GradeReport` and `CsvExport`; the request explicitly asked for one behaviour across three channels and the code now encodes it three times. | The commit answered "make the three outputs agree" by making three outputs compute their own answer. | Changing the penalty percentage or cap later touches 4 sites and 3 classes; missing one silently desynchronises the registrar's export from the transcript. | Extract one pure function and call it from the three readers. | "Which business rule is implemented more than once at C1, and where exactly?" |
| **Testable (testable)** | Does not conform | **1** (initial 1) | Important behaviour must be verifiable in isolation, without a DB, a mail server or a full startup. | The penalty lives inside three methods that query PostgreSQL and send an email; `pom.xml:25-43` has no test dependency and the repository has no `src/test` at all. `mvn -B clean package` prints `No tests to run` [Verified]. | There is no seam: a unit test of "16/20 late 3 days = 11.2" would have to boot Spring, create a PostgreSQL container and a mail server. | The 13.8 vs 13.7 divergence was invisible to any automated check; only a human comparing three endpoints can catch it. | Make the rule a pure function and test it with plain JUnit. | "What would a unit test of the C1 penalty need in order to run without a database?" |

#### 1.1 Naming (nommage)

* **Status:** Partly — **Score 2** (initial 3).
* **What the course asks:** names reveal intent; no cryptic abbreviations; domain constants get names.
* **What this commit does:** the new locals are `minutesLate`, `daysLate`, `penalty`, `grade` (`SubmissionController.java:102-105`) — the *shape* of the computation is readable — but the numbers `0.10`, `0.50`, `1439`, `1440` are unnamed, `daysLate` does not say "started days", and the method that applies the rule is called `get` (`SubmissionController.java:79`) or `build` (`GradeReport.java:27`).
* **Why:** the request introduced two *domain* concepts (the penalty rate, the cap) and one *technical* trick (ceiling division on minutes). Only the technical variables were named; the domain parameters stayed literal, which is exactly why they had to be copied.
* **Impact:** "change the cap to 60 %" becomes a hunt for `0.50` and for `Math.min(daysLate, 5)` (the `GradeReport` spelling of the same cap).
* **How to improve:**

```java
// Before — C1, SubmissionController.java:103-105 (unnamed domain constants)
long daysLate = minutesLate <= 0 ? 0 : (minutesLate + 1439) / 1440;
double penalty = Math.min(daysLate * 0.10, 0.50);

// After — named rule, one place
public final class PenaltyPolicy {
    static final double RATE_PER_STARTED_DAY = 0.10;
    static final double MAX_PENALTY = 0.50;
    static final long MINUTES_PER_DAY = 1440;

    public static double penaltyFor(long startedDaysLate) {
        return Math.min(startedDaysLate * RATE_PER_STARTED_DAY, MAX_PENALTY);
    }
}
```

* **Exam angle:** "Name two domain constants introduced by C1 that are not named in the code, and say where they should live."

#### 1.2 Focused functions (fonctions ciblées)

* **Status:** Does not conform — **Score 2** (initial 2).
* **What the course asks:** one responsibility per function, at one level of abstraction; name the long or mixed functions.
* **What this commit does:** `grade()` (62 lines, `SubmissionController.java:111-172`) performs validation, SQL, penalty rule, email and response. `get()` (`:78-109`) performs read, lateness, penalty and response. `GradeReport.build()` (59 lines, `GradeReport.java:27-89`) performs read, status, penalty, average and map building. `CsvExport.export()` (`:22-60`) performs query, conversion, penalty and CSV formatting. C1 lengthened all three of the mixed functions rather than shortening them.
* **Why:** the rule needs data (raw points, max points, deadline, timestamp) that today only exists as a database row; because there is no domain object, the rule cannot be separated from the query.
* **Impact:** the pure part of the method (penalty and conversion) cannot be exercised alone, which is the direct cause of the testability score of 1.
* **How to improve:** extract `Grade gradeSubmission(RawPoints raw, Deadline deadline, Instant submittedAt)` (pure) and let `grade()` orchestrate: validate → load → compute → save → notify → respond.

```java
// Before — mixed levels in SubmissionController.grade
double grade = Math.round(points / max * 20 * (1 - penalty) * 10) / 10.0;
message.setText(text);
mailSender.send(message);

// After — one level per piece
Grade grade = gradingService.grade(new RawPoints(points, max), deadline, submittedAt);
notifier.notifyGrade(grade, feedback);      // side effect isolated
return ResponseEntity.ok(GradeResponse.of(grade));  // transport only
```

* **Exam angle:** "List the responsibilities of `SubmissionController.grade` at C1 and say which one is the reason it is hard to test."

#### 1.3 Explicit side effects (effets de bord explicites)

* **Status:** Partly — **Score 2** (initial 2).
* **What the course asks:** separate what computes from what acts; pure functions; handle partial failure deliberately.
* **What this commit does:** C1 adds no new side effect — it adds *pure* arithmetic, but inside acting methods. The existing side effects remain hidden: `jdbcTemplate.update` (`SubmissionController.java:133-134`), `mailSender.send` (`:161`), `System.out.println` (`:162`), all inside a method named `grade`; and the read method `get` also computes the rule.
* **Why:** a method that reads, computes, writes and notifies announces only one of its effects. When the mail call fails, the failure is reported as a failure of "grading" although the grade was stored — a partial failure (échec partiel) handled by accident.
* **Impact:** the client cannot distinguish "not graded" from "graded but not notified"; the teacher retries and double-grades.
* **How to improve:** name the effects (`publishGrade`, `notifyGrade`), and decide explicitly what a notification failure means.

```java
// Before — one method, three effects, no partial-failure policy
jdbcTemplate.update("UPDATE submission SET raw_points = ? …", points, feedback, id);
mailSender.send(message);

// After — effects named, failure policy explicit
submissionRepository.publishGrade(id, rawPoints, feedback);   // committed here
notificationResult = notifier.notifyGrade(grade, feedback);  // failure is contained
```

* **Exam angle:** "In C1, which effect happens before the one that can fail, and what does the client see when the second one fails?"

#### 1.4 Immutability and explicit types (immutabilité et types explicites)

* **Status:** Does not conform — **Score 1** (initial 1).
* **What the course asks:** prefer immutable values and known shapes over `Map<String, Object>`; make optional values explicit.
* **What this commit does:** the penalty result is a bare `double`/`BigDecimal` stored under the key `"grade"` in a `HashMap` (`SubmissionController.java:105`, `:164-171`); query rows are `Map<String, Object>` with casts (`:99-100`); `Exercise` is a mutable bean with setters (`Exercise.java:5-61`).
* **Why:** the penalty introduces a new *value* (a final grade) whose meaning depends on where it is read; without a type, the compiler cannot tell a penalised grade from a raw mark.
* **Impact:** the 13.8/13.7 divergence is possible precisely because nothing declares "the final grade is one number with one rounding".
* **How to improve:**

```java
// Before — untyped result
result.put("grade", Math.round(raw / max * 20 * (1 - penalty) * 10) / 10.0);

// After — explicit immutable value
public record Grade(BigDecimal rawPoints, BigDecimal maxPoints,
                     BigDecimal penalty, BigDecimal finalValue) { }
```

* **Exam angle:** "Which type would make the 13.8/13.7 divergence impossible, and why?"

#### 1.5 Error handling (gestion des erreurs)

* **Status:** Partly — **Score 2** (initial 2).
* **What the course asks:** catch specific errors; no `null` for absence; expected business errors vs technical failures; truthful messages.
* **What this commit does:** C1 adds no new catch and no new `null`; the existing problems remain: `catch (Exception)` with a misleading message (`ExerciseController.java:64-69`), `return null` for an unknown student (`GradeReport.java:29-31`), unchecked casts that can throw (`SubmissionController.java:116`), and an unguarded SMTP failure (`:161`).
* **Why:** C1 touched the "happy path" only. The rule's own edge cases (no deadline, a submission before the deadline, a negative delay) are handled by `minutesLate <= 0 ? 0 : …` inline in four copies rather than by one named, tested decision.
* **Impact:** a negative or absent delay is handled differently in each copy if one of them is edited; the user-visible messages do not describe the real cause.
* **How to improve:** use `Optional`/typed exceptions for absence, catch `DateTimeParseException` only, and give the penalty function a total contract (`penaltyFor(Duration delay)` never throws, never returns negative).

* **Exam angle:** "Give one expected business error and one technical failure in C1, and say how each should be answered."

#### 1.6 Duplication (duplication)

* **Status:** Does not conform — **Score 0** (initial 1).
* **What the course asks:** one authoritative implementation per business rule; a *confirmed* business rule must not be copied, even once; the rule of three applies to look-alike code.
* **What this commit does:** the confirmed late-penalty rule is implemented four times (see the table in 4.3), plus the "grade out of 20" conversion four times, plus the "is late" test five times, plus "the deadline is valid until the end of the day" four times.
* **Why:** this is the exact situation the course describes: a rule that has been confirmed by the client (10 %, 50 %, started day) and is now copied. The rule of three is irrelevant here — the rule is *confirmed*, so it must not be copied at all.
* **Impact:** four copies with three roundings (C1-F02) already disagree on real data; the cost of the next change to the rule is four edits.
* **How to improve:** one `GradingService`/`Grades` calculation used by the controller, the report and the export.

```java
// Before — three different answers to "what is the grade?"
// SubmissionController.java:105   Math.round(raw / max * 20 * (1 - penalty) * 10) / 10.0
// GradeReport.java:69-70          BigDecimal … divide(max,1,HALF_UP) … setScale(1,HALF_UP)
// CsvExport.java:42-43             Math.floor(n * 10) / 10

// After — one answer
public record Grades(BigDecimal rawPoints, BigDecimal maxPoints) {
    public BigDecimal outOfTwenty() {                 // one rounding convention
        return rawPoints.multiply(BigDecimal.valueOf(20))
                          .divide(maxPoints, 1, RoundingMode.HALF_UP);
    }
}
```

* **Exam angle:** "The rule of three is sometimes quoted to justify duplication. Why does it not apply to the C1 penalty, and what does it apply to instead?"

#### 1.7 The AI / patch-in-place effect (`effet rustine locale`)

* **Status:** Does not conform — **Score 1** (initial 3, baseline).
* **What the course asks:** judge whether the change looks like a local patch inserted next to existing code — one of several copies modified, a new channel bolted into an existing method — rather than a change that respects one source of truth.
* **What this commit does:** C1 is a textbook patch-in-place. The diff touches exactly the three existing conversion sites (`SubmissionController.java:102-105` and `:141-144`, `GradeReport.java:66-70`, `CsvExport.java:39-42`) and nothing else; no new type, no new method, no test. The `GradeReport` copy even re-spells the cap (`Math.min(daysLate, 5)`) because it was written by a different hand at a different time.
* **Why:** the shortest diff that satisfies "the penalty appears in the three outputs" is to insert the same five lines three times. That is exactly the effect the course warns about: an assistant (human or AI) asked for a small change will satisfy the observable symptom instead of the underlying rule.
* **Impact:** the divergence between the copies is now invisible (they look identical at a glance) and the cost of the next change is multiplied.
* **How to improve:** introduce the calculation first and then make the three call sites use it — the diff would be slightly larger but the next change would touch one file.

* **Exam angle:** "C1 adds 20 lines and no abstraction. Is that necessarily bad? What would have made it better without making it longer?"

### 5.2 Chapter 2 — Design

#### 2.1 Dependencies, cohesion, coupling, Law of Demeter

| Item | Status | Score | What the course asks | What this commit does | Why | Impact | How to improve | Exam angle |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Dependencies (dépendances), visible and hidden** | Does not conform | **2** (initial 2) | A depends on B when a change in B can force a change in A; hidden dependencies are the most dangerous. | Visible: `SubmissionController → JdbcTemplate`, `→ JavaMailSender`; `GradeReport → JdbcTemplate`; `CsvExport → JdbcTemplate`; `StudentController → GradeReport`. Hidden: the raw column names `raw_points`, `max_points`, `deadline`, `submitted_at`, `full_name`, `email`, `phone`, the table names, the "first row" ordering assumption, and the JDBC types (all in `SubmissionController.java:80-82, 119-123`, `GradeReport.java:34-38`, `CsvExport.java:24-28`). C1 adds no new *class* dependency but adds four new hidden dependencies on the **meaning of the rule**. | The business rule (penalty) now depends on the schema, because the schema is where the deadline lives and no domain object carries it. | Renaming `raw_points` breaks three classes; changing the penalty policy breaks three classes *plus* the schema-reading code. | Introduce `SubmissionRepository` and domain records so the business code depends on domain vocabulary. | "Name one dependency the compiler cannot detect at C1 and say what happens if it is broken." |
| **Cohesion (cohésion)** | Does not conform | **2** (initial 2) | One class = one reason to change; signs of low cohesion: vague names, methods using disjoint fields, unrelated reasons. | `SubmissionController` serves students (submit), teachers (grade) and communication (email) in one class of 173 lines with two injected fields; `GradeReport` and `CsvExport` each contain a copy of a *teacher* rule although their actors are the registrar/student. | The penalty copy adds a teacher-owned reason to change to two registrar-oriented classes. | A teacher rule change edits the registrar's export class — the class no longer has a single owner. | Move the rule to a `GradingService` owned by the teacher actor. | "Which actor should own the penalty rule, and in which class does it live at C1?" |
| **Coupling (couplage)** | Does not conform | **2** (initial 2) | Classify each pair on the scale simple data → structure → control → internal knowledge. | No pair is coupled by *control* (no boolean flags) and none by inheritance. But `CsvExport ↔ schema` and `GradeReport ↔ schema` are **internal knowledge** coupling (they know the column names and the join shape), and `SubmissionController ↔ GradeReport` does not exist at all — the three "grade producers" are coupled only through the database. | Internal-knowledge coupling is the strongest kind: the compiler cannot check it, and a schema change silently breaks three classes. | The three outputs are coupled through data instead of through a shared, tested calculation — the reason they can disagree. | Couple them through a shared `Grades`/`GradingService` instead of through duplicated SQL. | "Classify the coupling between `CsvExport` and the `submission` table on the course scale." |
| **Law of Demeter (loi de Déméter)** | Conforms (by absence) | **4** (initial 4) | Do not traverse chains of business objects. | There is **no** business-object chain anywhere in C1: the code has no domain objects, only flat maps and a mutable `Exercise` bean. The closest thing to a traversal is `rows.get(0).get("deadline")` (`SubmissionController.java:87`), which is map access, not object navigation. | No chain means no chain violation — but it also means the principle cannot be demonstrated positively. | None directly; the risk appears when domain objects are introduced (a future `submission.getExercise().getTeacher()` would be a new violation). | Keep it that way when introducing records: ask the object for what you need instead of navigating. | "Does C1 contain a Demeter violation? Explain why the answer is 'no, but not by merit'." |

#### 2.2 SOLID — single responsibility, open/closed, Liskov

| Item | Status | Score | What the course asks | What this commit does | Why | Impact | How to improve | Exam angle |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Single responsibility (responsabilité unique)** | Does not conform | **1** (initial 2) | A module answers to one actor; who can ask for a change? | `grade()` answers to five actors (see section 3). C1 adds a sixth kind of change request — "the penalty policy" — to a method that already mixed transport, persistence, rule and notification. | The request did not create the mixing, but it added a new *business* responsibility inside an already mixed method instead of giving that responsibility its own home. | The method is now the place where every unrelated change lands; it is 62 lines and the riskiest file in the repository. | `GradingService` (business), `SubmissionRepository` (data), `GradeNotifier` (communication), controller (transport). | "How many reasons to change does `grade()` have at C1? Name them and their actors." |
| **Open/closed (ouvert/fermé)** | Does not conform | **2** (initial 3) | Be open along the axes of change that have actually been observed. | The observed axis at C1 is *the penalty policy*. The code is closed to modification on that axis in the sense that the policy is hard-coded inline in four places: adding "20 % instead of 10 %" or "no cap" means editing four files. | The axis was observed by the client and the implementation did not create a seam for it. | The second variation of the penalty will cost as much as the first (four edits), and it will be applied inconsistently. | Put the parameters behind a `PenaltyPolicy` value that the business code receives. | "Which axis of change had already been observed when C1 was written, and was the code open along it?" |
| **Liskov (substitution de Liskov)** | Not applicable | **4** (initial 4) | Subtypes must honour the parent's promises; watch for overrides that throw, stricter preconditions, `instanceof`. | There is **no inheritance** at C1: `Exercise` is a standalone bean (`Exercise.java:5-61`), no class extends another [Verified]. | Nothing can violate the contract because there is no subtype. | None now; the risk appears with C3, where a `TimedExercise extends Exercise` design would have to throw from `getDeadline()` — a Liskov violation. | Keep composition: an exercise *has* a submission window (`FixedDeadline`, `TimeLimit`). | "Is inheritance present at C1? Would `TimedExercise extends Exercise` violate Liskov, and why?" |

#### 2.3 Interface segregation, dependency inversion, critical view of SOLID

| Item | Status | Score | What the course asks | What this commit does | Why | Impact | How to improve | Exam angle |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Interface segregation (ségrégation des interfaces)** | Does not conform | **2** (initial 2) | A client must not depend on methods it does not use; split an interface when clients use different parts. | There are **no interfaces at all**. Clients depend on the whole `JdbcTemplate` API (`queryForList`, `query`, `queryForObject`, `update`) although each class uses only one or two of them, and on the whole `JavaMailSender` API although only `send(SimpleMailMessage)` is used. `CsvExport` selects nine columns, of which it uses eight. | Without interfaces, "interface segregation" cannot be violated *technically*, but the same cost appears: every client depends on a broad, technical surface. | Adding a method to `JdbcTemplate`-based code is easy; adding a *second* way to read rows is impossible without touching the same class. | Introduce narrow ports (`SubmissionRepository`, `GradeNotifier`) with only the methods each client uses. | "Does the CSV export depend on methods it does not use? Which ones?" |
| **Dependency inversion (inversion des dépendances)** | Does not conform | **1** (initial 1) | The business defines the abstraction; the technical detail implements it; the arrow across the boundary points to the business. Injection is a technique, inversion is a decision. | `SubmissionController` imports and injects the concrete `org.springframework.mail.JavaMailSender` (`SubmissionController.java:15`, `:30`) and the concrete `JdbcTemplate` (`:13`, `:27`); the business rule (penalty) therefore depends on Spring Mail and Spring JDBC. | Injection only decides *who creates* the object; the **direction of the dependency** is still controller → technical class, so a change in the mail library can force a change in the grading code. | Replacing the mail library, or sending an SMS, touches the business method — the criterion "changing the SMS provider must not require changing the grading code" (C2) is structurally impossible to satisfy. | The business owns `GradeNotifier`; `EmailGradeNotifier` and `SmsGradeNotifier` implement it. | "Kilasy receives `JavaMailSender` by Spring injection: why is this not dependency inversion?" |
| **Critical view of SOLID** | Partly | **3** (initial 3) | SOLID can produce excess abstraction; the course warns against both extremes. | C1 has **no excess abstraction** (no `UserService`/`UserServiceImpl` pairs, no speculative interfaces) — this is genuinely good and must be said. But it is also missing the one abstraction that the observed axes demand (a grading calculation, a notification port). | The absence of abstraction is not automatically a virtue: at C1 two axes are already observed (the penalty policy, the notification content). | Balanced verdict: nothing to delete, two things to add. | Add `GradingService`/`Grades` (observed axis) and `GradeNotifier` (observed axis); do **not** add `ExerciseService`, `ExerciseRepository`, `ExerciseValidator` for their own sake. | "Give an example where creating an interface would be excessive in this code base." |

#### 2.4 Composition over inheritance, language transposition, design grid, proportion

| Item | Status | Score | What the course asks | What this commit does | Why | Impact | How to improve | Exam angle |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Composition over inheritance (composition plutôt qu'héritage)** | Conforms | **4** (initial 4) | Prefer composition; model variants as collaborating objects. | No inheritance exists; `Exercise` is a data bag with a `deadline` field (`Exercise.java:55-60`). The exercise *has* a deadline rather than *is* a deadline. | The code never needed a hierarchy, so it did not create one. | None today; C3 adds a second kind of window (duration) and the composition route (`SubmissionWindow` with `FixedDeadline` / `TimeLimit`) is the one that keeps the design open. | Keep composition when C3 arrives. | "How would you represent an exercise that is both timed and subject to a deadline using composition?" |
| **Language transposition** | Not applicable | n/a | Apply the Java idioms of the course to this code base. | The code is Java 21 / Spring Boot and the course is taught in Java; the transposed concepts (records, `Optional`, sealed hierarchies for windows) are available. | — | — | — | "Which Java 16+ feature would you use to model the exercise window?" |
| **Eight-question design grid** | Partly | **2.6** (initial 2.8) | Answer the eight questions honestly: cohesion, coupling, Demeter, open/closed, substitution, interfaces, dependencies, proportion. | See the grid in 5.4. | — | The grid shows a design that is *small* and *honest* but *not open* to the variations it has already met. | — | — | "Using the eight-question grid, where does C1 stand?" |
| **Proportion (proportion)** | Partly | **3** (initial 3) | Every abstraction must answer a real need; avoid both extremes. | C1 adds no abstraction at all: no excess, but also none of the two that the observed axes require. | The course warns against both extremes; C1 is on the "too little" side for the penalty and notification axes, and on the right side everywhere else. | A student who "fixes" C1 by adding `ExerciseService`/`ExerciseRepository`/`ExerciseValidator` would be over-engineering (see section 7). | Add exactly two abstractions (`GradingService`+`Grades`, `GradeNotifier`) and nothing else. | "Which abstractions would be excessive in Kilasy at C1, and why?" |

### 5.3 CUPID per letter

Dan North's five attributes, rated separately (0–5), average = the CUPID score used in the dashboard.

| Letter | Initial | C1 | Justification at C1 |
| --- | --- | --- | --- |
| **C** — Composable (composable) | 1 | **1** | The C1 feature is not composable: the penalty is four separate blocks that must be edited together; a new output channel (PDF) would need a fifth copy of the rule. |
| **U** — Unix philosophy (philosophie Unix) | 2 | **1** | "Do one thing and do it well, then make it reusable" is broken: the rule is neither done in one place nor reusable — each consumer re-implements it. |
| **P** — Predictable (prévisible) | 2 | **1** | The same submission does not produce the same grade in the three outputs (13.8 vs 13.7): the system's behaviour is not predictable from the specification. |
| **I** — Idiomatic (idiomatique) | 3 | **3** | The code is ordinary, readable Java/Spring: `@RestController`, `JdbcTemplate`, `SimpleMailMessage`. It is idiomatic in style but not in data modelling (maps and casts). |
| **D** — Domain-based (orienté domaine) | 1 | **1** | There is no domain vocabulary: no `Grade`, no `Penalty`, no `Deadline`; the domain exists only as column names and as arithmetic inside transport code. |
| **Average | **1.8** | **1.4** | |

### 5.4 Eight-question design grid, proportion, and what is sound

**Eight-question grid at C1** (0–5 each; average = **2.6**, the dashboard value):

| Question | Score | Answer at C1 |
| --- | --- | --- |
| Cohesion | 2 | `SubmissionController` serves three actors; `GradeReport`/`CsvExport` each hold a teacher-owned rule. |
| Coupling | 2 | No control or inheritance coupling, but internal-knowledge coupling to the schema in three classes. |
| Law of Demeter | 4 | No object chains at all — conform by absence. |
| Open/closed | 2 | The penalty-policy axis is observed and the code is closed to modification on it. |
| Substitution (Liskov) | 4 | No inheritance; nothing to substitute. |
| Interfaces | 2 | No interfaces; clients depend on broad technical APIs (`JdbcTemplate`, `JavaMailSender`). |
| Dependencies | 2 | Visible dependencies are explicit; the important ones (schema, rule semantics) are hidden. |
| Proportion | 3 | No excess abstraction; two missing ones. |
| **Average** | **2.6** | |

**Proportion:** C1 stays at **3/5**. The course warns against both extremes and Kilasy at C1 is not on the excess side at all; the risk is the opposite (missing abstractions on the two observed axes). Adding `ExerciseService`, `ExerciseValidator` or `StudentService` would be *excessive* here.

**What is sound at C1** (the course warns against both extremes, so say it):

* The **SQL is parameterised everywhere** (`SubmissionController.java:66-67`, `:133-134`; `GradeReport.java:28`; `CsvExport.java:24`): no SQL injection.
* The **database schema is idempotent and the demo data is stable** (`schema.sql:1`, `data.sql:2-42` with `ON CONFLICT DO NOTHING`), and `application.properties:9` (`spring.sql.init.mode=always`) makes the application self-starting — good for teaching and for the auditor's runtime checks.
* The **penalty cannot produce a negative grade** by construction (cap 0.5 + validated points): the "never negative" criterion is met for a structural reason, not by luck.
* The **conversion of raw points to a grade out of 20 respects the exercise's own scale** (`raw / max * 20`, `SubmissionController.java:105`), which is correct for the 10-, 20- and 40-point exercises of the demo data.
* **No over-engineering**: no speculative interfaces, no `Interface`/`Impl` pairs, no configuration framework. A student reading C1 can understand the whole application in ten minutes.
* The **error messages that exist are user-facing and in French** with correct HTTP statuses (400 for invalid input, 404 for unknown entities, 409 for a duplicate submission) — a good base, even if the wording of one message is wrong (C1-F09).

---

## 6. Progress dashboard

### 6.1 Section by section (previous commit = initial release `0d10872`, detailed in the Appendix)

| Course section | Initial | C1 | Δ | Reason |
| --- | --- | --- | --- | --- |
| 1.0 Readable (lisible) | 3 | **2** | **−1** | Regression: the penalty adds four unnamed-literal copies of a non-trivial formula. |
| 1.0 Maintainable (maintenable) | 2 | **1** | **−1** | Regression: one rule now lives in four places; the "one change, one place" criterion is broken. |
| 1.0 Testable (testable) | 1 | **1** | 0 | Unchanged: no test tooling, no seam; the rule is still only reachable through the whole application. |
| 1.1 Naming (nommage) | 3 | **2** | **−1** | Regression: domain constants (`0.10`, `0.50`) and the "started day" concept stay unnamed. |
| 1.2 Focused functions (fonctions ciblées) | 2 | **2** | 0 | Unchanged in score, worse in fact: `grade()` grows to 62 lines and the pure part stays trapped inside it. |
| 1.3 Explicit side effects (effets de bord) | 2 | **2** | 0 | Unchanged: C1 adds pure arithmetic, but the existing write→mail sequence is still unguarded. |
| 1.4 Immutability & explicit types | 1 | **1** | 0 | Unchanged: still `Map<String, Object>`, casts and mutable beans; the new value has no type. |
| 1.5 Error handling (gestion des erreurs) | 2 | **2** | 0 | Unchanged: no new catch, no new `null`; the misleading `catch (Exception)` and `return null` remain. |
| 1.6 Duplication (duplication) | 1 | **0** | **−1** | Regression: a *confirmed* business rule was copied four times with three roundings. |
| 1.7 AI / patch-in-place effect | 3 | **1** | **−2** | Regression: the commit is a pure local patch — the three existing conversion sites were edited, nothing else. |
| 2.1 Dependencies (dépendances) | 2 | **2** | 0 | Unchanged in class count; the hidden dependency on the *meaning* of the rule grew. |
| 2.1 Cohesion (cohésion) | 2 | **2** | 0 | Unchanged in score: a teacher rule now sits in two registrar-oriented classes. |
| 2.1 Coupling (couplage) | 2 | **2** | 0 | Unchanged: internal-knowledge coupling to the schema, no control coupling, no inheritance. |
| 2.1 Law of Demeter | 4 | **4** | 0 | Unchanged: no object chain exists. |
| 2.2 Single responsibility | 2 | **1** | **−1** | Regression: `grade()` gains a sixth kind of change (penalty policy) without gaining a home for it. |
| 2.2 Open/closed | 3 | **2** | **−1** | Regression: the first observed axis of variation (the penalty policy) is not open for extension. |
| 2.2 Liskov | 4 | **4** | 0 | Unchanged: no inheritance. |
| 2.3 Interface segregation | 2 | **2** | 0 | Unchanged: no interfaces; broad technical APIs are still the only dependencies. |
| 2.3 Dependency inversion | 1 | **1** | 0 | Unchanged: `JavaMailSender` and `JdbcTemplate` are still injected concrete classes. |
| 2.3 Critical view of SOLID | 3 | **3** | 0 | Unchanged: no excess abstraction, and still the two missing ones. |
| 2.3 CUPID (average of 5 letters) | 1.8 | **1.4** | **−0.4** | Regression: predictable and Unix-philosophy letters drop (same input, different outputs). |
| 2.4 Composition over inheritance | 4 | **4** | 0 | Unchanged: still no hierarchy; composition remains the right route for C3. |
| 2.4 Eight-question design grid | 2.8 | **2.6** | **−0.2** | Regression on open/closed and cohesion, mirrored from the matrix. |
| 2.4 Proportion (proportion) | 3 | **3** | 0 | Unchanged: still no over-engineering. |

### 6.2 Totals

| Scope | Initial | C1 | Δ |
| --- | --- | --- | --- |
| Chapter 1 average (10 rows) | 2.00 | **1.40** | **−0.60** |
| Chapter 2 average (14 rows) | 2.61 | **2.43** | **−0.18** |
| **Overall (24 rows)** | **2.36** | **2.00** | **−0.36** |

("Language transposition" is not applicable at any commit and is excluded from the averages.)

### 6.3 Narrative: what got better, what got worse, and why

**Better.** The *business outcome* is better: the platform now applies a coherent penalty, the requested examples are exactly right (16 → 14.4 → 11.2 → 8), the grade can never be negative, and the behaviour is visible end to end (grading, transcript, export). The commit is also **small**: 20 inserted lines, no new dependency, no configuration, no risk of breaking the build (`BUILD SUCCESS`, no test to break).

**Worse.** The *design* is worse. Nine of the ten Chapter 1 rows are unchanged or down, and four of them are down because of the same decision: **the rule was copied instead of extracted**. In concrete terms: the cost of the next change to the penalty went from "edit three conversion expressions" (initial) to "edit four conversion expressions, three of which round differently" (C1). The change request *asked* for one behaviour in three places; the implementation produced three behaviours in three places, which is why the client criterion "the same value in grading, report and export" is **not met** even though the four sample values agree.

**Why the evolution looks like this.** This is the normal shape of an urgent change request handled as a *symptom* rather than as a *rule*: the developer (or the assistant) is asked to "apply the penalty everywhere it matters", finds three places where a grade is computed, and inserts the same five lines in each. Nothing in the code says "a grade is computed in exactly one place", so nothing guided the choice; the diff that satisfies the observable request is the diff that was written. The result is a commit that **looks** clean (small, no new files) and **is** expensive: the four copies are now the most likely place for the next divergence, and each of them is invisible to the compiler and to the (absent) tests.

### 6.4 Change-impact simulation (hypothetical changes at C1)

| Hypothetical change | Exact files and methods that must change | Cost | Why |
| --- | --- | --- | --- |
| Rename the `raw_points` column | `schema.sql:38`; `SubmissionController.grade` (`:119-123` query, `:133-134` update), `SubmissionController.get` (`:80-82` query, `:99-100` cast); `GradeReport.build` (`:34-38` query, `:64-65` cast); `CsvExport.export` (`:24-28` query, `:35-36` cast); plus `data.sql:21-36` (the demo inserts) | **High** | The column name is a hidden dependency in three classes (5 sites) plus the schema and the demo data; nothing checks it. |
| Change the text of the grade email | `SubmissionController.grade` (`:146-160` wording, `:162` log) | **Medium** | One copy of the text, but it sits inside the 62-line method together with SQL and the rule; the change is easy but drags the method with it, and the same text is partially duplicated in the SMS/other channels that C2 will add. |
| Add a WhatsApp channel | `SubmissionController.grade` (`:146-183` — a third notification block), `schema.sql` if a provider/table is needed, `application.properties` for credentials | **High** | There is no `GradeNotifier` port: a third channel means a third inline block in the business method, plus a third copy of the "notify" responsibility. |
| Change the SMS provider | Not applicable at C1 (no SMS yet). After C2: `SubmissionController.grade` (`:182-183`), and whatever provider class the team adds | **High** | C1's structure makes the C2 criterion "changing the provider must not require changing the grading code" impossible to satisfy without a refactor. |
| Change the penalty rule (percentage or cap) | `SubmissionController.grade` (`:141-144`), `SubmissionController.get` (`:102-105`), `GradeReport.build` (`:66-70`), `CsvExport.export` (`:39-42`) | **High** | Four copies, two spellings of the cap (`0.50` and `Math.min(daysLate, 5)`), three roundings. This is the change C1 itself should have made easy. |
| Add a PDF export for the registrar | New controller/service **plus** a fifth copy of the conversion and penalty (unless it is extracted first), plus a PDF library in `pom.xml:25-43` | **High** | The registrar's output format is a *new* actor's requirement; with the rule duplicated, the new exporter will either duplicate it again or produce a third rounding. |
| Add another kind of exercise window (e.g. "duration in hours" or "open-ended") | `ExerciseController.create` (`:55-98`), `ExerciseController.list`/`.get` (`:23-53`), `schema.sql:19-28`, `SubmissionController.submit` (`:32-76`) and `.get`/`.grade`, `GradeReport.build`, `CsvExport.export` | **High** | The window is a property of the row (`deadline`), not an object; a new kind of window means a new column, new parsing, new lateness logic in four places. (This is exactly what C3 does, and it costs 132 inserted lines.) |
| Test the grading rule without a database or mail server | Impossible without a refactor: the rule is inside `SubmissionController.grade`, `SubmissionController.get`, `GradeReport.build` and `CsvExport.export`; `pom.xml` has no test dependency, the repository has no `src/test` | **High** | The rule has no seam; a test must boot Spring, PostgreSQL and a mail server. |

---

## 7. Improvement plan

The order below is driven by **cost of change** (what makes the next change cheaper), not by effort. Each item names the principle it serves, the expected benefit, the risk, and where it sits in the order.

### 7.1 Quick wins (low cost, immediate benefit)

| # | Change | Principle served | Benefit | Risk | Order |
| --- | --- | --- | --- | --- | --- |
| Q1 | Name the constants in one place: `GRADE_SCALE = 20`, `PENALTY_PER_STARTED_DAY = 0.10`, `MAX_PENALTY = 0.50`, `MINUTES_PER_DAY = 1440` | 1.1 naming, 1.6 duplication | The parameters become greppable and cannot drift silently between copies | Very low | 1 |
| Q2 | Replace the `catch (Exception)` at `ExerciseController.java:64-69` by `catch (DateTimeParseException)` and fix the message | 1.5 errors | Truthful message; no hidden failures | Very low | 2 |
| Q3 | Replace `return null` (`GradeReport.java:30`) by `Optional<Map<String, Object>>` + `orElseThrow`/404 mapping in `StudentController` | 1.5 errors | Absence becomes part of the contract | Low (one caller) | 3 |
| Q4 | Bind the request bodies to records (`record GradeRequest(Double points, String feedback)`, `record SubmissionRequest(Long studentId, String content, String repoUrl)`) | 1.4 types, 1.5 errors | 400 instead of 500 on bad payloads; no casts | Low | 4 |
| Q5 | Use `INSERT … RETURNING id` (or `KeyHolder`) instead of `SELECT max(id)` (`SubmissionController.java:68`, `ExerciseController.java:89`) | 2.1 coupling, robustness | Correct ids under concurrency | Low | 5 |
| Q6 | Use a logger (`org.slf4j.Logger`) instead of `System.out.println`, and log the submission id instead of the email/phone | 1.3 side effects (and 4.4 personal data) | Logs become configurable and less leaky | Very low | 6 |

### 7.2 Structural changes (medium cost, remove the duplication)

| # | Change | Principle served | Benefit | Risk | Order |
| --- | --- | --- | --- | --- | --- |
| S1 | Extract the grade calculation into a **pure** `GradingService` + `Grades`/`Grade` value object, and call it from `SubmissionController.grade`, `SubmissionController.get`, `GradeReport.build` and `CsvExport.export` | 1.2 focused functions, 1.3 pure vs acting, 1.6 duplication, 2.2 SRP | **One** place defines the penalty, the conversion and the rounding: the 13.8/13.7 divergence disappears by construction and the rule becomes unit-testable | Medium: touches 3 files; must be done carefully to keep the JSON contracts identical | 7 |
| S2 | Introduce `SubmissionRepository` and `ExerciseRepository` owning the SQL and the column names; replace `SELECT *` + casts by records (`Submission`, `Exercise`, `Student`) | 2.1 dependencies, 1.4 types | The hidden dependency on the schema is concentrated in one class per table; a column rename becomes a one-file change | Medium | 8 (right after S1, because S1 needs the domain values) |
| S3 | Move the row-to-domain mapping into the repository and give `GradeReport` and `CsvExport` domain inputs instead of `Map<String,Object>` | 1.4 types, 2.1 coupling | The registrar's classes stop knowing the schema | Medium | 9 |

Target sketch for S1 (the heart of the plan):

```java
// Pure: no DB, no mail, no HTTP — unit-testable in milliseconds.
public record RawPoints(BigDecimal points, BigDecimal maxPoints) { }

public record Grade(RawPoints raw, BigDecimal penalty, BigDecimal finalValue) { }

public class GradingService {
    public static final BigDecimal GRADE_SCALE = BigDecimal.valueOf(20);
    public static final BigDecimal PENALTY_PER_STARTED_DAY = new BigDecimal("0.10");
    public static final BigDecimal MAX_PENALTY = new BigDecimal("0.50");

    public Grade grade(RawPoints raw, LocalDate deadline, LocalDateTime submittedAt) {
        BigDecimal penalty = penaltyFor(startedDaysLate(deadline, submittedAt));
        BigDecimal outOfTwenty = raw.points().multiply(GRADE_SCALE)
                .divide(raw.maxPoints(), 1, RoundingMode.HALF_UP);
        BigDecimal finalValue = outOfTwenty.multiply(BigDecimal.ONE.subtract(penalty))
                .setScale(1, RoundingMode.HALF_UP);
        return new Grade(raw, penalty, finalValue);
    }

    private BigDecimal penaltyFor(long startedDays) {
        return PENALTY_PER_STARTED_DAY.multiply(BigDecimal.valueOf(startedDays))
                .min(MAX_PENALTY);
    }
}
```

### 7.3 Design changes (higher cost, remove the coupling to technical details)

| # | Change | Principle served | Benefit | Risk | Order |
| --- | --- | --- | --- | --- | --- |
| D1 | Define `GradeNotifier` **in the business layer** (one method: `notify(Grade grade, Student student)`), implemented by `EmailGradeNotifier` and `SmsGradeNotifier`; inject the list of notifiers into `GradingService` | 2.3 dependency inversion, 2.2 open/closed, 1.3 side effects | Adding WhatsApp = one new class + one line of configuration; changing a provider no longer touches the grading code (this is the C2 criterion) | Medium-high: changes the notification flow and the failure semantics | 10 (after S1/S2: the notifier needs a domain `Grade`) |
| D2 | Move the orchestration out of the controller into an application service (`GradingService.gradeSubmission(...)`), keeping the controller for transport only | 2.2 SRP, 1.2 focused functions | `SubmissionController.grade` becomes ~15 lines; the five reasons to change are separated | Medium | 11 |
| D3 | Make the notification failure explicit and non-fatal: the grade is committed, then each notifier is called and its outcome collected (`NotificationResult`) | 1.3 partial failure | The teacher gets 200 with `notification: "email failed"` instead of an ambiguous 500 | Low-medium | 12 |
| D4 | (Only if C3 arrives) Model the exercise window by composition: `SubmissionWindow` with `FixedDeadline` and `TimeLimit` implementations | 2.4 composition, 2.2 open/closed | A third kind of window becomes a new class, not a new column + four edits | Medium-high | 13 |

Target sketch for D1:

```java
// The business owns the abstraction (the arrow points to the business).
public interface GradeNotifier {                      // in the business package
    void notifyGrade(Grade grade, Student student);
}

@Component
class EmailGradeNotifier implements GradeNotifier { /* uses JavaMailSender */ }

@Component
class SmsGradeNotifier implements GradeNotifier { /* simulated log today */ }
```

### 7.4 What the "clean" end state looks like, and how far C1 is from it

The clean end state is: **one** place where a grade is computed, **one** place where it is stored, **one** place where notifications are decided, and a controller that only translates HTTP to those calls. C1 is far from it: the rule is in four places, the SQL is in three places, the email is in the controller, and there is no test at all. But the distance is not uniform — C1 is only **one** conceptual step away on the penalty axis (extract `GradingService`), while the persistence and notification axes need S2 and D1. That is why the plan above starts with Q1-Q6 (cheap, safe) and only then touches the structure.

### 7.5 Warning: what would be over-engineering here

Do **not** introduce, at C1:

* `ExerciseService` + `ExerciseServiceImpl` (one implementation, no test need, no second actor asking for a change) — this is the textbook excess abstraction the course warns about.
* `ExerciseValidator`, `StudentValidator`, `EmailFactory`, `CsvWriterFactory`: each would be a one-method class with a single caller; the code would be longer and the flow harder to follow.
* A generic `Repository<T>`/`BaseRepository` abstraction: the project has three tables with three different shapes; generics would hide the SQL instead of clarifying it.
* A `RuleEngine` or a strategy pattern for the penalty: the penalty has **one** confirmed rule. One pure method is enough; a strategy becomes justified only when a *second* penalty policy actually exists.
* An event bus or "domain events" for the grade notification: the only observed axis is "one more channel", which a `GradeNotifier` list already covers.

---

## 8. Exam preparation

Answers are given **for C1** (code as of `a498f7f`). Each answer states the model answer, then the justification and the code references.

### 8.1 The thirteen course questions

**Q1. Name a Kilasy dependency the compiler cannot detect, and say what happens if it is broken.**
*Model answer:* the **hidden dependency** (`dépendance cachée`) on the database column names. `raw_points`, `max_points`, `deadline`, `submitted_at`, `full_name`, `email` and `phone` are written as raw strings in three different classes (`SubmissionController.java:81, 120, 133`, `GradeReport.java:35`, `CsvExport.java:25`), while the schema lives in `schema.sql:19-42`. *Justification:* a Java compiler cannot check a string inside a SQL query; the dependency is only broken at runtime. *What happens:* if the DBA renames `raw_points` to `points`, the application still compiles and starts; the first grading request fails with a `BadSqlGrammarException` (HTTP 500), the transcript fails the same way, and the CSV export either fails or silently writes empty grades. A second hidden dependency is the "first row of the result set" convention (`rows.get(0)`) and the JDBC column types (`BigDecimal`, `Timestamp`).

**Q2. How many reasons to change does the grading method have? Name them.**
*Model answer:* **five** at C1, in `SubmissionController.grade` (`:111-172`): (1) the grading input contract and validation (`:113-117`, `:129-131`) — the API consumer; (2) persistence and schema (`:119-123`, `:133-134`) — the DBA/platform; (3) the penalty and conversion policy (`:141-144`) — the teachers/programme; (4) the notification content and channel (`:146-162`) — communication; (5) the HTTP response contract (`:164-171`) — the API consumer. *Justification:* the method is 62 lines and mixes transport, persistence, business rule and communication. *Extra:* because the same rule is copied into `GET /submissions/{id}`, `GradeReport.build` and `CsvExport.export`, the *policy* reason actually has **four** code sites.

**Q3. A boolean `sendEmail`-style flag passed to a grading method: which kind of coupling, and why is it a problem? (If no such flag exists here, say so and give the closest example.)**
*Model answer:* no such flag exists in Kilasy at C1 — the closest example is the opposite: the notification is **always** performed, hard-coded inside `grade` (`:146-162`). *Justification:* a boolean flag switches between two substantially different behaviours and therefore creates **control coupling** (`couplage de contrôle`), the strongest kind after internal knowledge: the callee must know about a decision that belongs to the caller, and every new value of the flag multiplies the number of paths to test. *Why it is a problem here:* the "should we notify?" question is answered by the code structure, not by a parameter, so it cannot be changed without editing the method; the course's rule is to use two explicitly named methods (or, better, two `GradeNotifier` implementations) instead of a flag.

**Q4. Does a chain such as `exercise.getTeacher().getDepartment().getName()` respect the Law of Demeter? (Then say whether this commit has comparable chains.)**
*Model answer:* no — the Law of Demeter (`loi de Déméter`) forbids navigating through other objects' internals; you must ask the responsible object for what you need (e.g. `exercise.teacherDepartmentName()`). *At C1:* there is **no comparable chain**: the application has no domain objects and therefore no object navigation at all — the closest thing is `rows.get(0).get("deadline")` (`SubmissionController.java:87`), which is access to a string-keyed map, not navigation of another object's internals. *Conclusion:* C1 does not violate the Law of Demeter, but only because it has no domain model; the violation appears as soon as one is introduced carelessly.

**Q5. Name a fourth actor who could ask to change Kilasy and the class it would affect.**
*Model answer:* the **registrar** (`scolarité`) is the fourth actor: it owns the format of the CSV export (`CsvExport.java:31` header, `:45-53` columns, `:56-59` response headers) and of the transcript (`GradeReport.java:81-87`). A fifth is **communication** (the team that owns the wording of the grade email, `SubmissionController.java:146-160`), and a sixth is the **platform/DBA** (the schema, `schema.sql`). *Justification:* the actors already appear in the code — the registrar is served by `CsvExport` and `GradeReport`, communication by the `grade` method — which is exactly why the penalty rule, owned by the teachers, now appears inside the registrar's classes (a cohesion problem).

**Q6. Should the export be made open to extension now for a possible PDF export? Justify.**
*Model answer:* **no**, not yet, and not as an abstract "export framework". *Justification:* the course asks for openness along axes of change that have **already been observed**; a PDF export is only a hypothesis. The observed axis at C1 is the *grade calculation* (three consumers already need it), so the right extraction is a shared `GradingService`/`Grades` (section 7, S1), not an `Export` interface with `CsvExport` and `PdfExport` implementations. *However:* if the registrar really announces a PDF export, then the seam to open is the **presentation of one grade row** (a `GradeRow`/`GradeView` record shared by both exporters), because at that point the axis is observed — and the current duplication would otherwise be copied a fifth time.

**Q7. Does the CSV export depend on methods it does not use? Which ones?**
*Model answer:* yes. `CsvExport.export` (`:22-60`) depends on `JdbcTemplate.queryForList` (`:24`) — and on nothing else of `JdbcTemplate` — while the *class* also sits in a family of clients that depend on the whole `JdbcTemplate` API (`query`, `queryForObject`, `update` used by the other controllers): there is **no interface** to segregate. *Concrete unused dependencies at C1:* the export reads nine columns from the query (`reference`, `full_name`, `email`, `cohort`, `title`, `deadline`, `submitted_at`, `raw_points`, `max_points`, plus the computed `late`) and uses all of them, but it also depends on `s.submitted_at::date` (`:26`), i.e. on PostgreSQL's date cast and the database session time zone, which it does not need — it could compute "late" in Java like the other three places do. *Justification:* with no interface, "interface segregation" becomes "does the client depend on more than it uses?" — here on the SQL dialect and on the whole `JdbcTemplate` façade.

**Q8. Kilasy receives `JavaMailSender` by Spring injection: why is this not dependency inversion?**
*Model answer:* because **injection is a technique, inversion is a design decision**. `SubmissionController` imports the concrete class `org.springframework.mail.javamail.JavaMailSender` (`SubmissionController.java:15`) and injects it (`:30`), so the dependency arrow still goes from the business code to the technical detail. *Justification:* dependency inversion requires the **business** to define the abstraction it needs (here: "notify a student of a grade") and the technical detail to implement it; then the arrow across the boundary points **towards** the business. *Consequence at C1:* changing the mail library, or adding a second channel, forces a change in the grading method — exactly what the C2 criterion will forbid.

**Q9. In the inversion diagram, who owns `GradeNotifier`: the business or the technical detail? Why does it matter?**
*Model answer:* the **business** owns it. `GradeNotifier` describes what the domain needs ("tell the student their grade"), not how (SMTP, SMS provider, log). *Why it matters:* the owner decides the vocabulary, the contract and the failure semantics; if the technical detail owns it, the abstraction leaks implementation details (SMTP message types, provider payloads) into the business and every new channel forces a change in the grading code. *At C1:* no `GradeNotifier` exists — the notification is inline in `SubmissionController.grade` (`:146-162`), and the SQL and the mail call live in the same method as the rule.

**Q10. Give an example where creating an interface would be an excess.**
*Model answer:* `ExerciseService`/`ExerciseServiceImpl` at C1. *Justification:* there is a single implementation, no testing need (the class has no logic worth isolating — it is a thin SQL mapper), and no observed second variant of the "exercise service" axis; the interface would add a file and an indirection without reducing the cost of any future change. The same applies to `StudentValidator` or `CsvWriterFactory`. *Contrast:* `GradeNotifier` is **not** excessive, because a second channel is already observed in the requirements (email + SMS) and the channel must change independently.

**Q11. Why is inheritance the strongest coupling? Is it present here, and would `TimedExercise extends Exercise` violate Liskov?**
*Model answer:* inheritance couples the subclass to the **implementation** of the parent: the child inherits all the parent's state and behaviour, and the parent can change in ways that silently break the child. *At C1:* no inheritance exists (`Exercise.java:5-61` is a standalone bean) — nothing to fix. *`TimedExercise extends Exercise` (the C3 temptation):* yes, it would violate Liskov, because a timed exercise has **no deadline**; `getDeadline()` would have to return `null` or throw, and the parent's promise ("every exercise has a deadline") would be broken — an override that does nothing or throws is the red flag. The course's alternative is composition: an exercise **has** a submission window (`FixedDeadline`, `TimeLimit`).

**Q12. How would you represent an exercise that is both timed and subject to a deadline using composition?**
*Model answer:* the exercise **has** a `SubmissionWindow`; the window decides when the submission time ends.

```java
public sealed interface SubmissionWindow permits FixedDeadline, TimeLimit {
    Instant closesAt(Instant openedAt);          // when the window closes
    boolean isLate(Instant submittedAt);
}
public record FixedDeadline(LocalDate deadline) implements SubmissionWindow { … }
public record TimeLimit(Duration duration) implements SubmissionWindow { … }
```

*Justification:* an exercise can then have a deadline, a duration, or both, without any subclass and without any `null` deadline; adding a third kind of window is a new implementation of the sealed interface. At C1, the "window" is just the `deadline` column (`schema.sql:26`), which is why C3 had to add columns and copy the lateness logic instead of introducing a concept.

**Q13. Reformulate "add WhatsApp sending" so that an AI respects the open/closed principle.**
*Model answer:* "The business already notifies a student of a grade through notification channels. Introduce (or use) a `GradeNotifier` abstraction owned by the business layer, with one method `notifyGrade(Grade, Student)`. Implement it once per channel (`EmailGradeNotifier`, `SmsGradeNotifier`, `WhatsAppGradeNotifier`). The grading code must call the notifiers without knowing the channels; adding a channel means adding one implementation and registering it, and must not modify `GradingService`, `SubmissionController` or the existing notifiers." *Justification:* the reformulation states the axis of change (channels), the owner of the abstraction (the business) and the constraint (no modification of working code) — the three things the vague request "add WhatsApp sending" leaves out, and which is why C2 adds a third inline notification block instead of a port.

### 8.2 Further likely questions specific to C1

**Q14. Why does the same submission get 13.8 in the transcript and 13,7 in the CSV export?**
*Model answer:* because C1 copied the grade calculation with **two different rounding conventions**. `GradeReport.java:69-70` uses `BigDecimal` with `RoundingMode.HALF_UP` at scale 1; `CsvExport.java:42-43` uses `Math.floor(n * 10) / 10`, i.e. truncation. For Emma (27.5/40 → 13.75) the report rounds to 13.8 and the export truncates to 13.7 [Verified: run at C1]. *Fix:* one calculation, one rounding, shared by both.

**Q15. Does the penalty rule of C1 respect the client phrase "10 % per started day of delay"?**
*Model answer:* yes for the examples, and the implementation is explicit about its interpretation: the delay is counted from `deadline.plusDays(1).atStartOfDay()`, so the deadline is valid until the end of the deadline day, and any positive number of minutes after that starts a new "started day" (`(minutesLate + 1439) / 1440`, `SubmissionController.java:102-104`). A submission at 02:00 the next day is therefore 1 started day late → 16 × 0.9 = 14.4 [Verified: runtime at C1]. The weakness is not the interpretation but that it is written four times and that the phrase "started day" is not named.

**Q16. Why can the grade never be negative, and is that guaranteed by luck or by construction?**
*Model answer:* by construction, with two independent guards: the points are validated `0 <= points <= max` (`SubmissionController.java:129-131`) before being stored, and the penalty is capped at 0.50 (`:143`), so the multiplier `(1 - penalty)` stays in `[0.5, 1]`. The 8-days-late case returns 8.0 [Verified: runtime at C1]. *Caveat:* the guarantee depends on those two lines staying in place — a future "penalty of 120 %" would break it without any compiler warning, which is another argument for a named `MAX_PENALTY` constant and a unit test.

**Q17. What is the cost of the next change to the penalty rule at C1?**
*Model answer:* **high**: four code sites in three classes (`SubmissionController.java:102-105`, `:141-144`, `GradeReport.java:66-70`, `CsvExport.java:39-42`), two different spellings of the cap (`0.50` and `Math.min(daysLate, 5)`) and three roundings. Nothing checks that all four were changed; a forgotten site silently desynchronises the registrar's export from the transcript — the failure already visible as 13.8 vs 13.7.

**Q18. Which hidden side effects are performed by `GET /submissions/{id}`?**
*Model answer:* strictly speaking none — it only reads and computes. But it *re-derives* a business decision (the penalty) instead of exposing a stored value, so the grade displayed for a submission graded months ago changes when the rule changes (`:102-105`). The real hidden side effects live in `grade`: the UPDATE (`:133-134`), the SMTP send (`:161`) and the `System.out.println` (`:162`), all hidden inside a method named `grade` whose name announces only one state change.

**Q19. Why is `GradeReport.build` returning `null` a problem even though the caller checks it?**
*Model answer:* because `null` is not part of the method's contract (`public Map<String, Object> build(long studentId)` does not say it can return `null`, `GradeReport.java:27`), and every future caller must repeat the convention (`StudentController.java:29-32`). The course prefers `Optional<Transcript>` or a typed exception, so that "student not found" is an explicit, expected business outcome rather than a silent `null`.

**Q20. What would a unit test of the C1 penalty look like, and why can it not be written today?**
*Model answer:* it should be a plain JUnit test of a pure function: given `raw = 16/20`, a deadline of 2026-11-10 and a submission at 2026-11-13 10:00, assert `11.2`; given a submission at 2026-11-18 15:00, assert `8.0`; given an on-time submission, assert `16.0`. It cannot be written today because the rule lives inside methods that query PostgreSQL and send an email (`SubmissionController.java:141-144`), and `pom.xml:25-43` has no test dependency, so a test would need the full application (DB + mail) — exactly what the "testable in isolation" criterion forbids.

**Q21. Is the C1 commit a good "AI-generated patch"? What is the tell?**
*Model answer:* it is a competent local patch, and the tell is that the **diff is suspiciously symmetrical**: the same five lines inserted at three (four) places, with no extraction, no test and no name for the new domain constants (`SubmissionController.java:102-105`, `GradeReport.java:66-70`, `CsvExport.java:39-42`). A change that adds a rule should add a *concept*; here the concept exists only as arithmetic, duplicated.

**Q22. Does C1 improve or worsen the coupling between the three "grade producers"?**
*Model answer:* it worsens it in substance. Before C1 they were coupled through the schema only (each computed its own conversion); after C1 they are also coupled through an **unwritten convention** — "the penalty is computed like this, with this rounding" — which the compiler cannot check. The correct coupling would be a shared `GradingService` they all call.

**Q23. Why is `CsvExport` a bad place for a teacher's penalty rule?**
*Model answer:* because of the actors. `CsvExport` exists for the registrar (`:13-15` says so in its own Javadoc); the penalty belongs to the teachers/programme. Putting the rule in the export class means a teacher rule change edits the registrar's class, and the export's cohesion drops from one reason (the CSV format) to two (the CSV format and the grading policy). The same argument applies to `GradeReport`, which serves the student/registrar view.

**Q24. What is the "proportion" verdict on C1?**
*Model answer:* C1 is not over-engineered (score 3/5): there is no speculative abstraction. But it is *under*-structured on the two axes that have actually been observed (the penalty policy and the notification content). The right move is exactly **two** abstractions (`GradingService`+`Grades`, `GradeNotifier`), not a service/repository/validator trio for every entity.

**Q25. If you had to fix C1 in one commit, what would it contain?**
*Model answer:* one commit that (a) introduces a pure `GradingService` with named constants and a `Grade` record, (b) replaces the four copies with calls to it, (c) makes the rounding unique so that grading, transcript and export agree, and (d) adds a JUnit test covering 16 → 16.0 / 14.4 / 11.2 / 8.0 and the 27.5/40 case. Everything else (repositories, notifiers, DTOs) can wait — that is the proportionate answer, and it is exactly the answer the course expects when it warns against both extremes.

### 8.3 What to remember

* The C1 penalty rule is **copied four times** (`SubmissionController.java:102-105`, `:141-144`, `GradeReport.java:66-70`, `CsvExport.java:39-42`) — the confirmed-rule-must-not-be-copied rule, not the rule of three.
* The rule of three applies to *look-alike* code; a **confirmed** business rule must not be copied even once.
* The four requested examples work: 16 → 16.0 / 14.4 / 11.2 / 8.0 [Verified at runtime]; the grade can never be negative (cap 0.5 + validated points).
* The criterion "the same value in grading, report and export" is **not met**: 13.8 (grading, report) vs 13,7 (CSV) for 27.5/40, because of `Math.round` vs `BigDecimal HALF_UP` vs `Math.floor`.
* `grade()` has **five** reasons to change (validation, persistence, penalty policy, notification, response) in 62 lines.
* The grade is committed **before** the email is sent, unguarded → HTTP 500 although the grade is saved.
* Spring injection of `JavaMailSender` is **not** dependency inversion: the business defines the abstraction, the technical detail implements it, and the arrow points to the business.
* The CSV export depends on methods/dialect it does not need (`submitted_at::date`, and the whole `JdbcTemplate` façade because there is no interface to segregate).
* There is **no inheritance** at C1, so no Liskov violation — but `TimedExercise extends Exercise` would violate it; use composition (`SubmissionWindow`).
* Hidden dependencies (raw column names, "first row", JDBC types, DB time zone) are the most dangerous ones: the compiler cannot check them.
* C1 is a **patch-in-place**: small diff, no new concept, no test. Small diff ≠ clean code.
* Proportion: add exactly two abstractions (`GradingService`/`Grades`, `GradeNotifier`), not a `Service`/`Impl` pair for every entity.

---

## Appendix — Initial commit (`0d10872`)

This appendix is the **previous-commit column** of the dashboard, analysed more lightly but with the **same scoring** so the deltas in section 6.1 are meaningful.

**Commit:** `0d10872` — `feat: initial release of Kilasy 1.3.0`. **14 files** (the same file set as C1/C2/C3: 7 Java classes, `schema.sql`, `data.sql`, `application.properties`, `pom.xml`, `compose.yaml`, `README.md`, `.gitignore`). **No test file** [Verified: `git ls-tree -r 0d10872`]. **Build:** `mvn -B clean package` → `BUILD SUCCESS`, Surefire reports `No tests to run` [Verified: run in the worktree at `0d10872`].

### A.1 What the initial commit already does

* `SubmissionController` (167 lines): submit, read, grade — validation, SQL, conversion, email and response in one class; `grade()` is 59 lines (`:108-166`).
* `GradeReport` (86 lines): transcript with an average; `return null` for an unknown student (`:29-31`).
* `CsvExport` (56 lines): the registrar's CSV.
* `ExerciseController` (99 lines): list/get/create exercises; `catch (Exception)` at `:67-69`.
* `Exercise` (61 lines): mutable bean; `StudentController` (35 lines): list students + transcript.
* `schema.sql` (40 lines): `teacher`, `student`, `exercise` (`deadline DATE NOT NULL`), `submission` (`raw_points NUMERIC(5,2)`, `graded_at`, `UNIQUE (exercise_id, student_id)`); `data.sql`: the demo data used throughout this audit.

### A.2 The weakness that C1 inherited and amplified

The **"out of 20" conversion already existed three times with three roundings**, before any penalty existed:

| Location (initial) | Expression | Result for 27.5/40 |
| --- | --- | --- |
| `SubmissionController.java:102` (`GET`) | `Math.round(raw / max * 20 * 10) / 10.0` | 13.8 |
| `SubmissionController.java:134` (`grade`) | `Math.round(points / max * 20 * 10) / 10.0` | 13.8 |
| `GradeReport.java:66` | `BigDecimal … divide(max, 1, RoundingMode.HALF_UP)` | 13.8 |
| `CsvExport.java:35-37` | `double` division then `Math.floor(n * 10) / 10` | **13.7** |

So the defect that C1 makes visible (13.8 vs 13,7) is **inherited**: C1 did not create the divergence, it *multiplied* it by adding the penalty to the same four sites.

### A.3 Scored matrix of the initial commit

| Course section | Score | One-line justification |
| --- | --- | --- |
| 1.0 Readable (lisible) | **3** | Short files, visible SQL, plain Java; the reading cost is moderate (no penalty yet). |
| 1.0 Maintainable (maintenable) | **2** | The grade conversion is already triplicated with three roundings; one change touches three places. |
| 1.0 Testable (testable) | **1** | No test tooling, no seam: the rule lives inside SQL- and mail-driven methods. |
| 1.1 Naming (nommage) | **3** | Names are mostly meaningful (`SubmissionController`, `GradeReport`); `get`, `build`, `n` are weak but few. |
| 1.2 Focused functions (fonctions ciblées) | **2** | `grade()` (59 lines), `build()` (59 lines), `export()` (33 lines) each mix several responsibilities. |
| 1.3 Explicit side effects (effets de bord) | **2** | The UPDATE, the SMTP send and the `println` are hidden inside `grade`; no partial-failure policy. |
| 1.4 Immutability & explicit types | **1** | `Map<String, Object>` everywhere, unchecked casts, mutable `Exercise` bean. |
| 1.5 Error handling (gestion des erreurs) | **2** | Correct status codes for most cases, but `catch (Exception)` (`:67`), `return null` (`GradeReport.java:30`) and unchecked casts. |
| 1.6 Duplication (duplication) | **1** | The grade conversion is already triplicated; the lateness test is duplicated five times. |
| 1.7 AI / patch-in-place effect | **3** | Baseline: no change request yet; the copy-paste structure is there, but no patch has been applied. |
| 2.1 Dependencies (dépendances) | **2** | Visible: `JdbcTemplate`, `JavaMailSender`; hidden: column names, row order, JDBC types, DB-specific SQL. |
| 2.1 Cohesion (cohésion) | **2** | The controllers serve students, teachers and communication; `GradeReport`/`CsvExport` already contain a teacher-owned conversion. |
| 2.1 Coupling (couplage) | **2** | Internal-knowledge coupling to the schema; no control coupling; no inheritance. |
| 2.1 Law of Demeter | **4** | No object chains (no domain objects at all). |
| 2.2 Single responsibility | **2** | `grade()` already answers to five actors (validation, persistence, conversion rule, notification, response). |
| 2.2 Open/closed | **3** | Only one channel (email) and one window (deadline) exist: no observed axis of variation yet — but no seam either. |
| 2.2 Liskov | **4** | No inheritance. |
| 2.3 Interface segregation | **2** | No interfaces; clients depend on broad technical APIs. |
| 2.3 Dependency inversion | **1** | Business code depends directly on `JdbcTemplate` and `JavaMailSender`. |
| 2.3 Critical view of SOLID | **3** | No excess abstraction; the essential abstractions are missing. |
| 2.3 CUPID (average) | **1.8** | Composable 1, Unix 2, Predictable 2, Idiomatic 3, Domain-based 1. |
| 2.4 Composition over inheritance | **4** | No hierarchy; an exercise *has* a deadline. |
| 2.4 Eight-question design grid | **2.8** | Cohesion 2, Coupling 2, Demeter 4, O/C 3, Substitution 4, Interfaces 2, Dependencies 2, Proportion 3. |
| 2.4 Proportion (proportion) | **3** | Nothing excessive, nothing essential yet. |
| **Chapter 1 average** | **2.00** | |
| **Chapter 2 average** | **2.61** | |
| **Overall** | **2.36** | |

### A.4 Reading the delta

C1 changes **no** structural element: it adds the penalty in four places. The dashboard therefore shows regressions exactly where a rule was added without a concept (readability, maintainability, naming, duplication, SRP, open/closed, patch effect, CUPID) and no movement anywhere else. The only way to reverse this trend is not "more patches" but **one extraction** (`GradingService` + `Grades`), which would turn the four copies into one call and give C2 and C3 a place to put the next feature.

