# Audit of commit C3 — Timed exercises

> Scope: the repository **as it is at commit C3** (`98f4f92`, message `C3`).
> Method: read-only audit; every claim is labelled **[Verified]** (ran it, or traced it to a precise line) or **[Inferred]** (reasoned from reading). No file outside `docs/audit/english/` was modified. The previous commit is C2 (`567dc56`), audited in [`c2-audit.md`](c2-audit.md).
> Build check at C3: `mvn -B clean package` (run in a worktree at `98f4f92`) ended in `BUILD SUCCESS`; Surefire printed `No tests to run` **[Verified]**. Runtime scenarios were run against PostgreSQL 17 and Mailpit started from the project's own `compose.yaml`, plus one migration scenario (a database created with the C2 schema) **[Verified]**.

## Table of contents

- [0. TL;DR](#0-tldr)
- [1. Snapshot](#1-snapshot)
- [2. Acceptance criteria check](#2-acceptance-criteria-check)
- [3. Code inventory and responsibility map](#3-code-inventory-and-responsibility-map)
- [4. Findings register](#4-findings-register)
  - [4.1 Inherited findings (still present at C3)](#41-inherited-findings-still-present-at-c3)
  - [4.2 New findings introduced by C3](#42-new-findings-introduced-by-c3)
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

---

## 0. TL;DR

**Five most important weaknesses of C3**

1. **One concept — the "submission window" — is spread over five files and interpreted four times.** `duration_minutes` and `exercise_start.started_at` are known by `ExerciseController` (`src/main/java/hei/school/ExerciseController.java:33-34, 49-50, 65-85, 125-128`), `SubmissionController` (`SubmissionController.java:63-77`), `GradeReport` (`GradeReport.java:49-51, 64-67`), `Exercise` (`Exercise.java:13, 63-69`) and `schema.sql` (`src/main/resources/schema.sql:26-27, 31-37`). There is no `SubmissionWindow` object; the "timed" case is decided by `duration != null` in three separate places.
2. **The schema change is not a migration.** `CREATE TABLE IF NOT EXISTS` never alters an existing table, so a deployment that already runs C2 breaks: the application starts, then `GET /exercises`, `GET /exercises/{id}` and `GET /students/{id}/transcript` answer **HTTP 500** with the root cause `The column name duration_minutes was not found in this ResultSet` **[Verified: C3 started against a database created with the C2 schema]**. The README claims the scripts are idempotent and keep existing data (`README.md:29`) — true for creation, false for evolution.
3. **The window is encoded in two nullable columns**, so the three variants (deadline only, duration only, both) are distinguished by null combinations, and "absence" is expressed by `null` in `Exercise.durationMinutes` (`Exercise.java:13`) and in `schema.sql:26-27`.
4. **A timed exercise without a deadline is reported as "not late"** — the CSV export writes `non` in the `en_retard` column and the transcript writes `"late":false` for an exercise that has no deadline at all **[Verified at C3]**. The system states a verdict about a fact it does not have.
5. **Everything inherited is still there**: the penalty rule is copied four times with three roundings (grading 13.8 vs export 13,7 for 27.5/40 **[Verified]**), `grade()` is still a 65-line method with five reasons to change, rows are still `Map<String, Object>`, `GradeReport.build` still returns `null`, the e-mail failure still breaks the whole request, and there is still **no test and no test dependency** — the new countdown behaviour is verified by nobody.

**The one thing C3 does well**

The **new user-facing errors are the best of the three commits**: a submission without a started countdown is refused with HTTP 422 and a message that tells the student exactly what to do (*"Cet exercice est minuté : démarrez-le avec POST /exercises/6/start avant de soumettre"*), an expired countdown is refused with HTTP 422 and the start instant (*"Temps écoulé : l'exercice durait 1 minutes et a été démarré à …"*), and the countdown **cannot be restarted** (a second `POST /exercises/{id}/start` answers 200 with the original `startedAt`) **[Verified at C3]**. The implementation also keeps the C1 penalty working when an exercise has both a deadline and a duration (late submission → 14.4) **[Verified at C3]**.

**Overall verdict**

C3 is the **largest** of the three commits (132 inserted lines across 7 files) and the one that adds the most behaviour, yet it adds the most **new concepts without adding any new abstraction**: the countdown rules, the window validation and the time-used computation are written inline in three controllers. The one place where the course offers a ready-made answer — "an exercise that is both timed and subject to a deadline" — was answered with two nullable columns instead of a composed `SubmissionWindow`. Chapter 2 falls from 2.35 to **2.19**, Chapter 1 stays at **1.20**. **Overall score at C3: 1.78 / 5** (C2: 1.87 / 5; C1: 2.00 / 5; initial release: 2.36 / 5).

---

## 1. Snapshot

### 1.1 Commit and change set

| Item | Value |
| --- | --- |
| Commit | `98f4f92` — message `C3` **[Verified: `git log`]** |
| Previous commit | `567dc56` (`C2`) |
| Files changed | `README.md` (+1 / -0) — document the new endpoint **[Verified: `git diff --numstat`]** |
| | `src/main/java/hei/school/CsvExport.java` (+5 / -3) — null-safe deadline, penalty copy |
| | `src/main/java/hei/school/Exercise.java` (+9 / -0) — new nullable `durationMinutes` field |
| | `src/main/java/hei/school/ExerciseController.java` (+67 / -13) — window validation, `duration_minutes` mapping, new `POST /exercises/{id}/start` |
| | `src/main/java/hei/school/GradeReport.java` (+15 / -6) — join `exercise_start`, show the duration and the time used |
| | `src/main/java/hei/school/SubmissionController.java` (+25 / -8) — countdown enforcement (422), null-safe deadline |
| | `src/main/resources/schema.sql` (+10 / -1) — `deadline` becomes nullable, new `duration_minutes` column, new table `exercise_start` |
| Total | 7 files, 132 insertions, 31 deletions. No file added or removed (the new table lives in the existing `schema.sql`), **no test file**, `pom.xml` unchanged, `data.sql` unchanged |
| Not changed | `SubmissionController`'s grading path, `GradeReport`'s penalty copy, `CsvExport`'s penalty copy, `StudentController`, `KilasyApplication`, `compose.yaml`, `application.properties` |

The schema part of the diff [Verified: `git diff 567dc56 98f4f92 -- src/main/resources/schema.sql`]:

```sql
-    deadline    DATE         NOT NULL,
+    deadline    DATE,
+    duration_minutes INT,
     created_at  TIMESTAMP    NOT NULL DEFAULT now()
 );
 
+CREATE TABLE IF NOT EXISTS exercise_start
+(
+    exercise_id BIGINT    NOT NULL REFERENCES exercise (id),
+    student_id  BIGINT    NOT NULL REFERENCES student (id),
+    started_at  TIMESTAMP NOT NULL DEFAULT now(),
+    PRIMARY KEY (exercise_id, student_id)
+);
+
 CREATE TABLE IF NOT EXISTS submission
```

### 1.2 Mechanism of the change request

The client asked: *some exercises have a duration in minutes; the countdown starts when the student opens the exercise (`POST /exercises/{id}/start`); the student must submit before the duration ends; an exercise can have a duration in addition to or instead of a deadline; a submission after the duration ends is refused with a clear message (HTTP 422); exercises without a duration work exactly as before; for an exercise that also has a deadline, the C1 penalty still applies; the grade report shows, for each timed exercise, the time the student used.*

The implementation adds a **second window** next to the deadline, as two nullable columns plus one table:

1. `exercise.duration_minutes` (nullable `INT`) and `exercise.deadline` (now nullable) — `schema.sql:26-27`.
2. `exercise_start(exercise_id, student_id, started_at)` with a composite primary key — `schema.sql:31-37`: the instant at which a given student opened a given exercise.
3. `Exercise.durationMinutes` (nullable `Integer`) — `Exercise.java:13`, `63-69`; the row mapping reads it with `rs.getInt` + `rs.wasNull()` — `ExerciseController.java:33-34`, `49-50`.
4. `ExerciseController.create` (`:59-113`) now accepts `durationMinutes` and validates the pair of windows: at least one of `deadline` / `durationMinutes` must be present (`:65-67`), the deadline must parse and be in the future (`:68-78`), the duration must be positive (`:79-85`).
5. `ExerciseController.start` (`:115-152`) inserts the `exercise_start` row the first time and returns it unchanged afterwards (`:136-144`).
6. `SubmissionController.submit` (`:33-91`) refuses a submission on a timed exercise when there is no `exercise_start` row (`:65-71`, HTTP 422) and when the duration has elapsed (`:72-76`, HTTP 422); the `late` flag ignores the duration and only looks at the deadline (`:78`).
7. `GradeReport.build` joins `exercise_start` (`:34-39`), shows `durationMinutes` (`:49-51`) and computes `timeUsedMinutes = Duration.between(startedAt, submittedAt).toMinutes()` (`:64-67`).
8. `CsvExport.export` and the two grading methods only become **null-safe** on `deadline` (`CsvExport.java:37-38`, `SubmissionController.java:61-62`, `:102`, `:152`).

Call flow for a timed submission at C3:

```
HTTP POST /exercises/{id}/submissions {studentId, content}
  -> SubmissionController.submit(id, body)                  [lines 33-91]
     -> validate content / repoUrl                         [34-45]
     -> SELECT * FROM exercise WHERE id = ?                [47-50]
     -> SELECT * FROM student WHERE id = ?                 [51-54]
     -> SELECT count(*) FROM submission …                  [55-59]   (duplicate check)
     -> read deadline (nullable) and duration_minutes      [61-63]
     -> if duration != null:
          -> SELECT started_at FROM exercise_start …       [66-67]
          -> if no row      -> 422 "Cet exercice est minuté : démarrez-le…"   [68-71]
          -> if now > startedAt + duration -> 422 "Temps écoulé : …"          [72-76]
     -> late = deadline != null && today > deadline        [78]
     -> INSERT INTO submission …                           [80-82]
     -> SELECT max(id) FROM submission                     [83]      (fragile id)
     -> 201 {id, submittedAt, late, message}               [85-90]

HTTP POST /exercises/{id}/start {studentId}
  -> ExerciseController.start(id, body)                    [lines 115-152]
     -> validate studentId, exercise exists                [117-124]
     -> duration == null -> 400 "Cet exercice n'est pas minuté"             [125-128]
     -> student exists -> 404                              [129-131]
     -> SELECT started_at FROM exercise_start …            [132-133]
     -> if absent: INSERT … started_at = now(), status 201  [136-140]
     -> else:        reuse the row,           status 200    [141-144]
     -> 200/201 {exerciseId, studentId, startedAt, durationMinutes, endsAt}  [145-151]
```

### 1.3 Dependency diagram

Legend: `-->` solid = visible dependency; `-.->` dashed = hidden dependency (`dépendance cachée`: raw SQL column/table names, JDBC details such as `rs.wasNull()`, PostgreSQL's NULL ordering, nullable-column semantics). Arrows point from dependent to dependency. The **business / technical boundary** is drawn between the HTTP/business code and the technical details.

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
                              :  student, exercise, submission, exercise_start;
                              :  raw_points, max_points, deadline, submitted_at,
                              :  duration_minutes, started_at, full_name, email, phone;
                              :  SELECT *, "first row" ordering assumption;
                              :  JDBC column types (BigDecimal, Timestamp, java.sql.Date)
                              :  and rs.wasNull() for the nullable duration;
                              :  PostgreSQL semantics: NULLs sort last in ORDER BY deadline,
                              :  submitted_at::date > deadline yields NULL (not false),
                              :  CREATE TABLE IF NOT EXISTS never ALTERs an existing table.
                              :
                              :  NEW at C3 - hidden *semantics* of the window:
                              :  "duration != null means timed", "started_at is the opening
                              :  instant", "time used = submitted_at - started_at",
                              :  "a null deadline means 'no deadline', not 'not late'".

  ====================== business / technical boundary ======================
  ABOVE: the window rules (when a submission is accepted, when it is late, how long
  the student took) are written inline in three controllers, each with its own
  reading of the same two columns. There is no domain object between the HTTP layer
  and the database: the boundary is crossed in both directions.
  BELOW: JdbcTemplate, PostgreSQL, JavaMailSender, Mailpit, Spring MVC, Tomcat.
```

---

## 2. Acceptance criteria check

### 2.1 Criteria table

| # | Criterion from the client request | Verdict | Evidence |
| --- | --- | --- | --- |
| 1 | An exercise can have a **duration in addition to or instead of a deadline** | **Met** | `POST /exercises` with `{"title":"Quiz de controle","durationMinutes":30,"maxPoints":20,"teacherId":1}` → `201 {"durationMinutes":30,"maxPoints":20.0,"id":6,"title":"Quiz de controle","deadline":null}` (duration only) **[Verified at C3]**; with `deadline` **and** `durationMinutes` → `201 {"durationMinutes":30,...,"id":9,"deadline":"2026-12-15"}` (both) **[Verified at C3]**; the validation requires at least one of the two (`ExerciseController.java:65-67`) |
| 2 | A submission **after the duration ends is refused with a clear message (HTTP 422)** | **Met** | After starting a 1-minute exercise, submitting after the expiry returned `422 {"error":"Temps écoulé : l'exercice durait 1 minutes et a été démarré à 2026-12-15T14:35:20.863856"}` **[Verified at C3]**; the check is `now.isAfter(startedAt.plusMinutes(duration))` (`SubmissionController.java:73-76`) |
| 3 | Exercises **without a duration work exactly as before** | **Met** | `POST /exercises/4/submissions` (exercise 4 has only a deadline, student 6) → `201 {"late":false,"id":13,"submittedAt":"…","message":"Soumission enregistrée"}` **[Verified at C3]**; the duration branch is skipped when `duration_minutes` is null (`SubmissionController.java:65`); `GET /submissions/14` on a timed exercise still returns the same shape as before **[Verified]** |
| 4 | For an exercise that **also has a deadline, the C1 penalty still applies** relative to that deadline | **Met** | An exercise with `deadline = 2026-12-15` **and** `duration_minutes = 30` (inserted with SQL, because the API refuses a deadline in the past — `ExerciseController.java:75-77`): a submission made on 2026-12-16 at 09:57 was graded **`14.4`** for 16/20 (one started day late) and reported `late: true` by the grading response, by `GET /submissions/13` and by the transcript; the CSV export writes `oui` and `14,4` **[Verified at C3]** |
| 5 | The grade report shows, **for each timed exercise, the time the student used** | **Partly met** | The transcript contains `"durationMinutes":30` and `"timeUsedMinutes":0` for the timed exercise **[Verified at C3]**. But the value is `submitted_at − started_at` truncated to whole minutes (`GradeReport.java:64-67`), so a student who answers in 30 seconds is reported as **0 minutes** **[Verified: the transcript showed `timeUsedMinutes: 0` for a submission made 0.1 minute after the start]**, and the "time used" counts the whole time since the exercise was opened, including idle time |
| 6 | (Implicit) The countdown **starts when the student opens the exercise** and cannot be restarted | **Met** | `POST /exercises/6/start` → `201 {"studentId":1,…,"startedAt":"2026-12-15T14:31:47.225969","endsAt":"2026-12-15T14:32:47.225969"}`; a second identical call → `200` with the **same** `startedAt` and `endsAt` **[Verified at C3]** (`ExerciseController.java:136-144`) |
| 7 | (Implicit) A submission on a timed exercise **before** it is started must be refused | **Met** | `POST /exercises/6/submissions` without a start → `422 {"error":"Cet exercice est minuté : démarrez-le avec POST /exercises/6/start avant de soumettre"}` **[Verified at C3]** (`SubmissionController.java:68-71`) |

### 2.2 Functional bugs and edge cases

| Edge case | What C3 does | Finding |
| --- | --- | --- |
| **Existing database (C2 schema) + C3 code** | The application starts, then `/exercises`, `/exercises/{id}` and `/students/{id}/transcript` answer **HTTP 500**; root cause `PSQLException: The column name duration_minutes was not found in this ResultSet` **[Verified at C3]** | C3-F02 |
| **Timed exercise without a deadline** | The transcript and the submission details print `"late":false` and the CSV export prints `non` in the `en_retard` column, although there is no deadline to be late against **[Verified at C3]** | C3-F04 |
| **Null deadline in the export SQL** | `(s.submitted_at::date > e.deadline)` yields NULL, and `Boolean.TRUE.equals(null)` is false, so the export prints `non` rather than "no deadline" (`CsvExport.java:26`, `:54`) | C3-F04 |
| **Restarting the countdown** | Impossible: the second start returns the original instants with status 200 **[Verified at C3]** | sound |
| **Time used** | Truncated to whole minutes; an immediate answer shows `0` **[Verified at C3]**; it measures elapsed time, not active time | C3-F05 |
| **Two students on the same timed exercise** | Allowed and intended: `exercise_start` is keyed by `(exercise_id, student_id)` **[Verified: student 1 and student 2 started the same exercise with different `startedAt`]** | sound |
| **Concurrent `start` calls for the same student** | Check-then-insert (`ExerciseController.java:132-144`): two simultaneous requests can both see no row; the second INSERT hits the primary key and the request answers HTTP 500 instead of returning the existing start [Inferred from the code; not reproduced] | C3-F09 |
| **`duration_minutes` at the database level** | No `CHECK (duration_minutes > 0)` in `schema.sql:27`; the "duration must be positive" rule exists only in the controller (`ExerciseController.java:82-84`), so a row inserted by SQL or by `data.sql` could carry 0 (an exercise that expires immediately) [Inferred from the schema] | C3-F15 |
| **Missing `duration_minutes` in an existing row** | `rs.getInt` + `rs.wasNull()` (`ExerciseController.java:33-34`, `49-50`) — the correct handling of a nullable column, but duplicated in two methods | C3-F13 |
| **Ordering of the transcript** | `ORDER BY e.deadline` (`GradeReport.java:38`) on a nullable column: in PostgreSQL, NULLs sort **last** in an ascending order, so timed exercises appear at the end of the transcript **[Verified: the timed exercises were the last lines]** | C3-F12 |
| **Deadlines and time zones** | Unchanged from C1/C2: the deadline is a `DATE`, the countdown uses `LocalDateTime.now()` (server zone), and the export computes "late" with the database session zone (`CsvExport.java:26`) | C1-F10 |
| **Double submission** | Unchanged: check-then-insert with the `UNIQUE` constraint as the only guard (`SubmissionController.java:55-59`, `schema.sql:50`) | C1-F16 / 4.4 |
| **`max(id)` as the new identifier** | Unchanged and now also in the create path of the new feature (`ExerciseController.java:103`) | C3-F08 |

---

## 3. Code inventory and responsibility map

The file set is still 14 files, **no test source directory and no test dependency** (`pom.xml:25-43`) **[Verified]**. Seven files changed.

| File | Purpose | Actors who can ask to change it | Distinct reasons to change | Collaborators | Changed at C3? |
| --- | --- | --- | --- | --- | --- |
| `src/main/java/hei/school/SubmissionController.java` (194 lines) | HTTP endpoints submit / read / grade; validation, SQL, penalty rule, email, SMS, **countdown enforcement** | Students (submission rules, countdown), teachers (grading, penalty), communication (email, SMS), API consumers, platform/DBA | 5 (unchanged) + the **timer rule** now also lives here | `JdbcTemplate`, `JavaMailSender` | **yes (+25 / −8)** |
| `src/main/java/hei/school/ExerciseController.java` (153 lines) | List/get/create exercises, **start the countdown** | Teachers (exercise fields, window validation), students (when the timer starts), API consumers, platform/DBA | 4 (the timer start is a **new** reason) | `JdbcTemplate`, `Exercise` | **yes (+67 / −13)** |
| `src/main/java/hei/school/GradeReport.java` (99 lines) | Transcript, average, penalty copy, **time used** | Registrar (shape, ordering), teachers (rule), students (time used), DBA | 4 | `JdbcTemplate` | **yes (+15 / −6)** |
| `src/main/java/hei/school/CsvExport.java` (63 lines) | CSV for the registrar, penalty copy | Registrar (columns, separator, ordering), teachers (rule), DBA | 3 | `JdbcTemplate` | **yes (+5 / −3)** |
| `src/main/java/hei/school/Exercise.java` (70 lines) | Mutable bean; now with a nullable `durationMinutes` | Teachers (fields), platform/DBA (columns), API consumers (JSON shape) | 3 | used by `ExerciseController` | **yes (+9)** |
| `src/main/java/hei/school/StudentController.java` (35 lines) | List students, delegate the transcript | Registrar, API consumers | 2 | `JdbcTemplate`, `GradeReport` | no |
| `src/main/java/hei/school/KilasyApplication.java` (12 lines) | Entry point | Ops | 1 | Spring Boot | no |
| `src/main/resources/schema.sql` (51 lines) | DDL: teacher, student, exercise (deadline nullable + duration), **exercise_start**, submission | DBA/platform, teachers (data model), **ops (migration path)** | 4 | PostgreSQL via Spring SQL init | **yes (+10 / −1)** |
| `src/main/resources/data.sql` (42 lines) | Demo data (unchanged at C3) | Demo/QA | 1 | PostgreSQL | no |
| `src/main/resources/application.properties` (13 lines) | Datasource, mail, SQL init | Ops | 1 | Spring Boot | no |
| `pom.xml` (53 lines) | Build and dependencies (no test tooling) | Ops/build, developers | 2 | Maven | no |
| `compose.yaml` (17 lines) | Local PostgreSQL + Mailpit | Ops/developers | 1 | Docker | no |
| `README.md` (86 lines) | API documentation (one new endpoint row at `:38`); states that there is no authentication (`:46`) and that the SQL scripts are idempotent (`:29`) | Users, support, ops | 2 | — | **yes (+1)** |
| `.gitignore` | Ignore build/IDE files | Developers | 1 | — | no |

**Reasons to change of the three methods C3 touched most:**

* `SubmissionController.submit` (`:33-91`) — **5 reasons**: request validation (`:34-45`), existence checks and the duplicate check (`:47-59`), the **window rules** (`:61-78`: read the window, check the countdown, compute lateness), persistence (`:80-83`) and the HTTP response (`:85-90`). The timer rule and the lateness rule now sit in the same method, although they belong to two different windows.
* `ExerciseController.create` (`:59-113`) — **4 reasons**: title validation (`:61-64`), **window validation** (`:65-92`: at least one window, parsable deadline, future deadline, positive duration, positive scale), persistence and id (`:99-103`), response and log (`:105-112`).
* `ExerciseController.start` (`:115-152`) — **3 reasons**: request validation and existence (`:117-131`), the **timer start policy** (`:132-144`: create once, reuse afterwards), the response shape and status code (`:145-151`).
* `GradeReport.build` (`:27-98`) — **4 reasons**: the query and its joins (`:28-39`), the per-line status rules (`:49-86`: not submitted / not graded / graded, and now the **time used**), the penalty copy (`:74-79`), and the report/average (`:90-97`).

---

## 4. Findings register

### 4.1 Inherited findings (still present at C3)

| ID | Severity | Location at C3 | Still true? |
| --- | --- | --- | --- |
| C1-F01 | High | `SubmissionController.java:117-120`, `:157-160`; `GradeReport.java:74-77`; `CsvExport.java:40-42` | Yes — the penalty rule is still copied four times, now with null-safe deadlines. |
| C1-F02 | High | `SubmissionController.java:121`, `:161`; `GradeReport.java:78-79`; `CsvExport.java:43-44` | Yes — grading 13.8 vs export 13,7 for 27.5/40 **[Verified at C3]** |
| C1-F03 | High | `SubmissionController.java:128-193` (the grading method, 66 lines) | Yes — five reasons to change, unchanged by C3. |
| C1-F04 | High | `SubmissionController.java:149-150` + `:178` | Yes — the grade is committed, then the e-mail is sent unguarded. |
| C1-F05 | Medium | `SubmissionController.java:117-120`; `GradeReport.java:74-77` | Yes — the rule is still unnamed and recomputed on read. |
| C1-F06 | Medium | `SubmissionController.java:37-39, 99-100, 114-115, 132-133, 144, 164, 169`; `GradeReport.java:28-38`; `CsvExport.java:35-39` | Yes — maps and casts everywhere. |
| C1-F07 | Medium | `GradeReport.java:29-31`; `StudentController.java:29-32` | Yes — `return null` for an unknown student. |
| C1-F08 | Medium | `SubmissionController.java:95-97, 135-139, 149-150`; `GradeReport.java:34-39`; `CsvExport.java:24-28`; `schema.sql:19-51` | Yes — and wider: two more tables/columns are now known by string. |
| C1-F09 | Medium | `ExerciseController.java:70-74` | **Partly improved**: the message is now truthful for a *format* error, but the catch is still `catch (Exception)` and a *wrong type* produces the same message. |
| C1-F10 | Medium | `SubmissionController.java:64, 67`; `CsvExport.java:26`; `schema.sql:37` | Yes — two clocks for "late". |
| C1-F11 | Medium | `SubmissionController.java:119-121, 157-160`; `GradeReport.java:74-77`; `CsvExport.java:40-42` | Yes — the penalty constants are still unnamed; C3 adds `20`, `10`, `60`… in the timer arithmetic without names. |
| C1-F12 | Low | `SubmissionController.java:94`; `GradeReport.java:27`; `CsvExport.java:35` | Yes — `get`, `build`, `n`. |
| C1-F13 | Medium | `pom.xml:25-43`; no `src/test` | Yes — **and now much worse**: the new countdown behaviour, the new validation rules and the new report field are all untested. |
| C1-F14 | Low | `SubmissionController.java:83`; `ExerciseController.java:103` | Yes — `SELECT max(id)` (and C3 adds a second occurrence). |
| C1-F16 | Medium | `SubmissionController.java:37, 63, 132` | Yes — unchecked casts (and C3 adds `((Integer) exercises.get(0).get("duration_minutes"))`, `SubmissionController.java:63`). |
| C2-F01 | High | `SubmissionController.java:181-183` | Yes — the second channel is still a literal inside the grading method. |
| C2-F02 | High | `SubmissionController.java:149-150` → `:178` → `:181-183` | Yes — a mail outage still kills the request and suppresses the SMS. |
| C2-F03 | High | `SubmissionController.java:181-183` | Yes — the failure semantics of the channel are still accidental. |
| C2-F04 | Medium | `SubmissionController.java:182`; `schema.sql:15` | Yes — the phone number is printed; a missing phone is not handled. |
| C2-F05 | Medium | `SubmissionController.java:172` vs `:183` | Yes — two rendering rules for the same grade (13.8 / 13,8). |
| C2-F06 | Medium | `SubmissionController.java:135-139` | Yes — the grading query still collects the notification data. |
| C2-F07 | Low | `SubmissionController.java:181` | Yes — "simulated" is still only a comment. |

### 4.2 New findings introduced by C3

#### C3-F01 — One concept ("the submission window") spread over five files (High)

* **Location:** `ExerciseController.java:33-34, 49-50, 65-85, 125-128`; `SubmissionController.java:61-78`; `GradeReport.java:49-51, 64-67`; `Exercise.java:13, 63-69`; `schema.sql:26-27, 31-37`.
* **Course principle:** Chapter 2, 2.1 — one source of truth for a business rule; hidden dependencies (`dépendances cachées`); 2.2 — single responsibility (`responsabilité unique`), open/closed.
* **Evidence:**

```java
// ExerciseController.java:125-128 — "is this exercise timed?"
Integer duration = (Integer) exercises.get(0).get("duration_minutes");
if (duration == null) {
    return ResponseEntity.badRequest().body(Map.of("error", "Cet exercice n'est pas minuté"));
}
```

```java
// SubmissionController.java:63 — the same decision, elsewhere
Integer duration = (Integer) exercises.get(0).get("duration_minutes");
```

```java
// GradeReport.java:49-51 — and again
if (row.get("duration_minutes") != null) {
    line.put("durationMinutes", row.get("duration_minutes"));
}
```

* **Why it is a problem (cost of change):** the *window* of an exercise is one concept with three variants (fixed deadline, time limit, both). The code stores it in two nullable columns and each class re-derives its own meaning from the null pattern. The rule "what is the window of this exercise?" therefore has **five** code sites and **four** different readings (creation validation, start, submission, report).
* **Concrete consequence:** a new variant — "a duration in hours", "a window that opens tomorrow", "an attempt limit of 3" — requires a new column **and** an edit in `ExerciseController.create`, `ExerciseController.start`, `SubmissionController.submit`, `GradeReport.build` and `CsvExport.export`; the null pattern becomes a three-way or four-way boolean, and the probability that one place forgets a variant grows with every variant.
* **Recommended fix:** model the window as a value: `SubmissionWindow` with `FixedDeadline` and `TimeLimit` implementations (section 7, design change D1), and let the controllers work with it.

#### C3-F02 — The schema change is not a migration: existing deployments break (High)

* **Location:** `src/main/resources/schema.sql:19-37` (`CREATE TABLE IF NOT EXISTS exercise (… deadline DATE, duration_minutes INT …)`, `CREATE TABLE IF NOT EXISTS exercise_start (…)`), together with `src/main/resources/application.properties:9` (`spring.sql.init.mode=always`).
* **Course principle:** Chapter 1, principle 5 — errors: truthful behaviour, technical failures must be visible; Chapter 2, 2.1 — hidden dependencies (the code assumes a column that the deployment may not have).
* **Evidence (runtime at C3):** a database was created with the **C2** schema (as an existing deployment would have), then the C3 application was started against it. The application **starts** (no failure at boot), but:

```
GET /exercises            -> HTTP 500 {"status":500,"error":"Internal Server Error"}
GET /exercises/1         -> HTTP 500
GET /students/1/transcript -> HTTP 500
server log: org.springframework.jdbc.BadSqlGrammarException … root cause
            org.postgresql.util.PSQLException: The column name duration_minutes was not found in this ResultSet
```

  **[Verified at C3]**. The `exercise_start` table *is* created (it did not exist), but the `exercise` table is left untouched because `CREATE TABLE IF NOT EXISTS` never alters an existing table.
* **Why it is a problem:** the schema script is *idempotent* (creating what is missing) but not *migrating* (evolving what exists). The README states that "the schema and the demo data are created only if missing, and existing data is kept" (`README.md:29`) — true, and precisely the reason the upgrade path is broken: existing data is kept **and** the new column is missing.
* **Concrete consequence:** the moment the client deploys C3 on the existing installation, every endpoint that lists or reads an exercise answers 500. The error message even blames the *ResultSet* rather than the missing column, because the query is `SELECT *` — which makes the diagnosis harder.
* **Recommended fix:** ship a migration (Flyway/Liquibase, or at least an explicit `ALTER TABLE exercise ADD COLUMN IF NOT EXISTS duration_minutes INT;` and `ALTER TABLE exercise ALTER COLUMN deadline DROP NOT NULL;`) and make the application fail fast at startup if the schema does not match the code.

#### C3-F03 — The window is encoded in two nullable columns (Medium)

* **Location:** `schema.sql:26-27` (`deadline DATE`, `duration_minutes INT`), `Exercise.java:12-13` (`LocalDate deadline`, `Integer durationMinutes`), `ExerciseController.java:33-34` and `49-50` (`rs.getInt("duration_minutes")` + `rs.wasNull()`).
* **Course principle:** Chapter 1, principle 4 — explicit types (`types explicites`), absence must be explicit; Chapter 2, 2.4 — model the variants by composition.
* **Evidence:** three variants exist — deadline only, duration only, both — and they are distinguished by the combination of two nullable columns; `null` means "no deadline" **or** "not timed", depending on the other column.
* **Why it is a problem:** the course warns against using `null` to signal absence where a clearer mechanism exists. Here the absence is not free: every reader must know the two-column protocol (`deadline != null` → fixed deadline; `duration != null` → timed; both → two different rules applied at once, as C3 does in `submit()`).
* **Concrete consequence:** an invalid combination (a duration of 0 — C3-F15; or a deadline in the past together with a duration) is only prevented in the controller, so the database can hold states the application does not expect.
* **Recommended fix:** one explicit type — `SubmissionWindow` (sealed interface) or, at minimum, a `CHECK` constraint and a documented protocol.

#### C3-F04 — "Not late" is asserted for an exercise that has no deadline (Medium)

* **Location:** `CsvExport.java:26` (`(s.submitted_at::date > e.deadline) AS late`), `:54` (`Boolean.TRUE.equals(row.get("late")) ? "oui" : "non"`); `GradeReport.java:63` (`line.put("late", deadline != null && submittedAt.toLocalDate().isAfter(deadline))`); `SubmissionController.java:78`, `:112`, `:154`.
* **Course principle:** Chapter 1, principle 5 — truthful behaviour and messages; Chapter 1, principle 6 — one rule for "is this late?".
* **Evidence (runtime at C3):** a timed exercise without a deadline (`"Quiz de controle"`, 30 minutes) produced the CSV line

```
STD24006;Felix;…;Quiz de controle;;2026-12-16 09:03:15.608465;non;
```

  — the deadline cell is empty and the `en_retard` cell says **`non`**, as if the submission had been checked against a deadline that does not exist. The transcript shows `"deadline":null,"durationMinutes":30,…,"late":false` **[Verified at C3]**.
* **Why it is a problem:** the SQL comparison yields NULL, and `Boolean.TRUE.equals(null)` turns "unknown" into "false"; the export then states a fact it does not know. The `late` concept now has **two** meanings (late w.r.t. a deadline, expired w.r.t. a duration) and only one of them is reported.
* **Concrete consequence:** the registrar sees "not late" for every timed exercise and cannot distinguish "on time" from "no deadline applies". A teacher reading the transcript may conclude that a student was inside the time limit when in fact the timer had expired (the transcript does not say whether the countdown was respected).
* **Recommended fix:** report the *window* rather than a boolean: `window: "deadline" | "time limit" | "deadline + time limit"` and a `late` value only when a deadline exists; use `Optional`/an explicit "not applicable" in the CSV.

#### C3-F05 — "Time used" is elapsed time, truncated to minutes (Medium)

* **Location:** `GradeReport.java:64-67` — `timeUsedMinutes = Duration.between(startedAt, submittedAt).toMinutes()`.
* **Course principle:** Chapter 1, principle 1 — naming (the name must describe the value); principle 4 — explicit types.
* **Evidence (runtime at C3):** a student opened the timed exercise and submitted 0.1 minute later; the transcript showed `"timeUsedMinutes":0` **[Verified at C3]**. The value is also computed at *read* time, from the two stored instants.
* **Why it is a problem:** the name says "time used", the code measures "time elapsed between opening and submitting" — idle time included — and truncates to whole minutes, so a fast student is reported as 0 and a 119-second answer as 1 minute.
* **Concrete consequence:** the teacher cannot distinguish a student who answered immediately from a student who was locked out for a minute, and the value cannot be compared with the duration at a fine grain.
* **Recommended fix:** expose seconds (`timeUsedSeconds`) or a `Duration`, and name it after what it measures (`elapsedSinceStart`); store it with the submission if it must be stable.

#### C3-F06 — The two halves of the timer live in two classes (Medium)

* **Location:** `ExerciseController.start` (`:115-152`) **creates** the window; `SubmissionController.submit` (`:63-77`) **enforces** it.
* **Course principle:** Chapter 2, 2.2 — single responsibility (`responsabilité unique`) and cohesion (`cohésion`); 2.1 — the rule must have one home.
* **Evidence:** the start instant is written by `ExerciseController` and read by `SubmissionController` through the `exercise_start` table; neither class owns the notion of "the countdown of exercise E for student S".
* **Why it is a problem:** a reader looking for "what does the timer mean?" must open two controllers and the schema. If the rule changes (for example "the timer starts when the student opens the exercise **and** the deadline is the earliest of the two"), both classes must be edited, and nothing reminds the developer that both exist.
* **Concrete consequence:** the "deadline + duration" case is handled by *two independent mechanisms* (the C1 penalty on the deadline, the countdown on the duration) with no place where their interaction is stated; the client rule "the deadline still applies" is satisfied by accident of the code layout.
* **Recommended fix:** one domain service that owns the window (`TimedExerciseService` / a `SubmissionWindow` value) used by both endpoints.

#### C3-F07 — `catch (Exception)` with one message for two different causes (Medium)

* **Location:** `ExerciseController.java:70-74`.
* **Course principle:** Chapter 1, principle 5 — error handling (`gestion des erreurs`): catch only what you can handle, and make the message describe the real cause.
* **Evidence (runtime at C3):** `POST /exercises` with `{"deadline":123}` → `400 {"error":"L'échéance doit être au format AAAA-MM-JJ"}`; with `{"deadline":"10/11/2026"}` → the **same** message. The first case is a *type* error (a `ClassCastException`), the second a *format* error (a `DateTimeParseException`); the catch covers both plus any other `RuntimeException`.
* **Why it is a problem:** the message improved compared with C1/C2 (it no longer says "the deadline is mandatory" when it was supplied), but the broad catch still hides the difference between "wrong type" and "wrong format", and it swallows every other exception raised by the parsing line.
* **Concrete consequence:** the API tells a caller that sent a number that its date is malformed — close enough to be understood, but wrong; and a future bug inside that `try` block would be reported as a user error.
* **Recommended fix:** catch `DateTimeParseException` explicitly, validate the type before casting (`body.get("deadline") instanceof String`), and answer two distinct messages.

#### C3-F08 — The new exercise id is read with `SELECT max(id)` (Medium)

* **Location:** `ExerciseController.java:99-103`.
* **Course principle:** Chapter 2, 2.1 — internal-knowledge coupling (`connaissance interne`).
* **Evidence:** `Long id = jdbcTemplate.queryForObject("SELECT max(id) FROM exercise", Long.class);` right after the INSERT.
* **Why it is a problem:** the identifier of the row just written is not returned by the write; the code guesses it from the table's maximum, assuming it is the only writer and that ids are monotonic. C3 adds a **second** occurrence of the pattern.
* **Concrete consequence:** two teachers creating an exercise at the same time can receive the same id, and the second response can point at the first exercise [Inferred; not reproduced with concurrent requests].
* **Recommended fix:** `INSERT … RETURNING id` (PostgreSQL) or `KeyHolder`.

#### C3-F09 — Check-then-insert on `exercise_start` (Medium)

* **Location:** `ExerciseController.java:132-144`.
* **Course principle:** Chapter 1, principle 5 — errors: an expected situation must not be reported as a technical failure; Chapter 2, 2.1 — coupling.
* **Evidence:** `SELECT started_at FROM exercise_start WHERE exercise_id = ? AND student_id = ?` and, if the result is empty, an `INSERT` — the primary key `(exercise_id, student_id)` (`schema.sql:36`) is the real guard.
* **Why it is a problem:** two simultaneous "open the exercise" requests from the same student (a double click, a retry) can both see an empty result; the second INSERT then violates the primary key and the request answers HTTP 500, although the situation is entirely normal.
* **Concrete consequence:** the student sees a server error when opening an exercise, and the teacher sees a failed request in the log [Inferred from the code; not reproduced].
* **Recommended fix:** `INSERT … ON CONFLICT DO NOTHING` followed by a `SELECT`, or catch the duplicate-key error and return the existing row with status 200.

#### C3-F10 — Anyone can start an exercise on behalf of any student (Medium)

* **Location:** `ExerciseController.java:116-120` (`studentId` taken from the request body), `README.md:46` (*"There is no authentication yet: the student or teacher identifier is passed in the request body"*).
* **Course principle:** Chapter 1, principle 5 — the actor of an operation must be known (the course's "who is the student?" question); Chapter 2, 2.2 — the actor decides the rules.
* **Evidence:** the endpoint takes `studentId` from the payload and inserts the `exercise_start` row for that student; there is no authentication and no check that the caller is that student.
* **Why it is a problem:** starting the countdown is an operation *on behalf of* a student: it consumes their time. Accepting the identity from the body means the identity is not verified — and the timer is the very thing the student is graded on.
* **Concrete consequence:** another student (or any unauthenticated caller) can start the countdown for a victim, shortening the time they have; the transcript then reports the victim's `timeUsedMinutes` as if they had worked for it.
* **Recommended fix:** take the student identity from the authenticated principal, never from the body.

#### C3-F11 — `Exercise` stays a mutable bean whose JSON is the internal shape (Low)

* **Location:** `Exercise.java:5-70` (setters for every field, including the new `durationMinutes` at `:63-69`).
* **Course principle:** Chapter 1, principle 4 — immutability (`immutabilité`) and explicit types; principle 1 — naming.
* **Evidence:** `GET /exercises/6` answers `{"deadline":null,"description":"…","durationMinutes":1,"id":6,"maxPoints":20.0,"teacherId":1,"title":"Quiz Java"}` **[Verified at C3]** — the API exposes the two nullable window fields side by side, and the same object is used both as a database row mapper and as the JSON payload.
* **Why it is a problem:** the representation *is* the design decision here: two nullable fields instead of one window object. The bean has no invariant (nothing prevents `deadline = null` with `durationMinutes = null`, which the controller rejects but the bean does not).
* **Concrete consequence:** every consumer of the API has to know the two-column protocol to know whether an exercise is timed.
* **Recommended fix:** a record with an explicit `SubmissionWindow` field, and a separate response DTO.

#### C3-F12 — The transcript order depends on a nullable column (Low)

* **Location:** `GradeReport.java:38` (`ORDER BY e.deadline`).
* **Course principle:** Chapter 2, 2.1 — hidden dependency (a database default decides a user-visible order).
* **Evidence:** in PostgreSQL, `NULL`s sort **last** in an ascending order, so the timed exercises appear at the end of the transcript **[Verified at C3]** — an outcome nobody wrote down.
* **Why it is a problem:** the order is a product decision ("by deadline, then by exercise") but it is delegated to the database's default NULL handling, which differs between PostgreSQL and, for instance, MySQL (NULLs first).
* **Concrete consequence:** switching the database silently reorders every student's transcript.
* **Recommended fix:** `ORDER BY e.deadline NULLS LAST, e.title` (or order by the window's real closing date), stated explicitly.

#### C3-F13 — The row mapping of `duration_minutes` is duplicated (Medium)

* **Location:** `ExerciseController.java:25-36` (the mapping in `list`) and `ExerciseController.java:41-52` (the mapping in `get`).
* **Course principle:** Chapter 1, principle 6 — duplication (`duplication`): the rule of three applies to look-alike code; Chapter 2, 2.1 — coupling.
* **Evidence:** both methods contain the same ten lines of mapping, including the subtle `int duration = rs.getInt("duration_minutes"); e.setDurationMinutes(rs.wasNull() ? null : duration);` (`:33-34`, `:49-50`).
* **Why it is a problem:** this is the classic look-alike duplication the *rule of three* is meant to catch: the third copy (a `search` endpoint, a report) would make the rule apply. The nullable-column handling is a rule that must be written identically everywhere.
* **Concrete consequence:** a future column added to `exercise` must be added in two places today, three later.
* **Recommended fix:** a single row mapper (`RowMapper<Exercise>`) or a repository method.

#### C3-F14 — The status code of `start` changes on replay, without saying so (Low)

* **Location:** `ExerciseController.java:136-144` (`status = 201` on creation, `status = 200` on replay), `:145-151` (the body).
* **Course principle:** Chapter 1, principle 5 — errors and truthful contracts; Chapter 2, 2.4 — predictability.
* **Evidence:** the first call answers 201, the second 200, and **both bodies are identical** (`exerciseId`, `studentId`, `startedAt`, `durationMinutes`, `endsAt`) **[Verified at C3]**. Nothing in the body tells the client whether the timer was started by this call.
* **Why it is a problem:** the difference between "I started your timer now" and "your timer was already running" is meaningful for a client that wants to display a countdown, and the client can only infer it from the status code.
* **Concrete consequence:** a client that treats 201 as "timer started" and 200 as "already started" must encode that convention outside the API.
* **Recommended fix:** return the same status code for both, and add an explicit field (`alreadyStarted: true|false`).

#### C3-F15 — "The duration must be positive" is not a database rule (Low)

* **Location:** `ExerciseController.java:80-85` (the check), `schema.sql:27` (`duration_minutes INT`, no `CHECK`).
* **Course principle:** Chapter 1, principle 5 — the rule must be enforced where the data lives; Chapter 2, 2.1 — the rule has one authoritative implementation.
* **Evidence:** the validation exists only in the HTTP layer; the demo data inserts rows with explicit ids (`data.sql:14-18`) and any future script could insert `duration_minutes = 0`.
* **Why it is a problem:** a rule that exists in only one place can be bypassed; an exercise with a duration of 0 would expire at the instant it is opened (`startedAt.plusMinutes(0)` is in the past, `SubmissionController.java:73`).
* **Concrete consequence:** a bad row makes the exercise unusable, and the error appears as "Temps écoulé" on the student's first submission — a confusing message for a data problem [Inferred].
* **Recommended fix:** `CHECK (duration_minutes IS NULL OR duration_minutes > 0)` in the schema, and keep the friendly HTTP message.

### 4.3 Coverage checklist

| Required category | Where it is covered at C3 |
| --- | --- |
| Duplicated rules | C3-F01 (the window, five sites), C3-F13 (the row mapping), C1-F01 (the penalty, four copies), C2-F05 (the rendering of a grade) |
| Hidden side effects | C2-F02 (the e-mail then the SMS, chained), C1-F04 (the grade is saved before the e-mail), C3-F06 (the start writes a row that the submission later reads) |
| Every `Map` / cast | C1-F06, C1-F16 (unchanged), C3-F01 (`(Integer) row.get("duration_minutes")` — an unchecked cast on a nullable column) |
| Every `try/catch` | C3-F07 — still the **only** `try/catch` in the code base (`ExerciseController.java:70-74`); C3 added none around the new timer logic [Verified: the whole diff was read] |
| Every `null` return | C1-F07 — unchanged (`GradeReport.java:30`) |
| Magic numbers | C1-F11 (penalty constants), **C3-F01/C3-F15** (`20` in the "grade out of 20", `10`, `60`, `1` in the timer arithmetic, `1440`/`1439` in the penalty, `30` in "1 minutes" wording) |
| Hidden dependencies | C3-F01 (the window columns and table), C3-F02 (the schema evolution), C3-F12 (the NULL ordering), C3-F03 (the null protocol), C1-F08/F10 |
| Law of Demeter chains | **None** — still no object chains; the new code navigates maps (`row.get("duration_minutes")`) |
| Inheritance | **None** — C3 deliberately avoids `TimedExercise extends Exercise`; the variants are encoded in columns (a positive for Liskov; the missed composition opportunity is C3-F01, C3-F03) |
| New endpoints and states | C3-F04 (the "late" verdict without a deadline), C3-F05 (time used), C3-F09 (concurrent starts), C3-F10 (identity), C3-F14 (replay status) |
| Deployment | C3-F02 (the schema is not a migration), C3-F15 (no database constraint) |

### 4.4 Beyond the course

* **The identity of the student is not verified** on `/exercises/{id}/start` (C3-F10): the timer of any student can be started by anyone. With authentication still absent (`README.md:46`), the same applies to every endpoint.
* **No brute-force protection on the countdown**: a caller can start and inspect `endsAt` for any student/exercise pair.
* **Personal data**: the phone number is still printed to stdout by the SMS line (`SubmissionController.java:182`), and the e-mail address by `:179`.
* **CSV injection**: unchanged — a student name beginning with `=` is written verbatim into the export (`CsvExport.java:47-53`); verified at C3 with a crafted student (`=cmd|calc;A1` appeared as-is) **[Verified at C3]**.
* **Time-of-check / time-of-use**: the countdown is checked with the server clock at the moment of the check (`SubmissionController.java:64`, `:73`); a submission arriving during a long transaction could be accepted slightly after the expiry [Inferred].
* **Denial of service by creation**: `POST /exercises` is open and unbounded; anyone can create exercises and start timers [Inferred].

---

## 5. Course conformity matrix

Rubric: **0** = the opposite of the principle is present and causes problems; **1** = strongly violated; **2** = mostly violated with a few good points; **3** = mixed; **4** = mostly conforming with gaps; **5** = fully conforming. Status words: *Conforms*, *Partly*, *Does not conform*, *Not applicable*. The previous score (C2) is given for comparison; the full justification for C2 is in [`c2-audit.md`](c2-audit.md).

### 5.1 Chapter 1 — Clean code

#### 1.0 The three criteria, judged separately

| Criterion | Status | Score (C2 → C3) | What the course asks | What this commit does | Why | Impact | How to improve | Exam angle |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Readable (lisible)** | Partly | **2** (2 → 2) | Another developer must understand the code without running it. | The new code is *clear* in isolation: `start()` reads like a use case, the 422 messages are explicit, and the schema diff is small. But the reader must now hold **three** window rules in their head (creation validation in `ExerciseController`, enforcement in `SubmissionController`, reporting in `GradeReport`) and decode the two-nullable-column protocol. | Each individual method is understandable; the *feature* is not, because it has no single place. | A change to the window semantics needs three edits and a mental map of which class owns what. | One `SubmissionWindow` value + one service that owns the rules. | "Is C3 readable? Separate the two questions you are asking." |
| **Maintainable / modifiable (maintenable)** | Does not conform | **1** (1 → 1) | One change touches one place; one source of truth per rule. | 132 inserted lines for one feature, spread over 7 files; the new rule ("when is a timed submission accepted?") exists in `ExerciseController.start`, `SubmissionController.submit` and `GradeReport.build`, and the schema itself needs a migration that does not exist. | The commit answered "add a duration" with "add a column, a table, a rule in three classes and a new endpoint". | The cost of the next window variant is at least five code sites plus a migration. | Model the window once; make the three classes read it. | "How many places must change to add a second kind of timed exercise?" |
| **Testable (testable)** | Does not conform | **1** (1 → 1) | Behaviour must be verifiable in isolation, without DB, mail or full startup. | The countdown rules are inline in methods that query PostgreSQL and send an e-mail; `pom.xml:25-43` has no test dependency, the repository has no `src/test`. The new behaviour is the most testable of the whole application *in principle* (a pure "is the window still open?" decision) and is the least testable in practice. | There is no seam: `now` comes from `LocalDateTime.now()` (`:64`, `:73`), the window comes from a map (`:63`), and the decision is made between two SQL statements. | The 422 rules, the "cannot restart" rule and the "time used" rule are protected by nothing; the migration breakage (C3-F02) was found by hand. | A `Clock` injected into the service, a `SubmissionWindow` value, and a pure `isOpen(now)` test. | "What would a unit test of the C3 countdown need to control time? Name the seam." |

#### 1.1 Naming (nommage)

* **Status:** Partly — **Score 2** (2 → 2).
* **What the course asks:** names reveal intent; domain constants are named; a name describes what the value is.
* **What this commit does:** the new domain vocabulary is thin and partly wrong: `duration_minutes` (a column) becomes `durationMinutes` (a field) and is used as the test "is this exercise timed?"; `started_at`/`startedAt` is the opening instant, but the report calls the difference `timeUsedMinutes` when it is elapsed time (C3-F05); `late` is asserted for exercises that have no deadline (C3-F04); the timer constants (minutes, seconds) are inline literals.
* **Why:** the feature introduced three concepts (window, opening instant, elapsed time) and named them after their storage rather than after their meaning.
* **Impact:** "what does `late` mean here?" and "what does `timeUsedMinutes` measure?" cannot be answered from the code; the answers differ per endpoint.
* **How to improve:**

```java
// Before — C3: a column name used as a concept
Integer duration = (Integer) exercises.get(0).get("duration_minutes");
if (duration == null) { … "Cet exercice n'est pas minuté" … }

// After — the concept is named and typed
SubmissionWindow window = windowOf(exercise);        // FixedDeadline | TimeLimit
boolean stillOpen = window.isOpen(clock.instant());
```

* **Exam angle:** "Give one C3 name that describes a storage detail rather than a domain concept."

#### 1.2 Focused functions (fonctions ciblées)

* **Status:** Does not conform — **Score 1** (2 → 1). **Regression.**
* **What the course asks:** one responsibility per function, at one level of abstraction; name the long or mixed functions.
* **What this commit does:** C3 lengthens three already-long methods and adds a fourth long one:

| Method | Lines at C3 | Responsibilities |
| --- | --- | --- |
| `SubmissionController.submit` | 59 (`:33-91`) | validation, existence, duplicate check, **window rules**, lateness, persistence, id, response |
| `SubmissionController.grade` | 66 (`:128-193`) | validation, SQL, penalty rule, e-mail, SMS, response |
| `ExerciseController.create` | 55 (`:59-113`) | title validation, **window validation** (4 different rules), scale validation, persistence, id, response, log |
| `ExerciseController.start` | 38 (`:115-152`) | validation, existence, **timer policy**, response |
| `GradeReport.build` | 72 (`:27-98`) | query + 2 joins, status rules, **time used**, penalty copy, average |

* **Why:** each new rule was added to the method that happened to be at hand, so the methods grew instead of the class count.
* **Impact:** the submission path is now 59 lines with three different time rules (deadline, countdown, duplicate check); it is the hardest method to reason about in the project.
* **How to improve:** extract the window into a value with its own decision (`window.closesAt()`, `window.isLate()`), and extract the timer start into a service; the controller then only validates and maps.

* **Exam angle:** "Which C3 method has the most responsibilities, and which one should have received the new rule?"

#### 1.3 Explicit side effects (effets de bord explicites)

* **Status:** Does not conform — **Score 1** (1 → 1).
* **What the course asks:** separate what computes from what acts; pure functions; handle partial failure deliberately.
* **What this commit does:** C3 adds a **write with a domain meaning** — starting the countdown inserts a row (`ExerciseController.java:138-139`) — and a **read with a domain meaning** — the submission check reads it (`:66-67`). The insertion happens inside a method named `start`, whose name does announce it, but the *policy* ("start once, never restart") is expressed by a check-then-insert whose failure mode is an HTTP 500 (C3-F09). The pure part (is the window still open?) is inseparable from the SQL.
* **Why:** a side effect whose **semantics** matter (this row is the student's timer) is written as a plain `INSERT` with no transaction and no conflict handling.
* **Concrete consequence:** a duplicate `start` caused by a double click is a server error rather than the documented 200.
* **How to improve:** make the timer start an explicit, idempotent operation:

```java
// Before — check then insert, no conflict handling
List<Map<String, Object>> started = jdbcTemplate.queryForList("SELECT started_at FROM exercise_start …");
if (started.isEmpty()) { jdbcTemplate.update("INSERT INTO exercise_start …"); status = 201; }

// After — idempotent, named, transactional
Instant startedAt = timerService.startOnce(exerciseId, studentId);   // INSERT … ON CONFLICT DO NOTHING + SELECT
```

* **Exam angle:** "Which C3 operation is idempotent in the code, and which one only looks idempotent?"

#### 1.4 Immutability and explicit types (immutabilité et types explicites)

* **Status:** Does not conform — **Score 1** (1 → 1).
* **What the course asks:** immutable values, explicit types, records instead of `Map<String, Object>`, explicit absence.
* **What this commit does:** the new window is two nullable fields (`Exercise.java:12-13`), the "timed" decision is a null test repeated in three classes, and the opening instant travels as a `Map` value (`row.get("started_at")`, `GradeReport.java:65`, `SubmissionController.java:72`).
* **Why:** the feature needed a **type** — a window — and got two nullable columns instead; absence is still expressed by `null`.
* **Impact:** every new reader of `exercise_start` must know that `started_at` is a `Timestamp` and that the key is `(exercise_id, student_id)`.
* **How to improve:**

```java
// Before — the protocol is spread over the classes
Integer duration = (Integer) exercises.get(0).get("duration_minutes");
Timestamp startedAt = ((Timestamp) starts.get(0).get("started_at")).toLocalDateTime();

// After — one explicit, immutable value
public record ExerciseStart(long exerciseId, long studentId, Instant startedAt) { }
public sealed interface SubmissionWindow permits FixedDeadline, TimeLimit { … }
```

* **Exam angle:** "How would you represent 'timed **and** with a deadline' with one type instead of two nullable columns?"

#### 1.5 Error handling (gestion des erreurs)

* **Status:** Partly — **Score 2** (1 → 2). **Progress.**
* **What the course asks:** catch specific errors; no `null` for absence; expected business errors vs technical failures; truthful messages.
* **What this commit does:** the **new** errors are the best in the project: 422 with an actionable message when the countdown was not started (`:69-70`), 422 with the start instant when it expired (`:74-75`), 400 with a clear reason for each invalid window (`:66`, `:73`, `:76`, `:83`, `:91`), 400 "Cet exercice n'est pas minuté" (`:127`), 404 for an unknown student (`:130`). The **inherited** errors remain: `catch (Exception)` (C3-F07), `return null` (`GradeReport.java:30`), unchecked casts (`:63`, `:116`), the unguarded e-mail (`:178`), and the missing migration (C3-F02).
* **Why:** the new code validates at the boundary and answers with precise statuses, which is what the course asks for; the old code was never revisited.
* **Impact:** a student now gets an actionable message for the timed cases, while a broken deployment still produces a 500 with no diagnosis.
* **How to improve:** keep the new messages (they are good), and apply the same discipline to the inherited cases: catch `DateTimeParseException`, replace `return null` with `Optional`, and fail fast at startup if the schema does not match the code.

* **Exam angle:** "Give the two best error messages of Kilasy at C3 and the two worst, with their locations."

#### 1.6 Duplication (duplication)

* **Status:** Does not conform — **Score 0** (0 → 0).
* **What the course asks:** one authoritative implementation per rule; a confirmed business rule is never copied; the rule of three applies to look-alike code.
* **What this commit does:** the C1 penalty copies (four) and the C2 rendering copies (two) are untouched; C3 adds two new duplications: the window rules in three classes (C3-F01) and the row mapping in two methods (C3-F13).
* **Why:** the pattern is now visible in three consecutive commits: each new rule is inserted where it is needed instead of being extracted once.
* **Impact:** the rule of three now genuinely applies to the row mapping (two copies today, the third tomorrow); the window rules are already past three.
* **How to improve:** extract the window once (`SubmissionWindow`, `TimedExerciseService`) and the mapping once (`RowMapper<Exercise>`).

* **Exam angle:** "C3 adds a fourth copy of the penalty rule and a third copy of the window rule. What is the cost, and which one would you extract first?"

#### 1.7 The AI / patch-in-place effect (`effet rustine locale`)

* **Status:** Does not conform — **Score 1** (1 → 1).
* **What the course asks:** judge whether the change is a local patch inserted next to existing code rather than a change that respects one source of truth.
* **What this commit does:** C3 is the same effect at a larger scale. The diff shows the signature of the effect: a **nullable column added next to an existing one** (`deadline` + `duration_minutes`), a **new table next to the existing ones**, the rules inserted into the methods that happened to exist (`submit`, `create`, `build`), and the `SELECT max(id)` pattern copied from the previous code (`:103`). The one thing C3 did *not* do is create a subclass — the "patch" avoided the Liskov trap but not the duplication trap.
* **Why:** the request is a feature; the code is a set of flat CRUD methods; the cheapest way to make the demo work is to insert the rules into the existing methods and to add columns.
* **Impact:** the codebase now has three features (grading + penalty, notifications, timed windows) and zero abstractions; every new feature multiplies the places to look.
* **How to improve:** introduce the concept before the behaviour (`SubmissionWindow` + `TimedExerciseService`), then let the controllers use it — the diff would be about the same size, but the *next* feature would touch one file.

* **Exam angle:** "C3 is 132 lines and adds a table, a column and an endpoint. Why is that not evidence of a well-designed change?"

### 5.2 Chapter 2 — Design

#### 2.1 Dependencies, cohesion, coupling, Law of Demeter

| Item | Status | Score (C2 → C3) | What the course asks | What this commit does | Why | Impact | How to improve | Exam angle |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Dependencies (dépendances)** | Does not conform | **1** (2 → 1). **Regression.** | A depends on B when a change in B can force a change in A; hidden dependencies are the most dangerous. | Visible: the same `JdbcTemplate` / `JavaMailSender` dependencies. Hidden and now numerous: `duration_minutes`, `exercise_start`, `started_at`, the null protocol, `rs.wasNull()`, PostgreSQL's NULL ordering, and the fact that `CREATE TABLE IF NOT EXISTS` never alters a table (C3-F02). | Every new feature added two more raw schema names shared by three classes. | The deployment broke because of a hidden dependency (the schema) that no code checked. | One repository per table and one domain type for the window. | "Name two hidden dependencies that C3 introduces, and say what breaks when each is broken." |
| **Cohesion (cohésion)** | Does not conform | **1** (2 → 1). **Regression.** | One class = one reason to change; the class serves one actor. | `ExerciseController` now lists, reads, creates (with four window validation rules) and **starts the timer** (38 lines): it serves the teacher (creation) and the student (timer) with one class of 153 lines. `SubmissionController.submit` serves the student's timer and the teacher's lateness. | The new reasons were added to the existing classes instead of creating their own. | A teacher changing the creation rules and a student changing the timer rules both edit the same class. | `ExerciseController` (CRUD), `TimedExerciseController` or a `TimerService` (timer), `SubmissionController` (submission). | "Which two actors now share `ExerciseController`, and what would you split it into?" |
| **Coupling (couplage)** | Does not conform | **2** (2 → 2) | Classify each pair on the scale simple data → structure → control → internal knowledge. | No **control** coupling (no flag) and no inheritance. But `ExerciseController ↔ SubmissionController` are coupled through the `exercise_start` table (**internal knowledge**: one writes it, the other reads it, both know its columns), and the clients are coupled to the **structure** of a whole row (`SELECT *` + casts). | The timer has no object to depend on; the table plays the role of a hidden shared contract. | Changing the timer storage (for instance a `started_at` + `expires_at` pair) touches both controllers. | Introduce `TimerService`/`SubmissionWindow` so the two controllers depend on behaviour, not on a table. | "Classify the coupling between `ExerciseController.start` and `SubmissionController.submit`." |
| **Law of Demeter (loi de Déméter)** | Conforms (by absence) | **4** (4 → 4) | Do not traverse chains of business objects. | Still no object chain: the new code reads `row.get("duration_minutes")` and `row.get("started_at")` from maps. | Map access is not object navigation. | None directly. | Keep it that way when records are introduced. | "Does C3 introduce a Demeter violation? Explain your answer." |

#### 2.2 SOLID — single responsibility, open/closed, Liskov

| Item | Status | Score (C2 → C3) | What the course asks | What this commit does | Why | Impact | How to improve | Exam angle |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Single responsibility (responsabilité unique)** | Does not conform | **1** (1 → 1) | A module answers to one actor. | `submit` answers to the student (timer) *and* to the teacher (lateness) *and* to the platform (persistence); `create` answers to the teacher (window rules) *and* to the platform; `start` answers to the student. | The new responsibilities were given to existing methods rather than to modules of their own. | The same method now encodes three time rules; the class count did not change. | `SubmissionWindow` (value), `TimerService` (timer), `GradingService` (grade), controllers for transport. | "How many actors does `ExerciseController` serve at C3, and what are the four reasons to change of `create`?" |
| **Open/closed (ouvert/fermé)** | Does not conform | **1** (1 → 1) | Be open along the axes of change that have actually been observed. | Two axes are now observed — **notification channels** (e-mail, SMS) and **exercise windows** (deadline, duration, both) — and the code is closed to modification on both: a new channel is a new block in `grade()`, a new window is a new column plus edits in three classes. | The second and third occurrences of each axis produced copies, not seams. | Every further variation is a copy-paste; the copies are the reason the project has no test and no abstraction. | One port per observed axis (`GradeNotifier`, `SubmissionWindow`). | "Two axes of variation have now been observed in Kilasy. Is the code open along either?" |
| **Liskov (substitution de Liskov)** | Not applicable | **4** (4 → 4) | Subtypes must honour the parent's promises. | Still no inheritance at C3: the timed exercise is **not** a subclass of `Exercise` [Verified]. | The author avoided the classic trap. | None — this is a genuine success of C3. | Keep composition when the window is modelled. | "C3 could have introduced `TimedExercise extends Exercise`. Why would that have violated Liskov, and what did the author do instead?" |

#### 2.3 Interface segregation, dependency inversion, critical view of SOLID

| Item | Status | Score (C2 → C3) | What the course asks | What this commit does | Why | Impact | How to improve | Exam angle |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Interface segregation (ségrégation des interfaces)** | Does not conform | **2** (2 → 2) | A client must not depend on methods it does not use. | Still no interface. Clients depend on the whole `JdbcTemplate` façade and on `JavaMailSender`; the new "timer" has no contract either, so the two controllers share a table instead of a small interface. | Segregation requires an interface to exist. | The timer cannot be replaced or tested in isolation; it cannot be faked. | `TimerService` (one method: `startOnce`) and `SubmissionWindow` (two methods). | "Which methods would a `TimerService` need, and which would it not need?" |
| **Dependency inversion (inversion des dépendances)** | Does not conform | **1** (1 → 1) | The business defines the abstraction; the technical detail implements it; injection ≠ inversion. | The timer rule is written in the controller against `JdbcTemplate`; the notification is written against `JavaMailSender` and `System.out`. The business owns no abstraction at all. | The technical details (table columns, SMTP, console) are used directly by the business code. | Changing the storage or the provider always touches the business method. | `SubmissionWindow`/`TimerService` (business), JDBC and provider classes (technical details). | "Kilasy receives `JavaMailSender` by injection: why is that not inversion? What would inversion look like for the timer?" |
| **Critical view of SOLID** | Partly | **3** (3 → 3) | SOLID can produce excess abstraction; avoid both extremes. | C3 adds no abstraction (nothing excessive) and again nothing on the two observed axes. | The missing abstraction is exactly the one the third observation justifies. | The team is now three features deep with zero seams and a broken migration path. | Exactly **two** abstractions (`SubmissionWindow` + `TimerService`, and `GradeNotifier` from C2). | "Which abstractions would be excessive in Kilasy at C3, and which are now clearly justified?" |

#### 2.4 Composition over inheritance, language transposition, design grid, proportion

| Item | Status | Score (C2 → C3) | What the course asks | What this commit does | Why | Impact | How to improve | Exam angle |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Composition over inheritance (composition plutôt qu'héritage)** | Conforms | **4** (4 → 4). **Unchanged.** | Prefer composition; model variants as collaborating objects. | C3 introduced **no inheritance** (no `TimedExercise extends Exercise`) — a real success — so nothing violates the principle. What it did *not* do is use composition to model the variants: they are encoded in **two nullable columns** instead of a composed `SubmissionWindow`. | The course's own example is this case ("an exercise that is both timed and subject to a deadline"): composition was available and was not used — the cost is recorded on the *duplication*, *types* and *open/closed* rows (C3-F01, C3-F03, C3-F06), not on this row. | The three variants are encoded in a null protocol instead of in types; the "both" case needs two independent mechanisms (C3-F06). | `sealed interface SubmissionWindow permits FixedDeadline, TimeLimit` + a composed case. | "C3 could have used inheritance or composition for the timed exercise. Which did it use, and which one should it have used?" |
| **Language transposition** | Not applicable | n/a | Apply the Java idioms of the course. | Java 21 offers sealed interfaces and records, which fit the window model exactly; `Clock` for testable time. | — | — | — | "Which Java 17+ feature would you use to model the exercise window, and why?" |
| **Eight-question design grid** | Partly | **2.3** (2.5 → 2.3) | Answer the eight questions honestly. | See 5.4. | Cohesion and dependencies fall; Demeter, substitution and proportion hold. | — | — | — | "Using the eight-question grid, where does C3 stand compared with C2?" |
| **Proportion (proportion)** | Partly | **3** (3 → 3) | Every abstraction must answer a real need; avoid both extremes. | Still no abstraction: nothing excessive, but now three observed axes (channels, penalty policy, windows) with no seam. | Kilasy is on the "too little" side for the axes it has already met. | A student "fixing" C3 with a `TimerService` + `TimerServiceImpl` + `WindowStrategy` + `WindowFactory` would be over-engineering. | One sealed interface and one small service; nothing else. | "Which abstractions would be excessive if you refactored C3?" |

### 5.3 CUPID per letter

| Letter | C2 | C3 | Justification at C3 |
| --- | --- | --- | --- |
| **C** — Composable (composable) | 1 | **1** | The timer is not composable: it cannot be added, removed or replaced without editing three controllers and the schema. |
| **U** — Unix philosophy (philosophie Unix) | 1 | **1** | The window rules are duplicated instead of reused; the row mapping is duplicated too. |
| **P** — Predictable (prévisible) | 1 | **1** | The same submission is reported as "not late" for an exercise with no deadline, and "time used" can be 0 for a real attempt; a deployment can be broken without any warning. |
| **I** — Idiomatic (idiomatique) | 3 | **3** | Ordinary Java/Spring, with correct JDBC handling of the nullable column (`rs.wasNull()`); still maps, casts and console output. |
| **D** — Domain-based (orienté domaine) | 1 | **1** | The domain concepts of C3 — window, opening instant, elapsed time — exist only as column names and as arithmetic inside transport code. |
| **Average | **1.4** | **1.4** | Unchanged: the feature grew the vocabulary of the *database*, not of the *domain*. |

### 5.4 Eight-question design grid, proportion, and what is sound

**Eight-question grid at C3** (0–5 each; average = **2.3**):

| Question | Score | Answer at C3 |
| --- | --- | --- |
| Cohesion | 1 | `ExerciseController` serves both the teacher's creation rules and the student's timer. |
| Coupling | 2 | Internal-knowledge coupling through `exercise_start`; no control coupling, no inheritance. |
| Law of Demeter | 4 | No object chains. |
| Open/closed | 1 | Two axes observed (channels, windows), neither open. |
| Substitution (Liskov) | 4 | No inheritance; the trap was avoided. |
| Interfaces | 2 | Still none; the timer has no contract. |
| Dependencies | 1 | The schema, the null protocol and the JDBC details are all hidden dependencies — and one of them broke the deployment. |
| Proportion | 3 | No excess abstraction; three missing ones on observed axes. |
| **Average** | **2.3** | |

**Proportion:** C3 stays at **3/5**. Nothing is excessive; the missing abstractions are exactly the ones the three observed axes justify (`GradingService`/`Grades`, `GradeNotifier`, `SubmissionWindow` + `TimerService`).

**What is sound at C3** (the course warns against both extremes, so say it):

* **No inheritance was introduced for the timed exercise** — the most common mistake in this situation (`TimedExercise extends Exercise` overriding `getDeadline()` to throw) was avoided **[Verified]**.
* **The new user-facing errors are excellent**: 422 with an actionable message ("démarrez-le avec POST /exercises/{id}/start"), 422 with the start instant when the time is up, and precise 400s for every invalid window **[Verified at C3]**.
* **The countdown cannot be restarted**: the second `POST /exercises/{id}/start` returns the original instants **[Verified at C3]** — the timer is not a resource the student can refresh.
* **The nullable column is handled correctly in JDBC**: `rs.getInt(...)` + `rs.wasNull()` (`ExerciseController.java:33-34`, `49-50`) — the idiomatic way to read a nullable `INT` into an `Integer`.
* **The schema is still idempotent for creation** and the demo data is untouched, so a fresh environment still works with `docker compose up -d` **[Verified at C3]**.
* **The C1 penalty still works when a deadline and a duration coexist** (14.4 for a late submission) **[Verified at C3]** — the feature did not silently break the previous one.
* **The change is honest about what it does not do**: the comment "simulated: the provider is not chosen yet" (inherited from C2) and the TODO about the logged-in teacher (`ExerciseController.java:93`) tell the truth about the state of the application.
* **The new endpoint is documented** in the README (`README.md:38`), so the API reference does not drift.

---

## 6. Progress dashboard

### 6.1 Section by section (previous commit = C2 `567dc56`)

| Course section | C2 | C3 | Δ | Reason |
| --- | --- | --- | --- | --- |
| 1.0 Readable (lisible) | 2 | **2** | 0 | Unchanged: each new method is clear, but the feature has no single home. |
| 1.0 Maintainable (maintenable) | 1 | **1** | 0 | Unchanged: 132 lines over 7 files; the new rule has three code sites and no migration. |
| 1.0 Testable (testable) | 1 | **1** | 0 | Unchanged: the countdown rules are the most testable in principle and the least testable in practice. |
| 1.1 Naming (nommage) | 2 | **2** | 0 | Unchanged: the new concepts are named after their storage (`durationMinutes`, `startedAt`). |
| 1.2 Focused functions (fonctions ciblées) | 2 | **1** | **−1** | Regression: `submit` 59 lines, `create` 55, `start` 38, `build` 72 — four long mixed methods. |
| 1.3 Explicit side effects (effets de bord) | 1 | **1** | 0 | Unchanged: the timer's write is named (`start`) but its idempotence is only apparent (C3-F09). |
| 1.4 Immutability & explicit types | 1 | **1** | 0 | Unchanged: two nullable columns instead of one window type. |
| 1.5 Error handling (gestion des erreurs) | 1 | **2** | **+1** | **Progress:** the new 422/400/404 messages are explicit, actionable and truthful. |
| 1.6 Duplication (duplication) | 0 | **0** | 0 | Unchanged: the penalty and rendering copies remain, and the window rules are copied three times. |
| 1.7 AI / patch-in-place effect | 1 | **1** | 0 | Unchanged: the same effect at a larger scale — a column next to a column, rules inserted in existing methods. |
| 2.1 Dependencies (dépendances) | 2 | **1** | **−1** | Regression: `duration_minutes`, `exercise_start`, `started_at`, the null protocol, `rs.wasNull()` — and the deployment broke because of them. |
| 2.1 Cohesion (cohésion) | 2 | **1** | **−1** | Regression: `ExerciseController` now serves the teacher (creation) and the student (timer). |
| 2.1 Coupling (couplage) | 2 | **2** | 0 | Unchanged: internal-knowledge coupling through the `exercise_start` table; no control coupling. |
| 2.1 Law of Demeter | 4 | **4** | 0 | Unchanged: no object chain. |
| 2.2 Single responsibility | 1 | **1** | 0 | Unchanged: the new reasons were added to the existing methods. |
| 2.2 Open/closed | 1 | **1** | 0 | Unchanged: a second window axis is now observed and is not open either. |
| 2.2 Liskov | 4 | **4** | 0 | Unchanged: no inheritance; the `TimedExercise` trap was avoided. |
| 2.3 Interface segregation | 2 | **2** | 0 | Unchanged: still no interface; the timer shares a table instead. |
| 2.3 Dependency inversion | 1 | **1** | 0 | Unchanged: the business owns no abstraction for either channel or window. |
| 2.3 Critical view of SOLID | 3 | **3** | 0 | Unchanged: nothing excessive; three missing seams on observed axes. |
| 2.3 CUPID (average of 5 letters) | 1.4 | **1.4** | 0 | Unchanged: the vocabulary of the database grew, not the vocabulary of the domain. |
| 2.4 Composition over inheritance | 4 | **4** | 0 | Unchanged: no inheritance was introduced; the variants are encoded in columns — a composition opportunity missed (C3-F01), but no violation of the principle itself. |
| 2.4 Eight-question design grid | 2.5 | **2.3** | **−0.2** | Regression on cohesion and dependencies, mirrored from the matrix. |
| 2.4 Proportion (proportion) | 3 | **3** | 0 | Unchanged: nothing excessive; three missing abstractions on observed axes. |

### 6.2 Totals

| Scope | C2 | C3 | Δ |
| --- | --- | --- | --- |
| Chapter 1 average (10 rows) | 1.20 | **1.20** | **0.00** |
| Chapter 2 average (14 rows) | 2.35 | **2.19** | **−0.16** |
| **Overall (24 rows)** | **1.87** | **1.78** | **−0.09** |

### 6.3 Narrative: what got better, what got worse, and why

**Better.** The *user experience* of the new feature is good: precise 422 and 400 messages, a timer that cannot be restarted, and a penalty that still applies when a deadline coexists with a duration. The error-handling row is the only one that improves (+1), and it improves because the new code validates at the boundary and answers with truthful, actionable messages — exactly what the course asks for. C3 also avoids the inheritance trap.

**Worse.** The *design* goes backwards on the rows that measure structure: dependencies (2 → 1) and cohesion (2 → 1) fall, because the window rules and the timer start were added to two existing controllers, and the schema now has two more names shared across the application. And there is a **new, concrete failure**: a deployment that already runs C2 breaks at runtime (C3-F02), because the schema script creates but never evolves.

**Unchanged, but for a different reason.** Composition stays at 4/5: C3 introduced no inheritance at all, so the principle itself is not violated. The cost of the missed *opportunity* — encoding the three window variants in two nullable columns instead of a composed `SubmissionWindow` — is counted on the duplication, types and open/closed rows and in the findings (C3-F01, C3-F03, C3-F06), not here.

**Why the evolution looks like this.** C3 is the third feature added to the same three files. Each feature was implemented the same way — find the method that must change, insert the rule, add a column — because that is the only way the current structure allows. The result is a codebase where the *rules* live in the transport layer and the *shape* of the rules live in the schema, so the two are never checked against each other. The migration failure is the clearest symptom: the schema is an artefact of the code, and nobody wrote the step that turns an old schema into a new one.

### 6.4 Change-impact simulation (hypothetical changes at C3)

| Hypothetical change | Exact files and methods that must change | Cost | Why |
| --- | --- | --- | --- |
| Rename the `raw_points` column | `schema.sql:47`; `SubmissionController.grade` (`:135-139`, `:149-150`), `.get` (`:95-97`, `:114-115`); `GradeReport.build` (`:34-39`, `:72-73`); `CsvExport.export` (`:24-28`, `:35-36`); `data.sql:21-36` | **High** | Unchanged: a hidden dependency in three classes. |
| Change the text of the grade email | `SubmissionController.grade` (`:167-177`) | **Medium** | One copy of the text, inside the 66-line method. |
| Add a WhatsApp channel | `SubmissionController.grade` (a third block after `:183`), possibly the grading query projection (`:136`), plus credentials | **High** | No channel port (C2-F01). |
| Change the SMS provider | `SubmissionController.grade` (`:181-183`) plus a new client class | **High** | The provider *is* the grading code. |
| Change the penalty rule (percentage or cap) | `SubmissionController.grade` (`:157-160`), `.get` (`:117-120`), `GradeReport.build` (`:74-77`), `CsvExport.export` (`:40-42`) | **High** | Four copies, two spellings of the cap, three roundings. |
| Add a PDF export for the registrar | A new exporter **plus** a fifth copy of the conversion and penalty, plus a PDF library | **High** | The rule is still duplicated. |
| Add another kind of exercise window (attempt limit, opening date, duration in hours…) | `schema.sql:19-37` (+ a **migration**), `ExerciseController.create` (`:65-92`), `.list`/`.get` (`:25-52`), `.start` (`:115-152`), `SubmissionController.submit` (`:61-78`), `GradeReport.build` (`:49-51`, `:64-67`), `CsvExport.export` (`:37-43`) | **High** | The window is a null protocol spread over five files; the schema change alone breaks existing deployments. |
| Test the grading rule without a database or mail server | Impossible without a refactor; the timer rules are equally untestable (they need a database and a controllable clock); `pom.xml` has no test dependency | **High** | No seam anywhere; three features, no test. |

---

## 7. Improvement plan

Ordered by **cost of change** (what makes the next change cheaper), not by effort. C3's plan starts with the two items that are *cheap* and *protect the production system* (the migration and the "not late" lie), then the structural extraction of the window, then the C1/C2 extractions that are still pending.

### 7.1 Quick wins (low cost, immediate benefit)

| # | Change | Principle served | Benefit | Risk | Order |
| --- | --- | --- | --- | --- | --- |
| Q1 | Ship a real migration: `ALTER TABLE exercise ADD COLUMN IF NOT EXISTS duration_minutes INT;` and `ALTER TABLE exercise ALTER COLUMN deadline DROP NOT NULL;` (Flyway/Liquibase, or an explicit script run before the app) | 1.5 errors, 2.1 dependencies | Existing deployments keep working (C3-F02) | Low | 1 (do this before anything else) |
| Q2 | Make the export and the transcript say "no deadline" instead of "not late": `en_retard` becomes `n/a` (or empty) when `deadline IS NULL` (`CsvExport.java:26`, `:54`; `GradeReport.java:63`) | 1.5 truthful messages | The registrar is no longer told a verdict that does not exist | Low | 2 |
| Q3 | Report the **window** in the transcript and in the export (`window: "deadline" | "time limit" | "deadline + time limit"`) | 1.1 naming, 1.5 errors | The three variants become visible instead of implicit | Low | 3 |
| Q4 | Rename `timeUsedMinutes` to what it measures (`elapsedSinceStartSeconds`) and store seconds | 1.1 naming, 1.4 types | 0 minutes for a fast answer disappears | Low | 4 |
| Q5 | Make `POST /exercises/{id}/start` idempotent with `INSERT … ON CONFLICT DO NOTHING` + `SELECT`, and always answer 200 with an `alreadyStarted` flag | 1.5 errors, 2.4 predictability | No more 500 on a double click (C3-F09, C3-F14) | Low | 5 |
| Q6 | Use `INSERT … RETURNING id` in `ExerciseController.create` and `SubmissionController.submit` | 2.1 coupling | Correct ids under concurrency | Low | 6 |

### 7.2 Structural changes (medium cost)

| # | Change | Principle served | Benefit | Risk | Order |
| --- | --- | --- | --- | --- | --- |
| S1 | Introduce the **window** as an explicit value (`SubmissionWindow` with `FixedDeadline` and `TimeLimit`), read it in one place, and give it the decisions: `closesAt()`, `isLate(submittedAt)`, `isOpen(now)` | 2.4 composition, 1.4 types, 1.2 focused functions, 1.6 duplication | The three variants become types; the rules have one home; a new variant is a new class | Medium: touches the three classes that currently interpret the columns | 7 (highest value) |
| S2 | Extract the timer into a `TimerService` (`startOnce(exerciseId, studentId)`) used by `ExerciseController.start` and `SubmissionController.submit` | 2.2 SRP, 2.3 DIP, 2.1 cohesion | The timer becomes testable with a fake `Clock`; the two controllers stop sharing a table | Medium | 8 (right after S1, which defines the window) |
| S3 | Extract the **grade calculation** into a pure `GradingService` + `Grades`/`Grade` record (the C1 plan) and make the four copies call it | 1.2, 1.3, 1.6, 2.2 SRP | One penalty rule, one rounding, unit-testable | Medium | 9 |
| S4 | Introduce the `GradeNotifier` port with `EmailGradeNotifier` and `SmsGradeNotifier` (the C2 plan) | 2.3 DIP, 2.2 open/closed | Channels become replaceable; the provider criterion becomes satisfiable | Medium | 10 |
| S5 | Move the SQL into `SubmissionRepository` / `ExerciseRepository` / `TimerRepository` and map rows to records; extract the duplicated `RowMapper<Exercise>` (C3-F13) | 2.1 dependencies, 1.4 types, 1.6 duplication | The schema knowledge is concentrated in one class per table | Medium | 11 |

Target sketch for S1 + S2:

```java
// The business owns the concept; the technical details (JDBC, clock) implement it.
public sealed interface SubmissionWindow permits FixedDeadline, TimeLimit {
    Instant closesAt(Instant openedAt);
    boolean isLate(Instant submittedAt);
}
public record FixedDeadline(LocalDate deadline) implements SubmissionWindow { … }
public record TimeLimit(Duration duration) implements SubmissionWindow { … }

// An exercise may have one window or several (a deadline AND a time limit):
public record Exercise(long id, String title, BigDecimal maxPoints, List<SubmissionWindow> windows) { }

@Component
class TimerService {
    private final Clock clock;
    private final TimerRepository timers;

    Instant startOnce(long exerciseId, long studentId) { … }   // idempotent
    Optional<Instant> startedAt(long exerciseId, long studentId) { … }
}
```

### 7.3 Design changes (higher cost)

| # | Change | Principle served | Benefit | Risk | Order |
| --- | --- | --- | --- | --- | --- |
| D1 | Make the window composition explicit: an exercise **has** a list of constraints (a deadline, a time limit), and the rules that combine them live in one place | 2.4 composition, 2.2 open/closed | The "both" case stops being two independent mechanisms (C3-F06) | Medium-high | 12 |
| D2 | Move the orchestration into application services (`GradingService.gradeSubmission`, `SubmissionService.submit`), leaving the controllers for transport only | 2.2 SRP, 1.2 focused functions | The controllers become thin; the rules become testable | Medium | 13 |
| D3 | Make the notification outcome explicit in the API response and independent per channel | 1.3 partial failure | The teacher sees what happened; a mail outage no longer hides the SMS | Medium | 14 |
| D4 | Introduce authentication and take the student identity from the principal (never from the body) | 1.5 errors, security | The timer of a student can no longer be started by someone else (C3-F10) | High (infrastructure) | 15 |

### 7.4 What the "clean" end state looks like, and how far C3 is from it

The clean end state at C3 is: **one** `SubmissionWindow` value that answers "when does this exercise close and is this submission late?"; **one** `TimerService` that owns the opening instant; **one** `GradingService` that owns the penalty and the rounding; **one** `GradeNotifier` per channel; and controllers that only validate and map. C3 is **closest** to that end state on one point (it avoided the inheritance trap) and **furthest** on another (the window is a null protocol in five files). The distance is not uniform, which is why the plan starts with the migration and the "not late" lie (production risks), then the window extraction (the feature of this commit), then the two extractions inherited from C1 and C2.

### 7.5 Warning: what would be over-engineering here

Do **not** introduce at C3:

* `ExerciseService`/`ExerciseServiceImpl`, `TimerService`/`TimerServiceImpl`, `WindowStrategy` + `WindowStrategyFactory`: one implementation per concept is enough; a factory for two window variants is ceremony.
* A generic `WindowRule` chain, a rule engine, or an event bus for "the window was opened": a sealed interface with two implementations covers the observed variants.
* A `Clock` abstraction with three implementations: injecting `java.time.Clock` (JDK) is enough — that is precisely what the JDK offers for testable time.
* An `ExerciseWindow` entity in the database with its own table plus a join table, before the columns themselves are consistent: the current problem is not the storage, it is that the rules have no home.
* A `NotificationFactory`, a `MessageFormatter` hierarchy or an i18n framework for two channels and two messages.

---

## 8. Exam preparation

Answers are given **for C3** (code as of `98f4f92`).

### 8.1 The thirteen course questions

**Q1. Name a Kilasy dependency the compiler cannot detect, and say what happens if it is broken.**
*Model answer:* the **hidden dependency** (`dépendance cachée`) on the database schema. At C3 it has three members: the column names (`raw_points`, `max_points`, `deadline`, `submitted_at`, `duration_minutes`, `started_at`), the table `exercise_start`, and the **null protocol** that says "a null deadline and a null duration mean 'no window'". *What happens if it is broken:* (a) renaming a column breaks three classes at runtime (HTTP 500, `BadSqlGrammarException`); (b) the missing migration makes a deployed C2 database fail on `/exercises`, `/exercises/{id}` and `/students/{id}/transcript` with `The column name duration_minutes was not found in this ResultSet` **[Verified at C3]**; (c) misreading the null protocol makes the application report "not late" for an exercise that has no deadline **[Verified at C3]**.

**Q2. How many reasons to change does the grading method have? Name them.**
*Model answer:* **five** at C3, in `SubmissionController.grade` (`:128-193`): (1) the grading input contract and validation (`:129-132`, `:145-147`); (2) persistence and schema (`:135-139`, `:149-150`); (3) the penalty and conversion policy (`:156-161`); (4) the notification content and channel — e-mail `:163-179`, SMS `:181-183`; (5) the HTTP response contract (`:185-191`). *Extra:* C3 did not touch this method at all; the *new* rules went into `submit`, `create` and `start`, which have their own lists (3, 4 and 3 reasons respectively).

**Q3. A boolean `sendEmail`-style flag passed to a grading method: which kind of coupling, and why is it a problem? (If no such flag exists here, say so and give the closest example.)**
*Model answer:* no such flag exists at C3. The closest example is the opposite: the notification is always performed, hard-coded twice in `grade` (`:163-179` and `:181-183`), and the timer is always enforced when `duration_minutes` is not null (`SubmissionController.java:65-77`). *Justification:* a boolean flag switches between two substantially different behaviours and therefore creates **control coupling** (`couplage de contrôle`), the strongest kind after internal knowledge: the callee must know a decision that belongs to the caller, and every new value multiplies the paths to test. The course's alternative is two explicitly named methods — or two implementations of a `GradeNotifier` port. *Note for the examiner:* C3 shows the *opposite* risk: because there is no flag, there is no way to turn the timer off, which is why the rule had to be expressed as a null test in three places.

**Q4. Does a chain such as `exercise.getTeacher().getDepartment().getName()` respect the Law of Demeter? (Then say whether this commit has comparable chains.)**
*Model answer:* no; the Law of Demeter (`loi de Déméter`) forbids navigating through other objects' internals — you must ask the responsible object for what you need. *At C3:* there is still no comparable chain, because Kilasy has no domain objects: the closest thing is `row.get("duration_minutes")` (`ExerciseController.java:125`, `SubmissionController.java:63`) and `((Timestamp) row.get("started_at")).toLocalDateTime()` (`SubmissionController.java:72`), which is map access, not object navigation. *Conclusion:* C3 does not violate the Law of Demeter, but only because there is nothing to navigate; the violation will appear as soon as a domain model is introduced carelessly.

**Q5. Name a fourth actor who could ask to change Kilasy and the class it would affect.**
*Model answer:* the **communication** team (e-mail wording, SMS wording and channels: `SubmissionController.java:163-183`) and the **registrar** (`scolarité`: the CSV format, `CsvExport.java:31`, `:45-53`; the transcript, `GradeReport.java:90-96`). A fourth at C3 is the **student**, whose "time limit" and "time used" rules live in `SubmissionController.submit` (`:63-77`) and `GradeReport.build` (`:64-67`); a fifth is the **platform/DBA** (the schema and the migration, `schema.sql:19-37`). *Justification:* the actors already appear in the code — and C3 is a good illustration, because the student's timer rule was implemented inside the teacher's *creation* controller.

**Q6. Should the export be made open to extension now for a possible PDF export? Justify.**
*Model answer:* **no**, not yet, and not as an abstract export framework. *Justification:* the course asks for openness along axes of change that have **already been observed**. At C3 the observed axes are: the grade calculation (three consumers), the notification channels (two), and the exercise windows (three variants). A PDF export is only a hypothesis. The proportionate extractions are `GradingService`/`Grades`, `GradeNotifier`, and `SubmissionWindow` — three small abstractions, each justified by an observed axis. *However:* if the registrar really announces a PDF export, the seam to open is the presentation of one grade row (a shared `GradeRow`/`GradeView`), because the current duplication would otherwise be copied a fifth time.

**Q7. Does the CSV export depend on methods it does not use? Which ones?**
*Model answer:* yes. `CsvExport.export` (`:22-62`) calls only `JdbcTemplate.queryForList` (`:24`), but as a client of the framework it depends on the whole `JdbcTemplate` façade because there is no interface to narrow it. More concretely, the export depends on `s.submitted_at::date` (`:26`), i.e. on PostgreSQL's date cast and the database session time zone, which it does not need — it could compute "late" in Java as the other places do; and on the **null semantics** of `e.deadline`: `submitted_at::date > e.deadline` yields NULL for a timed exercise, and `Boolean.TRUE.equals(null)` turns "unknown" into "non" **[Verified at C3: the export printed `non` for an exercise with no deadline]**.

**Q8. Kilasy receives `JavaMailSender` by Spring injection: why is this not dependency inversion?**
*Model answer:* because **injection is a technique, inversion is a design decision**. `SubmissionController` imports the concrete class `org.springframework.mail.javamail.JavaMailSender` (`:15`) and injects it (`:30`), so the dependency arrow still goes from the business code to the technical detail. *Justification:* dependency inversion requires the **business** to define the abstraction it needs ("tell the student their grade") and the technical detail to implement it; then the arrow across the boundary points **towards** the business. *At C3 the point is sharper still:* the SMS is not even injected — it is a direct `System.out` call (`:182`) inside the business method — and the timer rules read the database directly, so the business depends on two technical details that no signature reveals.

**Q9. In the inversion diagram, who owns `GradeNotifier`: the business or the technical detail? Why does it matter?**
*Model answer:* the **business** owns it: `GradeNotifier` expresses what the domain needs ("notify this student of this grade"), not how (SMTP, an SMS API, a console). *Why it matters:* the owner decides the vocabulary, the contract and the failure semantics. If the technical detail owned it, the abstraction would leak provider details (payloads, credentials, error codes) into the business, and every new channel would force a change in the grading code. *At C3:* the abstraction still does not exist — the two channels are two blocks in `SubmissionController.grade` (`:163-179`, `:181-183`) — so "changing the provider" still means editing the grading method, which is exactly what the client forbade.

**Q10. Give an example where creating an interface would be an excess.**
*Model answer:* `TimerService`/`TimerServiceImpl`, or `WindowStrategy` + `WindowStrategyFactory`, or a `Clock` abstraction with several implementations. *Justification:* a single implementation, no testing need beyond what the JDK already provides (`java.time.Clock` is the JDK's own testable-time seam), and no observed second variant of the "timer" axis — the interface would add a file and an indirection without reducing the cost of any future change. The same applies to `ExerciseService`/`ExerciseServiceImpl`. *Contrast:* `GradeNotifier` and `SubmissionWindow` are **not** excessive: two channels and three window variants are already observed, and they must change independently.

**Q11. Why is inheritance the strongest coupling? Is it present here, and would `TimedExercise extends Exercise` violate Liskov?**
*Model answer:* inheritance couples the subclass to the **implementation** of the parent: the child inherits all its state and behaviour, and the parent can change in ways that silently break the child. *At C3:* there is **no** inheritance [Verified] — and C3 is a success in that respect: the timed exercise was *not* modelled as a subclass. *`TimedExercise extends Exercise` would violate Liskov*, because a timed exercise has **no deadline**: `getDeadline()` would have to return `null` or throw, breaking the parent's promise ("every exercise has a deadline") — an override that does nothing or throws is the red flag. The course's alternative is composition: an exercise **has** a submission window (`FixedDeadline`, `TimeLimit`). The same reasoning applies to a hypothetical `SmsGradeNotifier extends EmailGradeNotifier`: a subclass that cannot send e-mails does not honour the parent's promise.

**Q12. How would you represent an exercise that is both timed and subject to a deadline using composition?**
*Model answer:* the exercise **has** a list of constraints, each a `SubmissionWindow`; the window decides when the submission time ends.

```java
public sealed interface SubmissionWindow permits FixedDeadline, TimeLimit {
    Instant closesAt(Instant openedAt);
    boolean isLate(Instant submittedAt);
}
public record FixedDeadline(LocalDate deadline) implements SubmissionWindow { … }
public record TimeLimit(Duration duration) implements SubmissionWindow { … }

public record Exercise(long id, String title, BigDecimal maxPoints, List<SubmissionWindow> windows) { }
```

*Justification:* an exercise can then have a deadline, a duration or both, without any subclass and without any `null` deadline; a third kind of window is a new implementation of the sealed interface. *At C3 the two nullable columns do the job worse:* the "timed" decision is a null test repeated in three classes (`ExerciseController.java:125`, `SubmissionController.java:63`, `GradeReport.java:49`), and the "both" case needs two independent mechanisms (C3-F06).

**Q13. Reformulate "add WhatsApp sending" so that an AI respects the open/closed principle.**
*Model answer:* "The business already notifies a student of a grade through notification channels (e-mail and SMS). Introduce (or use) a `GradeNotifier` abstraction owned by the business layer, with one method `notifyGrade(Grade, Student)`. Implement it once per channel (`EmailGradeNotifier`, `SmsGradeNotifier`, `WhatsAppGradeNotifier`). The grading code must call the notifiers without knowing the channels; adding a channel means adding one implementation and registering it, and must not modify `GradingService`, `SubmissionController` or the existing notifiers." *Justification:* the reformulation states the axis of change (channels), the owner of the abstraction (the business) and the constraint (no modification of working code) — the three things the vague request leaves out, and which is why C2 adds a third inline block instead of a port.

### 8.2 Further likely questions specific to C3

**Q14. Why does a C3 deployment break on an existing database, and what should have been done?**
*Model answer:* because `schema.sql` only **creates** what is missing (`CREATE TABLE IF NOT EXISTS`, `schema.sql:19-37`) and never **alters** what exists; the new column `duration_minutes` and the removal of `NOT NULL` on `deadline` are therefore never applied to an existing `exercise` table. Verified: with a C2-schema database, the C3 application starts but `/exercises`, `/exercises/{id}` and `/students/{id}/transcript` answer HTTP 500, root cause `The column name duration_minutes was not found in this ResultSet`. *What should have been done:* a migration (`ALTER TABLE exercise ADD COLUMN IF NOT EXISTS duration_minutes INT;`, `ALTER TABLE exercise ALTER COLUMN deadline DROP NOT NULL;`) executed before the new version, ideally managed by Flyway/Liquibase, plus a startup check that the schema matches the code.

**Q15. How would you represent "the exercise is timed" in a type-safe way?**
*Model answer:* with a value object: `SubmissionWindow` (sealed, `FixedDeadline` / `TimeLimit`), where "timed" is expressed by the *type* of the window rather than by `duration != null`. At C3 the same question is answered by a null test in three classes (`ExerciseController.java:125`, `SubmissionController.java:63`, `GradeReport.java:49`), so a fourth place could answer it differently.

**Q16. Why is the countdown not restartable, and is the implementation correct?**
*Model answer:* because `ExerciseController.start` reuses the existing `exercise_start` row when it exists (`:141-144`) and returns the original `startedAt`/`endsAt` with status 200 **[Verified at C3]**. *Is it correct?* The behaviour is right, but the implementation is a check-then-insert, so two simultaneous calls can both insert and the second fails on the primary key with an HTTP 500 (C3-F09). `INSERT … ON CONFLICT DO NOTHING` followed by a `SELECT` would make it genuinely idempotent.

**Q17. What does the transcript show for a timed exercise, and is the information complete?**
*Model answer:* it shows `"durationMinutes":30`, `"startedAt"` is not shown, `"timeUsedMinutes":0` and `"late":false` **[Verified at C3]**. *Is it complete?* No: (a) the time used is elapsed time truncated to whole minutes (a 30-second answer shows 0); (b) "not late" is asserted although the exercise has no deadline; (c) nothing tells the teacher whether the countdown was respected — only that there was no deadline.

**Q18. Why is the penalty still correct for an exercise that has both a deadline and a duration?**
*Model answer:* because the two mechanisms are independent: the countdown is enforced on `duration_minutes` (`SubmissionController.java:65-77`) and the C1 penalty on `deadline` (`:157-160`), and the `late` flag only looks at the deadline (`:154`). Verified: a submission one started day after the deadline of a "deadline + 30 minutes" exercise is graded 14.4 **[Verified at C3]**. *The weakness:* this is true by accident of the layout — no code states the rule "the deadline still applies"; a third window rule would have to be added in both places (C3-F06).

**Q19. Which C3 change is a genuine improvement, and why?**
*Model answer:* the error handling of the new feature. The three new failure situations are answered with explicit statuses and actionable, truthful messages (422 "démarrez-le avec POST /exercises/{id}/start", 422 "Temps écoulé : …", 400 "Cet exercice n'est pas minuté"), and the validation of the window pair is complete (at least one window, parsable deadline, future deadline, positive duration, positive scale) **[Verified at C3]**. This is why the error-handling row of the matrix is the only one that improves at C3 (+1).

**Q20. Why is `catch (Exception)` still a problem at C3, even though the message improved?**
*Model answer:* because the catch covers more than the case it names: a numeric `deadline` (`123`) produces a `ClassCastException` and a malformed date produces a `DateTimeParseException`, and both produce the same message "L'échéance doit être au format AAAA-MM-JJ" **[Verified at C3]**; any other exception raised in that `try` block would be reported as a user error. The course asks to catch what you can handle and to say what really happened.

**Q21. What is the cost of adding a third kind of exercise window at C3?**
*Model answer:* **high**: a new column and a **migration** (`schema.sql:19-37`), the creation validation (`ExerciseController.java:65-92`), the row mapping (`:25-52`), the timer start (`:115-152`), the submission check (`:61-78`), the report (`:49-51`, `:64-67`) and the export (`:37-43`) — at least eight places, plus a deployment risk. With a `SubmissionWindow` type it would be one new class and one line in the mapping.

**Q22. Does C3 respect the Law of Demeter? Does it use composition?**
*Model answer:* it respects the Law of Demeter (no object chains exist at all — the data is in maps) and it does **not** use inheritance; but it also does **not** use composition: the window variants are encoded in two nullable columns instead of a composed `SubmissionWindow`. So C3 avoided the inheritance trap but missed the composition opportunity. The matrix therefore scores composition 4/5 (the principle is not violated) and Liskov "not applicable" at C3, while the missed opportunity is recorded as C3-F01/C3-F03 and on the duplication, types and open/closed rows.

**Q23. Why is `SELECT max(id)` still a problem in a commit that adds a new table?**
*Model answer:* because it is copied: `ExerciseController.create` (`:103`) repeats the pattern already present in `SubmissionController.submit` (`:83`). This is exactly the duplication the course describes — a confirmed pattern copied instead of extracted — and it is also wrong under concurrency: the response can report an id that belongs to another row [Inferred; not reproduced with concurrent requests].

**Q24. What is the "proportion" verdict at C3, and what would be over-engineering?**
*Model answer:* C3 is not over-engineered (3/5) — there is no abstraction at all. The proportionate response to three observed axes is three small abstractions (`Grades`/`GradingService`, `GradeNotifier`, `SubmissionWindow` + `TimerService`); a `WindowStrategyFactory`, a `TimerServiceImpl`, an event bus or a `NotificationFactory` would be excessive.

**Q25. If you had to fix C3 in one commit, what would it contain?**
*Model answer:* one commit that (a) adds the missing migration so existing deployments keep working, (b) introduces `SubmissionWindow` (`FixedDeadline` / `TimeLimit`) and a `TimerService` with an injected `Clock`, and makes `create`, `start`, `submit` and the report use it, (c) makes `start` idempotent with `ON CONFLICT DO NOTHING`, (d) stops asserting "not late" when there is no deadline, and (e) adds JUnit tests for the window (pure, no database) and for the timer (a fake `Clock`). The minimum is (a) and (d) — they are production risks — but (b) is what makes the next window cheap.

### 8.3 What to remember

* C3 is the **biggest** commit (132 lines, 7 files) and adds the **most concepts with the fewest abstractions**: the window rules live in five files (C3-F01).
* The schema script **creates but never evolves**: an existing deployment breaks with `The column name duration_minutes was not found in this ResultSet` **[Verified]** — a migration is mandatory.
* A timed exercise without a deadline is reported as **"not late"** (`non` in the CSV, `late:false` in the transcript) **[Verified]** — a system stating a verdict it does not have.
* The window is **two nullable columns**, not a type; "timed" is a null test repeated in three classes.
* The good news: the countdown **cannot be restarted** (second start → 200 with the original instants) and the new **422/400 messages are the best in the project** — the error-handling row is the only one that improves at C3.
* The C1 penalty still works when a deadline and a duration coexist (14.4) **[Verified]** — but by accident of the layout, not by design.
* `timeUsedMinutes` is **elapsed time truncated to whole minutes** (0 for a 30-second answer) and is computed at read time.
* No inheritance was introduced — `TimedExercise extends Exercise` would have violated Liskov; composition (`SubmissionWindow`) was the right answer and was not used.
* Identity is still not verified: anyone can start the countdown of any student (`studentId` in the body).
* Everything inherited is still there: four copies of the penalty, three roundings (13.8 vs 13,7), a 66-line `grade()` with five reasons to change, maps and casts, `return null`, and **no test at all**.
* Open/closed (ouvert/fermé) is about the **second** occurrence of an axis: by C3, two axes (channels, windows) have been observed twice and **neither** has produced a seam.

<!--APPEND-->
