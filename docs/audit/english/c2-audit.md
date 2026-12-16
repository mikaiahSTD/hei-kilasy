# Audit of commit C2 — SMS notification

> Scope: the repository **as it is at commit C2** (`567dc56`, message `C2`).
> Method: read-only audit; every claim is labelled **[Verified]** (ran it, or traced it to a precise line) or **[Inferred]** (reasoned from reading). No file outside `docs/audit/english/` was modified. The previous commit is C1 (`a498f7f`), audited in [`c1-audit.md`](c1-audit.md).
> Build check at C2: `mvn -B clean package` (run in a worktree at `567dc56`) ended in `BUILD SUCCESS`; Surefire printed `No tests to run` **[Verified]**. Runtime scenarios were run against PostgreSQL 17 and Mailpit started from the project's own `compose.yaml` **[Verified]**.

## Table of contents

- [0. TL;DR](#0-tldr)
- [1. Snapshot](#1-snapshot)
- [2. Acceptance criteria check](#2-acceptance-criteria-check)
- [3. Code inventory and responsibility map](#3-code-inventory-and-responsibility-map)
- [4. Findings register](#4-findings-register)
  - [4.1 Inherited findings (unchanged from C1)](#41-inherited-findings-unchanged-from-c1)
  - [4.2 New findings introduced by C2](#42-new-findings-introduced-by-c2)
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

**Five most important weaknesses of C2**

1. **The second notification channel is bolted into the grading method** (`src/main/java/hei/school/SubmissionController.java:164-166`): three lines of `System.out.println` after the `mailSender.send` call. There is no `GradeNotifier` port, so the request's explicit criterion — *"changing the SMS provider later must not require changing the grading code"* — is **not met**: the provider would have to be changed inside `grade()`.
2. **The criterion "if SMS sending fails, the grade stays published" is not implemented, only accidentally true.** The simulated SMS is a `println`, which cannot realistically fail, so nothing is isolated; and the SMS line sits **after** the email send, so when the mail server is down the request fails with HTTP 500 *before* the SMS is reached — the student then receives neither the email nor the SMS, although the grade is saved **[Verified at runtime]**.
3. **Everything else is inherited unchanged from C1**: the penalty rule is still copied four times with three roundings (grading 13.8 vs CSV 13,7 for 27.5/40 **[Verified]**), `grade()` is still **one** method with five reasons to change (now 65 lines, +4 for the SMS), rows are still `Map<String, Object>` with unchecked casts, `GradeReport.build` still returns `null`, and there is still **no test and no test dependency** in the project.
4. **A personal-data leak is added**: the student's phone number is printed to stdout (`SubmissionController.java:165`) and the email address already was (`SubmissionController.java:162`).
5. **The two channels do not agree on the format of the same value**: the email writes `13.8/20` (`SubmissionController.java:155`) and the SMS writes `13,8/20` (`:166`) — a second, duplicated formatting rule about the same grade.

**The one thing C2 does well**

The **simulated SMS matches the client's requested format exactly** — `[SMS] +261 34 00 000 05 : Votre note pour « Requêtes SQL avec jointures » est disponible : 13,8/20.` — and the student really does receive the email *and* the SMS when the grade is published **[Verified: run at C2; Mailpit inbox plus stdout line]**. The commit is also minimal (4 inserted lines, no new dependency), so it introduces no new build risk.

**Overall verdict**

C2 is a **functional simulation, not a design**. It satisfies the observable demo ("the line appears in the log") and fails the two criteria that carry the design intent ("failure must not break the grade", "changing the provider must not touch the grading code"). The course scores barely move: Chapter 1 falls from 1.40 to **1.20**, Chapter 2 from 2.43 to **2.35**. **Overall score at C2: 1.87 / 5** (C1: 2.00 / 5; initial release: 2.36 / 5).

---

## 1. Snapshot

### 1.1 Commit and change set

| Item | Value |
| --- | --- |
| Commit | `567dc56` — message `C2` **[Verified: `git log`]** |
| Previous commit | `a498f7f` (`C1`) |
| Files changed | `src/main/java/hei/school/SubmissionController.java` (+4 / -0) **[Verified: `git diff --numstat`]** — the **only** file touched |
| Total | 1 file, 4 inserted lines, 0 deleted. No file added or removed, **no test file**, `pom.xml` unchanged |
| Purpose | Add a simulated SMS notification when a teacher publishes a grade |

The complete diff of C2 [Verified: `git diff a498f7f 567dc56`] is:

```java
         mailSender.send(message);
         System.out.println("Email de note envoyé à " + row.get("email"));
 
+        // notify the student by SMS (simulated: the provider is not chosen yet)
+        System.out.println("[SMS] " + row.get("phone") + " : Votre note pour « " + title
+                + " » est disponible : " + String.valueOf(grade).replace('.', ',') + "/20.");
+
         Map<String, Object> result = new HashMap<>();
```

### 1.2 Mechanism of the change request

The client asked: *when a teacher publishes a grade, the student must also receive an SMS at the number on their profile; the provider is undecided, so simulate it with a log line; the email must still be sent; if the SMS sending fails, the grade must stay published; changing the provider later must not require changing the grading code.*

The implementation is a **literal transcription of the demo line**:

1. The phone number is already available: the grading query selects `st.phone` (`SubmissionController.java:120`) — C1 had selected it without using it (C1-F15).
2. After `mailSender.send(message)` (`:161`) and the email log line (`:162`), C2 appends two `System.out.println` statements (`:164-166`) that concatenate the phone number, the exercise title and the grade formatted with a French decimal comma.
3. Nothing else changes: the grade was already committed at `:133-134`, and the response map is unchanged.

Call flow for `PUT /submissions/{id}/grade` at C2:

```
HTTP PUT /submissions/{id}/grade {points, feedback}
  -> SubmissionController.grade(id, body)                  [lines 112-176]
     -> validate payload                                   [113-117]
     -> SELECT s.*, e.*, st.full_name, st.email, st.phone  [119-123]   (DB read)
     -> validate 0 <= points <= max_points                 [129-131]
     -> UPDATE submission SET raw_points, feedback, graded_at [133-134] (DB write)
     -> compute minutesLate / daysLate / penalty / grade    [141-144]   (rule, copied from C1)
     -> build the email and mailSender.send(message)        [146-162]   (SMTP side effect)
     -> System.out.println("[SMS] …")                      [164-166]   (simulated SMS side effect)
     -> build the response map, return 200                 [168-175]
```

Two properties of this flow matter for the exam:

* The SMS is **after** the email, so any failure of the email prevents the SMS (verified: HTTP 500 with the mail server stopped).
* The SMS is **inside** the business method, so the "provider" is not an interchangeable part (verified: the provider would be a new `println`/`HTTP call` written inside `grade()`).

### 1.3 Dependency diagram

Legend: `-->` solid = visible dependency; `-.->` dashed = hidden dependency (`dépendance cachée`: raw SQL column names, JDBC types, ordering assumptions, string formats). Arrows point from dependent to dependency. The **business / technical boundary** is drawn between the HTTP/business code and the technical details.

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
                              :  table/column names (student.phone, submission.raw_points,
                              :  exercise.max_points, exercise.deadline, submission.submitted_at),
                              :  SELECT *, "first row" ordering assumption, JDBC column types,
                              :  PostgreSQL cast submitted_at::date (CsvExport),
                              :  schema.sql column constraints.
                              :
                              :  NEW at C2 - hidden string formats:
                              :  "[SMS] " prefix, the French decimal comma produced by
                              :  String.valueOf(grade).replace('.', ','), the "/20." suffix,
                              :  the email subject "Kilasy : nouvelle note pour " + title.
                              :  These formats are written as literals in the controller and
                              :  are not shared with any other class (no other class needs them
                              :  today, but a third channel would have to guess them).

  ====================== business / technical boundary ======================
  ABOVE: the SMS "channel" is chosen by a comment ("simulated: the provider is
  not chosen yet") but expressed as a technical detail (console output) written
  directly in the business method; the boundary is crossed in the wrong direction.
  BELOW: JdbcTemplate, PostgreSQL, JavaMailSender, Mailpit, Spring MVC, Tomcat.
```

---

## 2. Acceptance criteria check

### 2.1 Criteria table

| # | Criterion from the client request | Verdict | Evidence |
| --- | --- | --- | --- |
| 1 | The student still receives the **email** as before | **Met** | `mailSender.send(message)` is untouched (`SubmissionController.java:161`); at C2 the Mailpit inbox shows the message *"Kilasy : nouvelle note pour Requêtes SQL avec jointures"*, from `notes@kilasy.test` to `emma@etu.kilasy.test` **[Verified: runtime at C2]** |
| 2 | The student also receives the **simulated SMS** in the requested format | **Met** (in the nominal case) | stdout at C2: `[SMS] +261 34 00 000 05 : Votre note pour « Requêtes SQL avec jointures » est disponible : 13,8/20.` **[Verified: runtime at C2]**. The number comes from the profile (`data.sql:10`, `student.phone`), the grade from the same computation as the email |
| 3 | **If the SMS sending fails, the grade stays published** | **Not met** (vacuously true for the simulation, but the requirement is not implemented) | There is no failure mode and no isolation: the SMS is a `println` (`:164-166`), so it cannot fail in practice, and the grade was already written at `:134-135`, which is *why* it stays published. But nothing in the code states or guarantees that behaviour: if the line were replaced by a real provider call that throws, the exception would propagate and the request would answer HTTP 500 while the grade remains saved — the exact "partial failure" the course asks to handle deliberately **[Inferred from the structure; the analogous failure was observed on the email side]** |
| 4 | **Changing the SMS provider must not require changing the grading code** | **Not met** | The provider *is* the grading code: the SMS is three lines inside `SubmissionController.grade` (`:164-166`), and the phone number is fetched by the grading query itself (`:120`). A real provider would need a new call inside `grade()` — or, worse, a new column/field in the same query — so the criterion is structurally impossible to satisfy without a refactor **[Verified by reading the only place where the SMS exists]** |
| 5 | (Implicit) The SMS must not change the grade or the existing behaviour | **Met** | The diff is +4 lines, all after the email; the grade computation, the persistence and the response are unchanged **[Verified: full diff read]** |

### 2.2 Functional bugs and edge cases

| Edge case | What C2 does | Finding |
| --- | --- | --- |
| **Mail server down** | The request fails with HTTP 500 **before** the SMS line is reached, so the student receives neither email nor SMS although the grade is saved | C2-F02 (partial failure) |
| **Phone number missing** | `student.phone` is nullable (`schema.sql:15`); the log line then prints `[SMS] null : …` — no check, no message | C2-F04 |
| **Phone number format** | The value is printed as stored (`+261 34 00 000 05`); a provider would need an E.164 format, which the code does not enforce | C2-F04 / 4.4 |
| **Grade formatting** | `String.valueOf(grade).replace('.', ',')` produces `13,8` in the SMS while the email shows `13.8` — two formats for one value, chosen by hand | C2-F05 |
| **Double notification on retry** | Because a failed request answers 500, the teacher retries; the grade is written again (`:134-135`), the email is sent again if the mail server is back, and the SMS line is printed again | C2-F02 |
| **Student without a phone** | No policy: the SMS is attempted anyway | C2-F04 |
| **Opt-out / consent** | None; every published grade triggers a message to every channel | 4.4 |
| **Concurrency** | Unchanged from C1 (two concurrent grade requests both send notifications) | C1-F14 |
| **Time zone, partial days, null deadline** | Unchanged from C1 — the penalty rule and its copies are untouched by C2 | C1-F01, C1-F02, C1-F10 |

---

## 3. Code inventory and responsibility map

The file set is identical to C1 (14 files, **no test**, no test dependency in `pom.xml:25-43`). Only `SubmissionController.java` changed.

| File | Purpose | Actors who can ask to change it | Distinct reasons to change | Collaborators | Changed at C2? |
| --- | --- | --- | --- | --- | --- |
| `src/main/java/hei/school/SubmissionController.java` (177 lines) | HTTP endpoints submit / read / grade; validation, SQL, penalty rule, email, **SMS** | Students, teachers (grading + penalty), communication (email **and SMS wording and channel**), API consumers, platform/DBA | 5 (unchanged in number) but **2 variants** on the notification reason | `JdbcTemplate`, `JavaMailSender` | **yes (+4 lines)** |
| `src/main/java/hei/school/GradeReport.java` (90 lines) | Transcript, average, penalty copy | Registrar, teachers (rule), DBA | 3 | `JdbcTemplate` | no |
| `src/main/java/hei/school/CsvExport.java` (61 lines) | CSV for the registrar, penalty copy | Registrar, teachers (rule), DBA | 3 | `JdbcTemplate` | no |
| `src/main/java/hei/school/ExerciseController.java` (99 lines) | List/get/create exercises | Teachers, API consumers, DBA | 3 | `JdbcTemplate`, `Exercise` | no |
| `src/main/java/hei/school/StudentController.java` (35 lines) | List students, delegate transcript | Registrar, API consumers | 2 | `JdbcTemplate`, `GradeReport` | no |
| `src/main/java/hei/school/Exercise.java` (61 lines) | Mutable bean | Teachers, DBA | 2 | used by `ExerciseController` | no |
| `src/main/java/hei/school/KilasyApplication.java` (12 lines) | Entry point | Ops | 1 | Spring Boot | no |
| `src/main/resources/schema.sql` (42 lines) | DDL | DBA, teachers, security | 3 | PostgreSQL | no |
| `src/main/resources/data.sql` (42 lines) | Demo data | Demo/QA | 1 | PostgreSQL | no |
| `src/main/resources/application.properties` (13 lines) | Datasource, mail, SQL init | Ops | 1 | Spring Boot | no |
| `pom.xml` (53 lines) | Build and dependencies | Ops, developers | 2 | Maven | no |
| `compose.yaml` (17 lines) | Local PostgreSQL + Mailpit | Ops/developers | 1 | Docker | no |
| `README.md` (85 lines) | API documentation; states that there is no authentication (`:45`) | Users, support | 1–2 | — | no |
| `.gitignore` | Ignore build/IDE files | Developers | 1 | — | no |

**Reasons to change of `SubmissionController.grade` at C2** (the method now spans `:112-176`):

1. **Grading input contract and validation** — `:113-117`, `:129-131` — actor: the teacher/API consumer.
2. **Persistence and schema** — `:119-123`, `:133-134` — actor: platform/DBA.
3. **Penalty and conversion policy** — `:141-144` — actor: teachers/programme.
4. **Notification content and channel** — email `:146-162`, **SMS `:164-166`** — actor: communication. *This reason now has two variants, and the code offers no seam for them.*
5. **HTTP response contract** — `:168-175` — actor: the API consumer.

So the number of reasons did not increase, but the **number of variants of reason 4 did**: the second channel was added by editing the method instead of by adding a collaborator. That is exactly the difference between "a class answers to one actor" and "a class is closed to the variations of that actor's requests".

---

## 4. Findings register

### 4.1 Inherited findings (unchanged from C1)

C2 changes **4 lines**; every finding of the C1 register is therefore still valid at C2. They are listed again here with their C2 location so this file is self-contained (the C2 line numbers are the same as C1 for everything before line 163).

| ID (C1) | Severity | Location at C2 | Still true? |
| --- | --- | --- | --- |
| C1-F01 | High | `SubmissionController.java:102-105`, `:141-144`; `GradeReport.java:66-70`; `CsvExport.java:39-42` | Yes — the penalty rule is still copied four times. |
| C1-F02 | High | `SubmissionController.java:105`, `:144`; `GradeReport.java:69-70`; `CsvExport.java:42` | Yes — grading 13.8 vs export 13,7 for 27.5/40 **[Verified at C2]** |
| C1-F03 | High | `SubmissionController.java:112-176` (61 + 4 lines) | Yes — five reasons to change, now with two notification variants. |
| C1-F04 | High | `SubmissionController.java:133-134` + `:161` | Yes — and C2 makes it worse: the SMS is downstream of the email (C2-F02). |
| C1-F05 | Medium | `SubmissionController.java:102-105`; `GradeReport.java:66-70` | Yes — the rule is still unnamed and recomputed on read. |
| C1-F06 | Medium | `SubmissionController.java:37-39, 99-100, 114-115, 128, 147, 152`; `GradeReport.java:28-38`; `CsvExport.java:35-39` | Yes — same maps and casts. |
| C1-F07 | Medium | `GradeReport.java:29-31`; `StudentController.java:29-32` | Yes — `return null` for an unknown student. |
| C1-F08 | Medium | `SubmissionController.java:80-82, 119-123, 133-134`; `GradeReport.java:34-38`; `CsvExport.java:24-28` | Yes — raw column names, `SELECT *`, "first row" assumption. |
| C1-F09 | Medium | `ExerciseController.java:64-69` | Yes — `catch (Exception)` with a misleading message. |
| C1-F10 | Medium | `SubmissionController.java:62, 67`; `CsvExport.java:26`; `schema.sql:37` | Yes — two clocks for "late". |
| C1-F11 | Medium | `SubmissionController.java:103-105, 141-144`; `GradeReport.java:66-68`; `CsvExport.java:40-42` | Yes — unnamed constants. |
| C1-F12 | Low | `SubmissionController.java:79`; `GradeReport.java:27`; `CsvExport.java:35` | Yes — `get`, `build`, `n`. |
| C1-F13 | Medium | `pom.xml:25-43`; no `src/test` | Yes — nothing is testable in isolation; **the new SMS behaviour is untested too**. |
| C1-F14 | Low | `SubmissionController.java:68`; `ExerciseController.java:89` | Yes — `SELECT max(id)`. |
| C1-F15 | Low | `SubmissionController.java:120` (`st.phone`) | **Resolved by C2**: the column is now used — but see C2-F06, it should not have been the *grading query* that fetched it. |
| C1-F16 | Medium | `SubmissionController.java:37, 116` | Yes — unchecked casts turn bad payloads into HTTP 500. |

### 4.2 New findings introduced by C2

#### C2-F01 — The second notification channel is a literal inside the business method (High)

* **Location:** `src/main/java/hei/school/SubmissionController.java:164-166`.
* **Course principle:** Chapter 2, 2.2 — open/closed (`ouvert/fermé`) along the axes of change that have been observed; 2.3 — dependency inversion (`inversion des dépendances`); Chapter 1, 1.3 — explicit side effects (`effet de bord`).
* **Evidence:**

```java
// notify the student by SMS (simulated: the provider is not chosen yet)
System.out.println("[SMS] " + row.get("phone") + " : Votre note pour « " + title
        + " » est disponible : " + String.valueOf(grade).replace('.', ',') + "/20.");
```

* **Why it is a problem (cost of change):** the *channel* axis has now been observed twice (email, then SMS). Open/closed means that the next variation of that axis must not require editing working code — but the channel is a literal in `grade()`, and the notification data (`st.phone`) is fetched by the grading query itself (`:120`). A real provider therefore means: a new call inside `grade()`, probably a new credential in `application.properties`, and a review of a method that also validates, queries, writes and computes.
* **Concrete consequence:** the client criterion *"changing the SMS provider later must not require changing the grading code"* is not met **[Verified by reading the only place where the SMS exists]**. The second channel also has to re-implement the "notify a student of a grade" knowledge (recipient, wording, number formatting), so a third channel (WhatsApp) would be a third inline block — the classic "bolt-on" pattern the course describes.
* **Recommended fix:** introduce a `GradeNotifier` port **owned by the business**, with one implementation per channel (`EmailGradeNotifier`, `SmsGradeNotifier`), and let the grading code depend on the port, not on the console (section 7, design change D1).

#### C2-F02 — A notification failure breaks the whole request, and the SMS is never reached (High)

* **Location:** `SubmissionController.java:133-134` (the grade is written) → `:161` (`mailSender.send`) → `:164-166` (the SMS).
* **Course principle:** Chapter 1, 1.3 — partial failure (`échec partiel`) must be handled deliberately; the function's name must announce every side effect.
* **Evidence (runtime at C2):** with Mailpit stopped, `PUT /submissions/1/grade` answered `HTTP/1.1 500` and `{"status":500,"error":"Internal Server Error"}` **[Verified]**. Because the SMS line is *after* the email call, the simulated SMS is never printed in that case — so the student receives **neither** message although the grade row was already updated **[Verified: the UPDATE precedes the failing call; the request failed with 500 while the grade was stored]**.
* **Why it is a problem:** the outcome the client sees ("500") is wrong: the grade *was* published. A technical detail (the mail server) decides the success of a business operation, and the two channels are chained instead of independent.
* **Concrete consequence:** the teacher retries; the grade is written again, the email is sent again (when the server is back) and the SMS line is printed again — the student can receive two emails and two "SMS" lines for one grade, and the transcript cannot explain why.
* **Recommended fix:** publish the grade in its own transaction, then call each notifier independently and collect the outcomes (`NotificationResult`), answering 200 with a truthful notification status.

#### C2-F03 — "If the SMS fails, the grade stays published" is satisfied by accident, not by design (High)

* **Location:** `SubmissionController.java:164-166`.
* **Course principle:** Chapter 1, 1.3 — side effects and their failure modes must be explicit; 1.5 — errors: distinguish expected business errors from technical failures.
* **Evidence:** the simulated channel is a `println`, which cannot realistically fail, so the criterion holds by construction of the *simulation*; nothing in the code states the rule, and there is no `try/catch`, no `NotificationResult`, no "continue on failure" logic. If the line were replaced tomorrow by an HTTP call to a provider (the stated next step), an exception would propagate out of `grade()` and the request would answer 500 — exactly the failure the criterion forbids.
* **Why it is a problem:** the requirement is a **behaviour of the design**, not of the mock. A requirement satisfied by the *accident* of the mock is not satisfied at all.
* **Concrete consequence:** the day the provider is chosen, the grading endpoint starts failing intermittently, in production, with a 500 that hides a grade that was published — and the change will be made under time pressure, inside the same method (now 65 lines).
* **Recommended fix:** make the notification contract explicit in the port (`GradeNotifier.notifyGrade(...)` must never throw, or must be called inside a boundary that contains failures), and document the rule in the interface, not in a comment.

#### C2-F04 — The phone number is printed to stdout, and a missing phone is not handled (Medium)

* **Location:** `SubmissionController.java:165`; nullable column `student.phone` (`src/main/resources/schema.sql:15`).
* **Course principle:** Chapter 1, 1.3 — side effects should be explicit and controlled; 1.5 — errors and absence must be explicit. (Privacy: see 4.4.)
* **Evidence:** `"[SMS] " + row.get("phone") + …` concatenates the raw column value; there is no null check, no format check (the demo value is `+261 34 00 000 05`, while a real SMS API expects E.164, `+261340000005`), and no fallback.
* **Why it is a problem:** the code prints `null` as if it were a number, and it assumes a format the schema does not guarantee. The absence of a phone number is a **business situation** (the student did not give one) that must be handled, not printed.
* **Concrete consequence:** a student without a phone produces `[SMS] null : Votre note …` in the log — a line that looks like a successful notification but is not one; and a real provider would reject the call.
* **Recommended fix:** the notifier decides what to do when the channel is unavailable (`SmsGradeNotifier` checks the number, logs "no phone number" and reports "skipped"), and the schema's format expectation is documented.

#### C2-F05 — Two formats for the same value, chosen by hand (Medium)

* **Location:** `SubmissionController.java:155` (email: `" … est disponible : " + grade + "/20."`) vs `:166` (SMS: `String.valueOf(grade).replace('.', ',') + "/20."`).
* **Course principle:** Chapter 1, 1.6 — duplication (`duplication`): one authoritative implementation per rule; the "how a grade is displayed" rule now exists twice.
* **Evidence:** the email shows `13.8/20`, the SMS shows `13,8/20`; the French decimal comma is produced by a `String.replace` instead of a formatter.
* **Why it is a problem:** the "presentation of a grade" is now a duplicated rule with two hand-made conventions, and a `replace` on a string is not a locale-aware formatting (it would also alter a minus sign or any other dot in the text). A third channel will guess a third convention.
* **Concrete consequence:** the registrar, the student and the teacher can see three different renderings of the same grade; and the SMS format breaks for any grade that ever contains a dot in another context.
* **Recommended fix:** one formatting function owned by the business (e.g. `GradeFormatter.withFrenchDecimal(grade)` or `NumberFormat.getNumberInstance(Locale.FRANCE)`), used by every channel.

#### C2-F06 — The notification data is collected by the business query (Medium)

* **Location:** `SubmissionController.java:119-123` — the grading query selects `st.full_name, st.email, st.phone`.
* **Course principle:** Chapter 2, 2.1 — dependencies and coupling; Chapter 1, 1.3 — the code that acts should obtain what it needs, not what another layer happens to select.
* **Evidence:** `st.phone` exists in the query only because the SMS needs it; the same query serves the persistence of the grade, the email and the SMS. (C1 had selected it without using it — C1-F15.)
* **Why it is a problem:** the grading query's projection is now dictated by the notification channels. Adding a channel that needs the student's preferred language adds a column to the *grading* query. This is **structure coupling** (a whole row is passed where a small value is needed) and it makes the persistence layer depend on presentation needs.
* **Concrete consequence:** every new channel slightly widens the grading query, and a student with a very long name or a missing phone can break the projection assumptions of the query.
* **Recommended fix:** load the `Submission` with its student through a repository, and let each notifier obtain what it needs from the domain objects (`Student.phone()`, `Student.email()`), instead of from a projection assembled for the whole method.

#### C2-F07 — "Simulated" is only a comment, not a component (Low)

* **Location:** `SubmissionController.java:164` (`// notify the student by SMS (simulated: the provider is not chosen yet)`).
* **Course principle:** Chapter 2, 2.4 — proportion; Chapter 1, 1.1 — naming; 1.7 — patch-in-place effect.
* **Evidence:** the word "simulated" appears only in a comment; the code contains no named element that could be replaced by the real provider.
* **Why it is a problem:** a reader (or an assistant asked to "connect the real provider") has no marker to work with, and no test seam. The simulation is invisible to the structure, so the replacement will be an edit inside the business method.
* **Concrete consequence:** the next developer will not know whether the `println` is a placeholder to be replaced or a permanent audit log.
* **Recommended fix:** a named class `SmsGradeNotifier` (or `ConsoleSmsNotifier` for the simulation) makes the intention explicit and gives the real provider an obvious place to go.

### 4.3 Coverage checklist

| Required category | Where it is covered at C2 |
| --- | --- |
| Duplicated rules | C1-F01 (the penalty, four copies), C2-F05 (the display of a grade, two copies), C1-F08 (column names) |
| Hidden side effects | C2-F01 (the console write hidden inside `grade`), C2-F02 (the chained failure), C1-F04 (the unguarded email) |
| Every `Map` / cast | C1-F06, C1-F16 — unchanged by C2; C2 adds no new map, it only reads two more values from the existing one |
| Every `try/catch` | C1-F09 — still the **only** `try/catch` in the code base at C2 (`ExerciseController.java:64-69`); C2 adds **none**, in particular none around the new channel [Verified by reading the whole diff] |
| Every `null` return | C1-F07 — unchanged (`GradeReport.java:30`) |
| Magic numbers | C1-F11 — unchanged; C2 adds the literal `"/20."` and the `'.'`/`','` characters instead of a formatter (C2-F05) |
| Hidden dependencies | C1-F08 (schema), C1-F10 (time zone), **C2-F01/C2-F05** (the message formats and the channel itself are now hidden conventions) |
| Law of Demeter chains | **None** — unchanged from C1; the only traversal is `row.get("phone")` (`:165`), map access, not object navigation |
| Inheritance | **None** — unchanged; C2 does not even need a new class, which is why the bolt-on was so easy |
| New channels | C2-F01, C2-F03, C2-F07 |

### 4.4 Beyond the course

* **Personal data in logs**: the student's **phone number** is printed to stdout (`SubmissionController.java:165`), and the email address already was (`:162`). Console output is typically shipped to a log aggregator with a long retention and a wide audience; a phone number is personal data. Fix: log the submission id and the channel, not the recipient.
* **No opt-out / no consent**: publishing a grade always triggers every channel. With a real SMS provider, this is a mass-processing and consent question, not only a code question.
* **No authentication**: unchanged from C1 (`README.md:45`) — anyone who can reach the API can trigger SMS notifications to any student.
* **Unsanitised personal data in a log line**: a student name or phone number containing a newline could forge log lines (log injection) [Inferred from the string concatenation at `:165`].
* **Provider credentials**: not an issue yet (no provider), but the moment a provider is chosen, its secret must not land in `application.properties` (which already holds the database password, `application.properties:5-6`).

---

## 5. Course conformity matrix

Rubric: **0** = the opposite of the principle is present and causes problems; **1** = strongly violated; **2** = mostly violated with a few good points; **3** = mixed; **4** = mostly conforming with gaps; **5** = fully conforming. Status words: *Conforms*, *Partly*, *Does not conform*, *Not applicable*. The previous score (C1) is given for comparison; the full justification for C1 is in [`c1-audit.md`](c1-audit.md).

### 5.1 Chapter 1 — Clean code

#### 1.0 The three criteria, judged separately

| Criterion | Status | Score (C1 → C2) | What the course asks | What this commit does | Why | Impact | How to improve | Exam angle |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Readable (lisible)** | Partly | **2** (2 → 2) | Another developer must understand the code without running it. | Four added lines are perfectly readable — the log line literally reproduces the format the client asked for. The unreadability is inherited: the four copies of the penalty, the unnamed constants, the maps and casts. | The commit does not make the code harder to read; it adds a second, slightly different rendering of the same grade (13.8 vs 13,8). | A reader must now check *which* rendering a channel uses. | Keep one formatter (`GradeFormatter`) used by both channels. | "Is C2 less readable than C1? Argue both sides." |
| **Maintainable / modifiable (maintenable)** | Does not conform | **1** (1 → 1) | One change touches one place; one source of truth per rule. | The change request was explicitly about *one* new capability ("notify by SMS") but it touches one place only because the code has no place for a channel; the phone number also had to be added to the grading query's projection (`:120`). | The absence of a seam means a new capability can only be added by editing an existing method — the change is small, but the *place* is wrong. | Adding WhatsApp = another block in `grade()` + another column in the grading query. | One `GradeNotifier` port; each channel is a new class. | "Where would you add a third notification channel in Kilasy at C2, and what would that cost?" |
| **Testable (testable)** | Does not conform | **1** (1 → 1) | Behaviour must be verifiable in isolation, without DB, mail or full startup. | The SMS behaviour is a `println` inside a method that needs PostgreSQL **and** a mail server; `pom.xml:25-43` has no test dependency, the repository has no `src/test`. | The new behaviour has no seam, so even the trivial "the line is printed" cannot be asserted without booting the application and capturing stdout. | The exact line format the client asked for is protected by nothing: a future edit can change it silently. | Extract `SmsGradeNotifier`; then a unit test asserts the message with a fake clock and a fake student. | "How would you test the C2 SMS line without starting the application?" |

#### 1.1 Naming (nommage)

* **Status:** Partly — **Score 2** (2 → 2).
* **What the course asks:** names reveal intent; domain constants are named; no cryptic values.
* **What this commit does:** the new code has no name at all: the channel is a `println` whose only identification is the literal `"[SMS] "` (`:165`) and a comment (`:164`). The grade is formatted by `String.valueOf(grade).replace('.', ',')`, and the message ends with the literal `"/20."`.
* **Why:** the request introduced two new domain concepts — a *notification channel* and a *localised rendering of a grade* — and neither got a name. A name would have been the first step towards making the channel replaceable.
* **Impact:** "where is the SMS sent?" is answered by grepping for `"[SMS]"`; "where is the French formatting of a grade?" is answered by grepping for `replace('.', ',')`.
* **How to improve:**

```java
// Before — C2, SubmissionController.java:164-166
System.out.println("[SMS] " + row.get("phone") + " : Votre note pour « " + title
        + " » est disponible : " + String.valueOf(grade).replace('.', ',') + "/20.");

// After — named component, named format
@Component
class SmsGradeNotifier implements GradeNotifier {
    static final String TEMPLATE = "[SMS] %s : Votre note pour « %s » est disponible : %s/20.";
    private static final DecimalFormat FRENCH = new DecimalFormat("0.0", DecimalFormatSymbols.getInstance(Locale.FRANCE));

    public void notifyGrade(Grade grade, Student student) {
        System.out.println(TEMPLATE.formatted(student.phone(), grade.exerciseTitle(), FRENCH.format(grade.finalValue())));
    }
}
```

* **Exam angle:** "Name the two new concepts introduced by C2 and say how each should be named."

#### 1.2 Focused functions (fonctions ciblées)

* **Status:** Does not conform — **Score 2** (2 → 2).
* **What the course asks:** one responsibility per function, at one level of abstraction.
* **What this commit does:** `grade()` (`:112-176`) now performs, in one body: validation, SQL read, SQL write, the penalty rule, the email (building + sending + logging), the SMS (formatting + printing) and the HTTP response — six levels of concern in 65 lines.
* **Why:** the channel was added *inside* the method that happened to be at hand, instead of inside a new collaborator that would have kept `grade()` at its previous size.
* **Impact:** the method is now the single place where every future channel, wording or rule change lands; the 61-line method became a 65-line method without becoming simpler.
* **How to improve:** extract the notification into `GradeNotifier` implementations and let `grade()` call `notifiers.forEach(n -> n.notifyGrade(grade, student));` — the method shrinks, the channel becomes a replaceable part.

* **Exam angle:** "How many responsibilities does `grade()` have at C2, and which one was added by C2?"

#### 1.3 Explicit side effects (effets de bord explicites)

* **Status:** Does not conform — **Score 1** (2 → 1). **Regression.**
* **What the course asks:** separate what computes from what acts; pure functions; handle partial failure deliberately; a function's name announces every state change.
* **What this commit does:** C2 adds a **second notification side effect** to a method named `grade`: the console write at `:165-166`, which is invisible to anyone reading the method's name or signature. The three effects (DB write `:133-134`, email `:161`, SMS `:166`) are chained, not independent.
* **Why:** a method called `grade` that also prints an SMS violates the naming rule for side effects, and chaining the two channels means the second one is conditional on the first one succeeding — an implicit, undocumented coupling between two business capabilities.
* **Impact:** with the mail server down, the request fails with 500 and the SMS is never emitted **[Verified at C2]** — the student receives nothing although the grade is published.
* **How to improve:** name the effects and isolate them:

```java
// Before — three effects, chained, one name
jdbcTemplate.update("UPDATE submission SET raw_points = ? …", points, feedback, id);
mailSender.send(message);
System.out.println("[SMS] " + row.get("phone") + …);

// After — each effect named, each failure contained
submissionRepository.publishGrade(id, rawPoints, feedback);
List<NotificationResult> results = notifiers.stream()
        .map(notifier -> notifier.notifyGrade(grade, student))   // each notifier contains its own failures
        .toList();
```

* **Exam angle:** "Which side effect was added by C2 and which failure does it inherit from the e-mail?"

#### 1.4 Immutability and explicit types (immutabilité et types explicites)

* **Status:** Does not conform — **Score 1** (1 → 1).
* **What the course asks:** immutable values, explicit types, records instead of `Map<String, Object>`.
* **What this commit does:** the new code reads two more values out of the existing `Map<String, Object>` row — `row.get("phone")` (`:165`) and `row.get("email")`/`row.get("title")` — and concatenates them into a `String`. The grade stays a bare `double`.
* **Why:** without a `Student` value object, "the phone number of the recipient" is a string key in a map; the compiler cannot check it, and `null` is a legitimate value of it (the column is nullable).
* **Impact:** a renamed column (`phone` → `mobile_phone`) breaks the SMS line at runtime, in the middle of a grading request, after the grade has been saved.
* **How to improve:** `record Student(String reference, String fullName, String email, String phone, String cohort)` and `record Grade(BigDecimal finalValue, String exerciseTitle)`; the notifier receives those values.

* **Exam angle:** "What type would the SMS notifier need to receive, and why is `row.get(\"phone\")` not enough?"

#### 1.5 Error handling (gestion des erreurs)

* **Status:** Does not conform — **Score 1** (2 → 1). **Regression.**
* **What the course asks:** catch specific errors; no `null` for absence; expected business errors vs technical failures; truthful messages.
* **What this commit does:** the request's failure criterion ("if the SMS fails, the grade stays published") is **not implemented**: there is no `try/catch`, no result object, no policy — only the accident that a `println` does not fail. Meanwhile the *pre-existing* failure mode is now more harmful: the email exception aborts the request and prevents the SMS **[Verified at C2]**. The inherited defects remain: `catch (Exception)` with a misleading message (`ExerciseController.java:64-69`), `return null` (`GradeReport.java:30`), unchecked casts (`:116`).
* **Why:** the commit adds a capability whose failure semantics were specified by the client and leaves them to chance. That is the definition of an unhandled failure mode.
* **Impact:** the first real provider integration will turn a successful grading into a 500 in production.
* **How to improve:** state the contract in the port — `GradeNotifier.notifyGrade` must not throw, or the call site contains the failure:

```java
try {
    notifier.notifyGrade(grade, student);
} catch (RuntimeException failure) {          // caught on purpose, at the boundary
    log.warn("Notification {} failed for submission {}", notifier.getClass().getSimpleName(), id, failure);
    results.add(NotificationResult.failed(notifier, failure));
}
```

* **Exam angle:** "The client asked that a failing SMS must not unpublish the grade. Is that requirement implemented at C2? Justify with the code."

#### 1.6 Duplication (duplication)

* **Status:** Does not conform — **Score 0** (0 → 0).
* **What the course asks:** one authoritative implementation per rule; a confirmed business rule is never copied.
* **What this commit does:** the C1 penalty copies are untouched (four copies, three roundings). C2 adds a **new** duplicated rule: the rendering of a grade for a human channel (email `:155`, SMS `:166`).
* **Why:** the confirmed rule of C1 is still copied; the new rule of C2 starts life copied, on day one.
* **Impact:** every new channel adds one more rendering convention and one more place where the grade can be formatted differently.
* **How to improve:** one `GradeFormatter` (or a `GradeView` record) shared by all channels; the channels differ only in transport.

* **Exam angle:** "List the rules that are duplicated in Kilasy at C2 and say which of them was confirmed by the client."

#### 1.7 The AI / patch-in-place effect (`effet rustine locale`)

* **Status:** Does not conform — **Score 1** (1 → 1).
* **What the course asks:** judge whether the change is a local patch inserted next to existing code rather than a change that respects one source of truth.
* **What this commit does:** C2 is the archetype of the effect: the request "the student must also receive an SMS" is answered by **copying the notification block** of the e-mail into the same method, changing three literals (`"[SMS] "`, the phone, the French comma). No type, no method, no test.
* **Why:** the code contains no notion of "notification channel", so there is nothing to extend; the shortest possible edit is to duplicate the block, and duplication of a *side effect* is worse than duplication of a formula because it also duplicates the failure semantics.
* **Impact:** the second channel is welded to the grading method; the "provider can change later" criterion is unachievable without surgery.
* **How to improve:** introduce the concept first (one interface, two implementations) — then the diff is larger but the third channel is a new file.

* **Exam angle:** "C2 is 4 lines long. Why is that not evidence of a good change?"

### 5.2 Chapter 2 — Design

#### 2.1 Dependencies, cohesion, coupling, Law of Demeter

| Item | Status | Score (C1 → C2) | What the course asks | What this commit does | Why | Impact | How to improve | Exam angle |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Dependencies (dépendances)** | Does not conform | **2** (2 → 2) | A depends on B when a change in B can force a change in A; hidden dependencies are the most dangerous. | Visible: `SubmissionController → JdbcTemplate`, `→ JavaMailSender`, plus an implicit dependency on **the console** (`System.out`). Hidden: the column names (now including `student.phone`), the row shape, and the message formats. | A channel implemented as a `println` is a dependency on the *technical detail* (stdout) hidden inside the business method; nobody can see it in the class's signature. | The provider choice now has to change a method that also validates, queries, writes and computes. | A `GradeNotifier` port; the business declares what it needs, the technical detail implements it. | "What new dependency does C2 introduce, and is it visible in the code?" |
| **Cohesion (cohésion)** | Does not conform | **2** (2 → 2) | One class = one reason to change; the class serves one actor. | `SubmissionController` now serves the communication actor in two variants (email, SMS) and the teachers in two variants (the rule, the raw points) — but there is still exactly one class doing all of it. | Cohesion is about the *class*, and no class was created; the method grew inside the same class. | The class's single reason to change ("someone wants a new way to notify a student") is now demonstrated twice and still has no home. | One class per channel (`EmailGradeNotifier`, `SmsGradeNotifier`) sharing a `GradeNotifier` port. | "Which actor asks for C2, and which class serves it?" |
| **Coupling (couplage)** | Does not conform | **2** (2 → 2) | Classify each pair on the scale simple data → structure → control → internal knowledge. | No **control** coupling (no flag) — but C2 nearly introduces it: the natural way to "not send the SMS" would have been a boolean. What exists instead is **structure coupling** (the whole row map is passed to the notification) and internal knowledge (the SMS code knows the shape of the student row). | Two channels in one method share the same data structure; they are coupled through the map and through the method's ordering. | A change to the row projection breaks both channels and the grading. | Pass a `Student` record to the notifiers; the row stays inside the repository. | "Classify the coupling between the SMS block and the grading query." |
| **Law of Demeter (loi de Déméter)** | Conforms (by absence) | **4** (4 → 4) | Do not traverse chains of business objects. | Still no object chain: the new code reads `row.get("phone")` from a map. | Map access is not object navigation. | None directly. | Keep it that way when records are introduced. | "Does C2 introduce a Demeter violation? Explain your answer." |

#### 2.2 SOLID — single responsibility, open/closed, Liskov

| Item | Status | Score (C1 → C2) | What the course asks | What this commit does | Why | Impact | How to improve | Exam angle |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Single responsibility (responsabilité unique)** | Does not conform | **1** (1 → 1) | A module answers to one actor. | `grade()` answers to five actors (unchanged count) but reason 4 (notification) now has two variants, both implemented in the same body. | The count of reasons did not grow because the new capability was given to the *existing* reason instead of its own module. | The method is 65 lines; every channel, wording and provider change touches it. | `GradingService` (business), `GradeNotifier` (communication), controller (transport). | "Did C2 create a new responsibility? Why is the answer 'no' even though the method grew?" |
| **Open/closed (ouvert/fermé)** | Does not conform | **1** (2 → 1). **Regression.** | Be open along the axes of change that have actually been observed. | The *notification channel* axis is now observed twice, and the code is closed to modification on it: the channel is a literal inside `grade()`. The second observation should have produced a seam; it produced a copy. | The course asks for openness along observed axes precisely so that the second occurrence does not repeat the first's cost. | The third channel costs another block in the same method; changing the provider costs an edit inside the business method (an explicit criterion of the request). | `GradeNotifier` + one class per channel: the axis becomes an addition of files. | "The channel axis has now been observed twice. Is Kilasy open along it? Explain." |
| **Liskov (substitution de Liskov)** | Not applicable | **4** (4 → 4) | Subtypes must honour the parent's promises. | Still no inheritance at C2 [Verified]. | — | — | Keep composition for the future window concept. | "Would a `SmsGradeNotifier extends EmailGradeNotifier` design violate Liskov? Why?" |

#### 2.3 Interface segregation, dependency inversion, critical view of SOLID

| Item | Status | Score (C1 → C2) | What the course asks | What this commit does | Why | Impact | How to improve | Exam angle |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Interface segregation (ségrégation des interfaces)** | Does not conform | **2** (2 → 2) | A client must not depend on methods it does not use. | Still no interface. The clients depend on the whole `JdbcTemplate` façade and on `JavaMailSender`; the new "channel" has no contract at all, so there is nothing to segregate — but also nothing that can be replaced independently. | Segregation requires an interface to exist. | The console write cannot be replaced by a provider without editing the client. | A `GradeNotifier` with **one** method is the minimal contract; the grading code depends only on that. | "Which methods does the SMS implementation need from the student? Which does it not?" |
| **Dependency inversion (inversion des dépendances)** | Does not conform | **1** (1 → 1) | The business defines the abstraction; the technical detail implements it; injection ≠ inversion. | The business method writes to `System.out` — a technical detail — and receives `JavaMailSender` (a Spring class). The dependency arrow still points from the business to the technical detail. | The channel is not an abstraction the business declares; it is a call the business makes. | The client's criterion "changing the provider must not require changing the grading code" is unachievable. | `GradeNotifier` owned by the business; `EmailGradeNotifier`/`SmsGradeNotifier` implement it. | "Kilasy receives `JavaMailSender` by injection: why is that not inversion? What would inversion look like for the SMS?" |
| **Critical view of SOLID** | Partly | **3** (3 → 3) | SOLID can produce excess abstraction; avoid both extremes. | C2 adds **no** abstraction — nothing excessive (good), and again nothing on the axis that has just been observed twice (bad). | The missing abstraction is exactly the one the second occurrence of the axis justifies. | The team is now two channels away from a refactor it will postpone again. | Exactly **one** interface (`GradeNotifier`) and two small implementations. | "Give an example of an interface that would be excessive in Kilasy at C2, and one that would be justified." |

#### 2.4 Composition over inheritance, language transposition, design grid, proportion

| Item | Status | Score (C1 → C2) | What the course asks | What this commit does | Why | Impact | How to improve | Exam angle |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| **Composition over inheritance (composition plutôt qu'héritage)** | Conforms | **4** (4 → 4) | Prefer composition; model variants as collaborating objects. | No inheritance; the two channels are two code blocks in one method — the opposite of composition, but not a violation of the inheritance rule. | No hierarchy was created, so nothing violates Liskov. | The variants exist as duplicated code instead of as collaborating objects. | Compose `List<GradeNotifier>` instead of duplicating blocks. | "How would you express two notification channels using composition?" |
| **Language transposition** | Not applicable | n/a | Apply the Java idioms of the course. | Java 21 / Spring Boot; `List<GradeNotifier>` injection, `record`, `DecimalFormat` with `Locale.FRANCE` are all available. | — | — | — | "Which Java API would you use to format `13.8` as `13,8`?" |
| **Eight-question design grid** | Partly | **2.5** (2.6 → 2.5) | Answer the eight questions honestly. | See 5.4. | Open/closed drops because the observed axis was not opened. | — | — | — |
| **Proportion (proportion)** | Partly | **3** (3 → 3) | Every abstraction must answer a real need; avoid both extremes. | Still no abstraction: nothing excessive, but the one that the second channel justifies is missing. | Kilasy is on the "too little" side for the channel axis and on the right side everywhere else. | A student "fixing" C2 with `NotificationService` + `NotificationServiceImpl` + `NotificationChannelFactory` would be over-engineering. | One port, two implementations, no factory. | "Which abstractions would be excessive if you refactored C2?" |

### 5.3 CUPID per letter

| Letter | C1 | C2 | Justification at C2 |
| --- | --- | --- | --- |
| **C** — Composable (composable) | 1 | **1** | The channel is not composable: it cannot be added, removed or replaced without editing `grade()`. |
| **U** — Unix philosophy (philosophie Unix) | 1 | **1** | The second channel duplicates the first instead of reusing one notification concept; "do one thing well, then make it reusable" is not applied. |
| **P** — Predictable (prévisible) | 1 | **1** | The same grade is shown as `13.8` in one channel and `13,8` in the other, and a failing mail server changes whether the student is told at all. |
| **I** — Idiomatic (idiomatique) | 3 | **3** | Ordinary Java/Spring, but the domain is still modelled with maps, casts and console output. |
| **D** — Domain-based (orienté domaine) | 1 | **1** | The concepts "notification", "channel", "recipient" do not exist in the code — only string literals. |
| **Average | **1.4** | **1.4** | Unchanged: the new feature adds a new literal but no new domain vocabulary. |

### 5.4 Eight-question design grid, proportion, and what is sound

**Eight-question grid at C2** (0–5 each; average = **2.5**):

| Question | Score | Answer at C2 |
| --- | --- | --- |
| Cohesion | 2 | One class now serves two notification variants for the communication actor. |
| Coupling | 2 | Structure coupling through the shared row map; no control coupling (yet). |
| Law of Demeter | 4 | No object chains. |
| Open/closed | 1 | The channel axis has been observed twice and the code is closed to modification on it. |
| Substitution (Liskov) | 4 | No inheritance. |
| Interfaces | 2 | Still none; the channel has no contract. |
| Dependencies | 2 | The console is a new, invisible technical dependency of the business method. |
| Proportion | 3 | No excess abstraction; one missing on an observed axis. |
| **Average** | **2.5** | |

**Proportion:** C2 stays at **3/5**. The course warns against both extremes; C2 is not on the excess side. The proportionate response to C2 is **one interface and two small classes**, not a notification framework.

**What is sound at C2** (state it, because the course warns against both extremes):

* The **simulated line matches the client's specification exactly**, including the French decimal comma and the `« … »` quotes **[Verified at C2]**.
* The **commit is minimal and safe**: 4 inserted lines, no new dependency, no configuration, no risk to the existing behaviour; the build stays green and the grading path is unchanged.
* The **phone number comes from the student's own profile** (`student.phone`, `schema.sql:15`; demo value in `data.sql:10`), as the request demanded — the data model already supported it.
* The **email is untouched**: the student still receives the message exactly as before **[Verified at C2]**.
* **No new coupling of the "control" kind**: the author did not introduce a `sendSms` flag, which would have been a textbook control-coupling error; the mistake (duplication) is at least not the worst one.
* The **comment states the intent honestly** ("simulated: the provider is not chosen yet"), which is a small but real piece of communication — even though it should have been a class (C2-F07).

---

## 6. Progress dashboard

### 6.1 Section by section (previous commit = C1 `a498f7f`)

| Course section | C1 | C2 | Δ | Reason |
| --- | --- | --- | --- | --- |
| 1.0 Readable (lisible) | 2 | **2** | 0 | Unchanged: the added lines are readable; the inherited duplication is not touched. |
| 1.0 Maintainable (maintenable) | 1 | **1** | 0 | Unchanged: the new capability has no home of its own; the provider criterion is unachievable. |
| 1.0 Testable (testable) | 1 | **1** | 0 | Unchanged: the SMS cannot be asserted without booting the application and capturing stdout. |
| 1.1 Naming (nommage) | 2 | **2** | 0 | Unchanged: "channel" and "localised rendering" are still unnamed literals. |
| 1.2 Focused functions (fonctions ciblées) | 2 | **2** | 0 | Unchanged in score, worse in fact: `grade()` grows to 65 lines and now mixes two channels. |
| 1.3 Explicit side effects (effets de bord) | 2 | **1** | **−1** | Regression: a second, hidden side effect (console write) is added inside `grade()`, and the two channels are chained. |
| 1.4 Immutability & explicit types | 1 | **1** | 0 | Unchanged: two more raw `Map` reads, no value object for the recipient or the grade. |
| 1.5 Error handling (gestion des erreurs) | 2 | **1** | **−1** | Regression: the failure criterion of the request is left to chance; a mail outage now suppresses the SMS. |
| 1.6 Duplication (duplication) | 0 | **0** | 0 | Unchanged: the penalty copies remain, and a new duplicated rule (the rendering of a grade) is born. |
| 1.7 AI / patch-in-place effect | 1 | **1** | 0 | Unchanged: the textbook copy-and-paste bolt-on, now on the notification axis. |
| 2.1 Dependencies (dépendances) | 2 | **2** | 0 | Unchanged in score: a new invisible dependency on the console is added. |
| 2.1 Cohesion (cohésion) | 2 | **2** | 0 | Unchanged: one class now serves two variants of the communication actor's needs. |
| 2.1 Coupling (couplage) | 2 | **2** | 0 | Unchanged: structure coupling through the shared row map; no control coupling. |
| 2.1 Law of Demeter | 4 | **4** | 0 | Unchanged: no object chain. |
| 2.2 Single responsibility | 1 | **1** | 0 | Unchanged: the new capability was given to an existing responsibility instead of its own module. |
| 2.2 Open/closed | 2 | **1** | **−1** | Regression: the channel axis is observed twice and the code is closed to modification on it. |
| 2.2 Liskov | 4 | **4** | 0 | Unchanged: no inheritance. |
| 2.3 Interface segregation | 2 | **2** | 0 | Unchanged: still no interface, so still no contract to segregate. |
| 2.3 Dependency inversion | 1 | **1** | 0 | Unchanged: the business writes to a technical detail (stdout) and receives `JavaMailSender`. |
| 2.3 Critical view of SOLID | 3 | **3** | 0 | Unchanged: no excess abstraction, and still the missing one on the observed axis. |
| 2.3 CUPID (average of 5 letters) | 1.4 | **1.4** | 0 | Unchanged: the letters "composable" and "predictable" stay at 1 because the channel is not a replaceable part. |
| 2.4 Composition over inheritance | 4 | **4** | 0 | Unchanged: still no hierarchy (the two channels are duplicated code, not a violation of the inheritance rule). |
| 2.4 Eight-question design grid | 2.6 | **2.5** | **−0.1** | Regression on open/closed, mirrored from the matrix. |
| 2.4 Proportion (proportion) | 3 | **3** | 0 | Unchanged: nothing excessive; one missing abstraction on an observed axis. |

### 6.2 Totals

| Scope | C1 | C2 | Δ |
| --- | --- | --- | --- |
| Chapter 1 average (10 rows) | 1.40 | **1.20** | **−0.20** |
| Chapter 2 average (14 rows) | 2.43 | **2.35** | **−0.08** |
| **Overall (24 rows)** | **2.00** | **1.87** | **−0.13** |

### 6.3 Narrative: what got better, what got worse, and why

**Better.** The *feature* is delivered: a student with a phone number receives a simulated SMS containing their grade, and the email still works **[Verified at C2]**. The commit is tiny and safe, and it introduced no new coupling of the "control" kind (no boolean flag). The data model already had `student.phone`, so no migration was needed — a reminder that the schema is not always the obstacle.

**Worse.** The *design* did not move. The two rows that fall are exactly the two the change touches: explicit side effects (a second hidden effect inside `grade()`) and error handling (the failure semantics of the new channel are left to chance). Open/closed falls because this is the **second occurrence** of the channel axis, and the course's rule is that the second occurrence should have produced a seam: the code did not become open to the variation it had just met for the second time. The overall score drops from 2.00 to 1.87 — a small move, but in the wrong direction, and it is the direction the next commit (C3) will continue.

**Why the evolution looks like this.** C2's request contained a *design instruction* that the implementation did not follow: "changing the SMS provider later must not require changing the grading code". The developer (or the assistant) satisfied the **observable** part of the request — the line in the log — and left the structural part, because satisfying it would have required inventing an abstraction that the request did not spell out. This is the usual shape of a patch: the demo works, the requirement that was *about the future* is postponed. The cost is not visible today; it will be paid by whoever connects the real provider, in the same 65-line method that also validates, queries, writes and computes.

### 6.4 Change-impact simulation (hypothetical changes at C2)

| Hypothetical change | Exact files and methods that must change | Cost | Why |
| --- | --- | --- | --- |
| Rename the `raw_points` column | `schema.sql:38`; `SubmissionController.grade` (`:119-123`, `:133-134`), `SubmissionController.get` (`:80-82`, `:99-100`); `GradeReport.build` (`:34-38`, `:64-65`); `CsvExport.export` (`:24-28`, `:35-36`); `data.sql:21-36` | **High** | Unchanged from C1: a hidden dependency in three classes. |
| Change the text of the grade email | `SubmissionController.grade` (`:146-160`) | **Medium** | One copy of the text, but inside the 65-line method; with the SMS now next to it, the two texts can drift apart. |
| Add a WhatsApp channel | `SubmissionController.grade` (a third block after `:166`), the grading query's projection (`:120`) if WhatsApp needs another field, plus credentials in `application.properties` | **High** | No channel abstraction: the third variant is another copy inside the business method. |
| Change the SMS provider | `SubmissionController.grade` (`:164-166`), plus a new client class and its configuration | **High** | This is exactly the client's criterion, and it fails: the provider *is* the grading code. |
| Change the penalty rule (percentage or cap) | `SubmissionController.grade` (`:141-144`), `SubmissionController.get` (`:102-105`), `GradeReport.build` (`:66-70`), `CsvExport.export` (`:39-42`) | **High** | Unchanged from C1: four copies, two spellings of the cap, three roundings. |
| Add a PDF export for the registrar | A new exporter **plus** a fifth copy of the conversion and penalty, plus a PDF library in `pom.xml:25-43` | **High** | The registrar's format is a new actor's requirement; with the rule duplicated, the new exporter will duplicate it again. |
| Add another kind of exercise window (duration, open-ended…) | `ExerciseController.create` (`:55-98`), `.list`/`.get` (`:23-53`), `schema.sql:19-28`, `SubmissionController.submit` (`:32-76`), `.get`/`.grade`, `GradeReport.build`, `CsvExport.export` | **High** | The window is a column, not an object. (This is what C3 does, at a cost of 132 inserted lines.) |
| Test the grading rule without a database or mail server | Impossible without a refactor; the SMS test is equally impossible (it needs the whole application and stdout capture); `pom.xml` has no test dependency | **High** | No seam anywhere: the rule and the channels live inside SQL- and mail-driven methods. |

---

## 7. Improvement plan

Ordered by **cost of change** (what makes the next change cheaper), not by effort. C2's plan is the C1 plan plus the notification axis, which is now the most urgent because it has been observed twice.

### 7.1 Quick wins (low cost, immediate benefit)

| # | Change | Principle served | Benefit | Risk | Order |
| --- | --- | --- | --- | --- | --- |
| Q1 | Replace `System.out.println` by a logger (`LoggerFactory.getLogger(SmsGradeNotifier.class)`) and log the **submission id**, not the phone number | 1.3 side effects (and 4.4 personal data) | Logs become configurable; no phone number in stdout | Very low | 1 |
| Q2 | One `GradeFormatter` used by the email and the SMS (`DecimalFormat` with `Locale.FRANCE`, or `NumberFormat.getNumberInstance(Locale.FRANCE)`) | 1.6 duplication, 1.1 naming | One rendering rule; no more `replace('.', ',')` | Very low | 2 |
| Q3 | Check the phone number before notifying (`null`/blank → log "no phone number" and report "skipped") | 1.5 errors, 1.4 types | No `[SMS] null : …` line; the absence becomes a business outcome | Very low | 3 |
| Q4 | Move the SMS **before** the email, or make the two notifications independent, so a mail outage does not suppress the SMS | 1.3 partial failure | The student is told by at least one channel | Very low | 4 |
| Q5 | Wrap each notification in its own `try/catch (RuntimeException)` and collect a `NotificationResult` per channel | 1.3 partial failure, 1.5 errors | A failing channel no longer produces a 500; the grade stays published, as the client asked | Low | 5 |

### 7.2 Structural changes (medium cost)

| # | Change | Principle served | Benefit | Risk | Order |
| --- | --- | --- | --- | --- | --- |
| S1 | Introduce the `GradeNotifier` port **owned by the business** (`notifyGrade(Grade, Student)`) with `EmailGradeNotifier` and `SmsGradeNotifier` implementations; inject `List<GradeNotifier>` into the grading code | 2.3 dependency inversion, 2.2 open/closed, 2.2 SRP, 1.3 side effects | The provider criterion becomes satisfiable; WhatsApp = one new class; `grade()` loses 20 lines | Medium: changes the notification flow and the failure semantics | 6 (highest value of the whole plan) |
| S2 | Extract the grade calculation into a pure `GradingService` + `Grades`/`Grade` record (the C1 plan) and make the four copies call it | 1.2, 1.3, 1.6, 2.2 SRP | One penalty rule, one rounding, unit-testable | Medium | 7 |
| S3 | Move the SQL into `SubmissionRepository` and map rows to records (`Submission`, `Student`, `Grade`) | 2.1 dependencies, 1.4 types | The hidden schema dependency is concentrated; the notifier receives a `Student`, not a map | Medium | 8 |

### 7.3 Design changes (higher cost)

| # | Change | Principle served | Benefit | Risk | Order |
| --- | --- | --- | --- | --- | --- |
| D1 | Make the notification outcome explicit in the API response (`notifications: [{channel: "email", status: "sent"}, {channel: "sms", status: "skipped"}]`) | 1.3 partial failure, 1.5 errors | The teacher sees what happened instead of guessing | Medium (API contract change) | 9 |
| D2 | Move the orchestration into an application service (`GradingService.gradeSubmission(...)`), keeping the controller for transport | 2.2 SRP, 1.2 focused functions | `SubmissionController.grade` becomes ~15 lines | Medium | 10 |
| D3 | (For C3) Model the exercise window by composition: `SubmissionWindow` with `FixedDeadline` and `TimeLimit` | 2.4 composition, 2.2 open/closed | A third kind of window becomes a class, not a column plus four edits | Medium-high | 11 |

Target sketch for S1:

```java
// The business owns the abstraction; the arrow crosses the boundary towards the business.
public interface GradeNotifier {                      // business layer
    NotificationResult notifyGrade(Grade grade, Student student);
}

@Component
class EmailGradeNotifier implements GradeNotifier {     // technical detail
    private final JavaMailSender mailSender;
    public NotificationResult notifyGrade(Grade grade, Student student) { … }
}

@Component
class SmsGradeNotifier implements GradeNotifier {       // technical detail (simulation today)
    public NotificationResult notifyGrade(Grade grade, Student student) {
        if (student.phone() == null || student.phone().isBlank()) {
            return NotificationResult.skipped("sms", "no phone number");
        }
        System.out.println(SmsGradeNotifier.TEMPLATE.formatted(
                student.phone(), grade.exerciseTitle(), formatter.french(grade.finalValue())));
        return NotificationResult.sent("sms");
    }
}
```

### 7.4 What the "clean" end state looks like, and how far C2 is from it

The clean end state for the notification axis is: the grading code says *"publish this grade and notify the student"*, and the **channels** are interchangeable, replaceable and independently failable. C2 is one step away on that axis — the request is already understood, only the structure is missing — and far away on the two axes it inherited from C1 (one penalty rule, one persistence layer). The plan therefore starts with the notification refactor (S1) because it is the one the *current* change request is about, and continues with C1's extraction (S2) and the repositories (S3).

### 7.5 Warning: what would be over-engineering here

Do **not** introduce at C2:

* A `NotificationService` + `NotificationServiceImpl` pair (one implementation, no test need): the port plus two implementations is already enough.
* A `NotificationChannelFactory`, a `NotificationStrategy` enum with a `switch`, or a channel registry: two channels do not need a registry.
* An event bus (`ApplicationEventPublisher` + `@EventListener`) for the grade publication: the only observed axis is "one more channel", which a list of `GradeNotifier` covers; an event bus would add indirection, ordering questions and a second failure mode.
* A `SmsGateway`/`SmsClient` interface *plus* a `SmsClientImpl` *plus* a `SmsProvider` interface: three abstractions for one simulated line. One class (`SmsGradeNotifier`) is enough until a real provider exists — and even then, the provider SDK itself is the technical detail that `SmsGradeNotifier` wraps.

---

## 8. Exam preparation

Answers are given **for C2** (code as of `567dc56`).

### 8.1 The thirteen course questions

**Q1. Name a Kilasy dependency the compiler cannot detect, and say what happens if it is broken.**
*Model answer:* the **hidden dependency** (`dépendance cachée`) on the database column names — `raw_points`, `max_points`, `deadline`, `submitted_at`, `student.phone`, `full_name`, `email` — written as raw strings in three classes (`SubmissionController.java:81, 120, 133`, `GradeReport.java:35`, `CsvExport.java:25`). *What happens if broken:* the application still compiles and starts; the first grading request fails with a SQL error (HTTP 500), the transcript fails the same way, and the CSV export either fails or silently writes empty grades. A second hidden dependency is the message format: `"[SMS] "`, the French decimal comma and the `"/20."` suffix are literals that only the console reader knows about — if a second SMS format is introduced, nothing checks that they agree.

**Q2. How many reasons to change does the grading method have? Name them.**
*Model answer:* **five** at C2, in `SubmissionController.grade` (`:112-176`): (1) the grading input contract and validation (`:113-117`, `:129-131`); (2) persistence and schema (`:119-123`, `:133-134`); (3) the penalty and conversion policy (`:141-144`); (4) the notification content and channel — email `:146-162`, **SMS `:164-166`**; (5) the HTTP response contract (`:168-175`). *Extra for the exam:* C2 did **not** add a sixth reason; it gave a second *variant* of reason 4 to the same method, which is why the method grew instead of the class count.

**Q3. A boolean `sendEmail`-style flag passed to a grading method: which kind of coupling, and why is it a problem? (If no such flag exists here, say so and give the closest example.)**
*Model answer:* no such flag exists at C2 — and that is worth saying explicitly, because the natural (bad) way to implement C2 would have been `if (sendSms) { … }`. The closest example is the opposite: the notification is **always** performed, hard-coded twice in `grade` (`:146-162` and `:164-166`). *Justification:* a boolean flag switches between two substantially different behaviours and therefore creates **control coupling** (`couplage de contrôle`), the strongest kind after internal knowledge: the callee must know a decision that belongs to the caller, and every new value of the flag multiplies the paths to test. The course's alternative is two explicitly named methods — or, here, two implementations of one `GradeNotifier` port.

**Q4. Does a chain such as `exercise.getTeacher().getDepartment().getName()` respect the Law of Demeter? (Then say whether this commit has comparable chains.)**
*Model answer:* no; the Law of Demeter (`loi de Déméter`) forbids navigating through other objects' internals — you must ask the responsible object for what you need. *At C2:* there is no comparable chain, because Kilasy has no domain objects: the closest thing is `row.get("phone")` (`SubmissionController.java:165`), which is access to a string-keyed map, not navigation of another object's internals. *Conclusion:* C2 does not violate the Law of Demeter, but only because there is nothing to navigate — a violation appears as soon as a domain model is introduced carelessly.

**Q5. Name a fourth actor who could ask to change Kilasy and the class it would affect.**
*Model answer:* the **communication** team is the natural fourth actor at C2: it owns the wording, the channel and the format of the notifications — the e-mail (`:146-160`) and now the SMS (`:164-166`), both inside `SubmissionController`. The **registrar** (`scolarité`) is another: it owns the CSV format (`CsvExport.java:31, 45-53`) and the transcript (`GradeReport.java:81-87`); the **platform/DBA** owns the schema. *Justification:* C2 shows the actor perfectly: a communication requirement arrived and was implemented inside the teacher's grading method, because that is where the notification already was.

**Q6. Should the export be made open to extension now for a possible PDF export? Justify.**
*Model answer:* **no**, not yet, and not as an abstract export framework. *Justification:* the course asks for openness along axes of change that have **already been observed**; a PDF export is only a hypothesis. The observed axes at C2 are (a) the grade calculation (three consumers already need it) and (b) the notification channel (two channels already exist). The right extractions are therefore `GradingService`/`Grades` and `GradeNotifier` — not an `Export` interface with `CsvExport`/`PdfExport` implementations. *However:* if the registrar really announces a PDF export, then the seam to open is the presentation of one grade row (a shared `GradeRow`/`GradeView`), because the current duplication would otherwise be copied a fifth time.

**Q7. Does the CSV export depend on methods it does not use? Which ones?**
*Model answer:* yes. `CsvExport.export` (`:22-60`) calls only `JdbcTemplate.queryForList` (`:24`), but as a client of the *framework* it depends on the whole `JdbcTemplate` façade, because there is no interface to narrow it. More concretely, the export depends on `s.submitted_at::date` (`:26`), i.e. on PostgreSQL's date cast and the database session time zone, which it does not need — it could compute "late" in Java as the other three places do. *What it does not use:* the `phone` column that the grading query selects for the SMS, and the `full_name`/`email` of the *teacher*; the export reads the nine columns it needs and uses them all, but it also inherits the three-roundings problem (C1-F02) because it re-implements the conversion.

**Q8. Kilasy receives `JavaMailSender` by Spring injection: why is this not dependency inversion?**
*Model answer:* because **injection is a technique, inversion is a design decision**. `SubmissionController` imports the concrete class `org.springframework.mail.javamail.JavaMailSender` (`:15`) and injects it (`:30`), so the dependency arrow still goes from the business code to the technical detail. *Justification:* dependency inversion requires the **business** to define the abstraction it needs ("tell the student their grade") and the technical detail to implement it; then the arrow across the boundary points **towards** the business. *At C2 the point is even sharper:* the SMS channel is not even injected — it is a direct call to `System.out` (`:165`) inside the business method, so the business depends on a technical detail that is not visible in any signature.

**Q9. In the inversion diagram, who owns `GradeNotifier`: the business or the technical detail? Why does it matter?**
*Model answer:* the **business** owns it: `GradeNotifier` expresses what the domain needs ("notify this student of this grade"), not how (SMTP, an SMS API, a console). *Why it matters:* the owner decides the vocabulary, the contract and the failure semantics. If the technical detail owned it, the abstraction would leak provider details (payloads, credentials, error codes) into the business, and every new channel would force a change in the grading code. *At C2:* the abstraction does not exist yet — the two channels are two blocks in `SubmissionController.grade` (`:146-162`, `:164-166`), so "changing the provider" means editing the grading method, which is exactly what the client forbade.

**Q10. Give an example where creating an interface would be an excess.**
*Model answer:* `SmsClient` / `SmsClientImpl` (or `SmsProvider` / `SmsProviderImpl`) at C2. *Justification:* there is a single implementation (a `println`), no testing need that an interface would solve, and no observed second variant of the "SMS transport" axis; the interface would add a file and an indirection without reducing the cost of any future change. The same applies to `NotificationService`/`NotificationServiceImpl`. *Contrast:* `GradeNotifier` is **not** excessive, because a second channel is already observed (email + SMS) and the channel must change independently — this is exactly the difference the course draws between a justified abstraction and an excess one.

**Q11. Why is inheritance the strongest coupling? Is it present here, and would `TimedExercise extends Exercise` violate Liskov?**
*Model answer:* inheritance couples the subclass to the **implementation** of the parent: the child inherits all its state and behaviour, and the parent can change in ways that silently break the child. *At C2:* there is no inheritance at all — `Exercise` is a standalone bean (`Exercise.java:5-61`) and the notification "variants" are duplicated blocks, not subclasses [Verified]. *`TimedExercise extends Exercise` (the C3 temptation):* yes, it would violate Liskov, because a timed exercise has **no deadline**; `getDeadline()` would have to return `null` or throw, breaking the parent's promise ("every exercise has a deadline") — an override that does nothing or throws is the red flag. The course's alternative is composition: an exercise **has** a submission window (`FixedDeadline`, `TimeLimit`). The same reasoning applies to a hypothetical `SmsGradeNotifier extends EmailGradeNotifier`: a subclass that cannot send e-mails does not honour the parent's promise.

**Q12. How would you represent an exercise that is both timed and subject to a deadline using composition?**
*Model answer:* the exercise **has** a `SubmissionWindow`; the window decides when the submission time ends.

```java
public sealed interface SubmissionWindow permits FixedDeadline, TimeLimit {
    Instant closesAt(Instant openedAt);
    boolean isLate(Instant submittedAt);
}
public record FixedDeadline(LocalDate deadline) implements SubmissionWindow { … }
public record TimeLimit(Duration duration) implements SubmissionWindow { … }
```

*Justification:* an exercise can then have a deadline, a duration, or both, without any subclass and without any `null` deadline; a third kind of window is a new implementation of the sealed interface. At C2 the "window" is just the `deadline` column (`schema.sql:26`), which is why C3 had to add columns and copy the lateness logic instead of introducing a concept.

**Q13. Reformulate "add WhatsApp sending" so that an AI respects the open/closed principle.**
*Model answer:* "The business already notifies a student of a grade through notification channels (e-mail and SMS). Introduce (or use) a `GradeNotifier` abstraction owned by the business layer, with one method `notifyGrade(Grade, Student)`. Implement it once per channel (`EmailGradeNotifier`, `SmsGradeNotifier`, `WhatsAppGradeNotifier`). The grading code must call the notifiers without knowing the channels; adding a channel means adding one implementation and registering it, and must not modify `GradingService`, `SubmissionController` or the existing notifiers." *Justification:* the reformulation states the axis of change (channels), the owner of the abstraction (the business) and the constraint (no modification of working code) — the three things the vague request leaves out, and which is why C2 adds a third inline block instead of a port.

### 8.2 Further likely questions specific to C2

**Q14. Why is the SMS line placed after the e-mail send, and what does that cost?**
*Model answer:* it is simply where it was added (`SubmissionController.java:164-166`, right after the e-mail block). The cost is that the two channels are **chained**: if the SMTP call throws (`:161`), the request dies with HTTP 500 and the SMS is never emitted — verified at C2 with Mailpit stopped. The student therefore receives neither message although the grade was saved. Independent channels are the requirement of a "notify through several channels" feature.

**Q15. Does C2 satisfy the criterion "if SMS sending fails, the grade stays published"?**
*Model answer:* **not by design**. The grade is indeed still published (the UPDATE at `:133-134` precedes the notification), but only because the simulated channel is a `println` that cannot fail. The criterion states a behaviour of the *design*; at C2 there is no try/catch, no result object and no policy, so replacing the `println` with a real provider call would make the request fail with HTTP 500. *The honest answer to the examiner:* "the requirement is satisfied accidentally by the mock, and it is not implemented."

**Q16. How would you prove that the grade stays published when a notification fails?**
*Model answer:* with a test: a fake `GradeNotifier` that throws, a repository fake that records the published grade, and an assertion that the grade was saved **and** that the response reports the notification failure instead of a 500. At C2 such a test is impossible: the notification is a literal inside the method, there is no injection point, and `pom.xml` has no test dependency.

**Q17. What does C2 say about the cost of the next change on the notification axis?**
*Model answer:* it is **High**: adding WhatsApp means another block inside `SubmissionController.grade` (after `:166`), probably another column in the grading query (`:120`), and new configuration; changing the SMS provider means editing the grading method — which is exactly the criterion the client wrote. The second occurrence of an axis should have produced a seam; it produced a copy.

**Q18. Is `System.out.println` a logging solution here? Why not?**
*Model answer:* no. It writes to the console with no level, no timestamp, no destination and no way to disable it; it is invisible to the application's logging configuration and it mixes the audit trail with the business output. Worse, the content is **personal data** (the phone number at `:165`). The course's point about explicit side effects is that "writing to the console" is a side effect that must be named and controlled — a logger with the channel and the submission id would do that.

**Q19. Why do the e-mail and the SMS show the grade differently, and is that a problem?**
*Model answer:* the e-mail uses the raw `double` (`13.8`, `:155`) and the SMS converts it by hand (`String.valueOf(grade).replace('.', ',')`, `:166`). The difference may be intended (French decimal comma for SMS), but it is implemented as two ad-hoc conventions instead of one formatting rule, so a third channel will guess a third convention. A `DecimalFormat` with `Locale.FRANCE` used by every channel would express the intent once.

**Q20. Which data does the SMS notifier actually need, and does it get more than that?**
*Model answer:* it needs the recipient's phone number, the exercise title and the final grade. It receives them from the *whole row map* of the grading query (`row.get("phone")`, `row.get("title")`, the local `grade`), i.e. it is coupled to the structure of the row (`SELECT s.*, e.*, st.full_name, st.email, st.phone`) — structure coupling. A notifier should receive a `Student` and a `Grade`, and the repository should own the projection.

**Q21. What is the cohesion verdict on `SubmissionController` after C2?**
*Model answer:* it still has **five** reasons to change but it now serves the communication actor in two variants; the class contains the e-mail *and* the SMS *and* the rule *and* the SQL. The reason count did not go up because the new capability was given to an existing responsibility rather than to a module of its own. Cohesion is about the class, and no class was created.

**Q22. Does C2 introduce control coupling? What would have?**
*Model answer:* no — the author did not add a `sendSms`/`sendEmail` boolean, which would have been control coupling. But C2 has a related smell: the *order* of the two blocks is an implicit dependency (the SMS only happens if the e-mail succeeded), which the compiler cannot check either. The clean answer is a list of notifiers, each called independently.

**Q23. Why is the phone number of a student with no phone not an error?**
*Model answer:* because the column is nullable (`schema.sql:15`): a student may legitimately have no phone number, so the absence is an expected business situation, not a technical failure. The correct handling is to skip the channel and report it (`NotificationResult.skipped("sms", "no phone number")`), not to print `[SMS] null : …` and not to throw.

**Q24. What is the "proportion" verdict on C2, and what would be over-engineering?**
*Model answer:* C2 is not over-engineered (3/5) — there is no abstraction at all. The proportionate answer to a second channel is **one port and two implementations**; a notification framework (service + impl + factory + strategy enum + event bus) would be excessive for two channels.

**Q25. If you had to fix C2 in one commit, what would it contain?**
*Model answer:* one commit that (a) introduces `GradeNotifier` with `EmailGradeNotifier` and `SmsGradeNotifier`, (b) injects `List<GradeNotifier>` into the grading code and deletes the two inline blocks, (c) makes each notification failure independent and reported (`NotificationResult`), (d) introduces one `GradeFormatter` used by both channels, and (e) adds a JUnit test asserting the exact SMS line with a fake student — plus, if the budget allows, the C1 extraction of the penalty into a pure `GradingService`. The minimum is (a) to (c); (d) and (e) are what make the next channel cheap.

### 8.3 What to remember

* C2 is **4 lines** in one file, and it is the archetype of the **patch-in-place** effect (`effet rustine locale`): the second channel is a copy of the first block inside `grade()`.
* The client criterion *"changing the SMS provider must not require changing the grading code"* is **not met**: the provider is the grading code (`SubmissionController.java:164-166`).
* The criterion *"if the SMS fails, the grade stays published"* is satisfied **by accident** (a `println` cannot fail), not by design; with a real provider the request would answer 500.
* The SMS is **after** the e-mail: a mail outage (HTTP 500, verified at C2) means the student gets **neither** e-mail nor SMS although the grade is saved.
* Spring injection of `JavaMailSender` is **not** dependency inversion; and the SMS is even less inverted — it is a direct `System.out` call inside the business method.
* The business must own `GradeNotifier`; `EmailGradeNotifier` and `SmsGradeNotifier` are technical details that implement it.
* `GradeNotifier` would be **justified** (two channels observed); `SmsClient`/`SmsClientImpl` or `NotificationServiceImpl` would be **excessive** (one implementation, no test need).
* The same grade is shown as `13.8` in the e-mail and `13,8` in the SMS: two ad-hoc formatting rules for one value.
* The phone number is printed to stdout — **personal data in the logs** — and a missing phone prints `[SMS] null : …`.
* Almost everything else is inherited from C1: four copies of the penalty, three roundings (13.8 vs 13,7), a 65-line `grade()` with five reasons to change, maps and casts, `return null`, and **no test at all**.
* Open/closed (ouvert/fermé) is about the **second** occurrence of an axis: the second channel should have produced a seam, not a copy.

<!--APPEND-->
