# Kilasy — study guide across C1, C2 and C3

> This file is the cross-commit synthesis of [`c1-audit.md`](c1-audit.md), [`c2-audit.md`](c2-audit.md) and [`c3-audit.md`](c3-audit.md).
> Every score below comes from the conformity matrix of the corresponding audit; the same 24 rows and the same 0–5 rubric are used in the three files, so the columns are directly comparable.

## 1. How to read the three audits

Read them **in chronological order**: the three audits are a story, and the point of the exercise is that the *same* weaknesses grow from one commit to the next.

1. **First** the TL;DR (§0) of `c1-audit.md` and the dashboard (§6) of the three files — the verdict and the score evolution of each commit.
2. **Then** §2 (acceptance criteria) of each audit: what the client asked, what the code really does, where the two differ.
3. **Then** §5.1 and §5.2 (the matrix) of `c3-audit.md` only — the matrix is cumulative, it describes the final state.
4. **Then** §4 (findings) of `c1-audit.md` and `c3-audit.md`: C1 establishes the inherited baseline, C3 shows what three features look like when each is added as a patch.
5. **Finally** use §8 (exam preparation) of each file as a question bank, and this guide as the cheat sheet.

Do **not** read the code inventories (§3) linearly; use them as a reference.

## 2. Master table — course section × version

| Course section | Initial | C1 | C2 | C3 | One-line comment |
| --- | --- | --- | --- | --- | --- |
| 1.0 Readable (lisible) | 3 | 2 | 2 | 2 | Clear methods, but the rules are duplicated and unnamed from C1 on. |
| 1.0 Maintainable (maintenable) | 2 | 1 | 1 | 1 | One rule, one place: violated from C1 and never recovered. |
| 1.0 Testable (testable) | 1 | 1 | 1 | 1 | No test, no test dependency, no seam — at any version. |
| 1.1 Naming (nommage) | 3 | 2 | 2 | 2 | Domain constants (`0.10`, `0.50`) and concepts (`window`) stay unnamed. |
| 1.2 Focused functions (fonctions ciblées) | 2 | 2 | 2 | 1 | `submit` 59 lines, `grade` 66, `build` 72 at C3. |
| 1.3 Explicit side effects (effets de bord) | 2 | 2 | 1 | 1 | A second (SMS) and then a third (timer) effect hidden inside business methods. |
| 1.4 Immutability & explicit types | 1 | 1 | 1 | 1 | `Map<String, Object>`, casts, mutable beans, two nullable columns. |
| 1.5 Error handling (gestion des erreurs) | 2 | 2 | 1 | 2 | C3's new 422/400 messages are the best in the project; the old ones stay. |
| 1.6 Duplication (duplication) | 1 | 0 | 0 | 0 | The penalty rule is copied four times; C3 copies the window rules too. |
| 1.7 AI / patch-in-place effect | 3 | 1 | 1 | 1 | Every feature is a local patch inserted next to the existing code. |
| 2.1 Dependencies (dépendances) | 2 | 2 | 2 | 1 | Hidden dependencies on columns and tables grow; at C3 they break a deployment. |
| 2.1 Cohesion (cohésion) | 2 | 2 | 2 | 1 | Controllers serve more and more actors: student, teacher, registrar, communication. |
| 2.1 Coupling (couplage) | 2 | 2 | 2 | 2 | Internal-knowledge coupling to the schema; no control coupling, no inheritance. |
| 2.1 Law of Demeter | 4 | 4 | 4 | 4 | No object chains at all — conform by absence. |
| 2.2 Single responsibility | 2 | 1 | 1 | 1 | `grade()` answers to five actors — 61 lines at C1, 66 at C3. |
| 2.2 Open/closed | 3 | 2 | 1 | 1 | Two axes observed twice (channels, windows), neither opened. |
| 2.2 Liskov | 4 | 4 | 4 | 4 | No inheritance; the `TimedExercise` trap was avoided. |
| 2.3 Interface segregation | 2 | 2 | 2 | 2 | No interfaces at all; clients depend on broad technical APIs. |
| 2.3 Dependency inversion | 1 | 1 | 1 | 1 | The business depends on `JdbcTemplate`, `JavaMailSender` and `System.out`. |
| 2.3 Critical view of SOLID | 3 | 3 | 3 | 3 | Nothing excessive; three missing seams on observed axes. |
| 2.3 CUPID (average) | 1.8 | 1.4 | 1.4 | 1.4 | Composable 1, Unix 1, Predictable 1, Idiomatic 3, Domain-based 1. |
| 2.4 Composition over inheritance | 4 | 4 | 4 | 4 | No inheritance at any version; C3 could have used composition for the windows and did not. |
| 2.4 Eight-question design grid | 2.8 | 2.6 | 2.5 | 2.3 | Cohesion and dependencies fall; Demeter, substitution and proportion hold. |
| 2.4 Proportion (proportion) | 3 | 3 | 3 | 3 | Never over-engineered; often under-structured. |
| **Chapter 1 average** | **2.00** | **1.40** | **1.20** | **1.20** | |
| **Chapter 2 average** | **2.61** | **2.43** | **2.35** | **2.19** | |
| **Overall** | **2.36** | **2.00** | **1.87** | **1.78** | |

("Language transposition" is not applicable to a Java project and is excluded from the averages.)

## 3. The story of the three changes

**Initial release (`0d10872`).** A small CRUD application: seven Java classes, four tables, no test. Two things are already wrong: the grade out of 20 is computed in **three** places with **three** roundings (the demo student Emma is `13.8` in the controller and `13.7` in the CSV), and the grading method already mixes five responsibilities.

**C1 — late penalty (10 % per started day, cap 50 %).** The client asked for one rule to appear in three outputs. The implementation **copied the rule into the three places that computed a grade** — four copies, three roundings. *The decision that made the next change more expensive:* the penalty was inserted **next to** the existing conversion instead of replacing it, so from now on **every** change to the grade touches four sites in three classes, and every new consumer will copy the rule again. C1 also inherits the pre-existing rounding divergence and applies the penalty to it, so the criterion "the same value in grading, report and export" is **not met** (13.8 vs 13,7).

**C2 — SMS notification.** The client asked for a second channel, for a channel failure not to unpublish the grade, and for the provider to be replaceable without touching the grading code. The implementation **pasted a `println` after the e-mail** — a copy of the notification block, inside the same method. *The decision that made the next change more expensive:* the channel was made a *statement* instead of a *collaborator*, so the "notification" reason now has two variants in one body, the failure semantics are accidental (a mail outage suppresses the SMS and answers 500), and the provider criterion is structurally unachievable. What C2 **did** well is the observable result: the student really gets the e-mail and the simulated SMS with the exact requested format.

**C3 — timed exercises.** The client asked for a second kind of window (a duration, alone or with a deadline), a countdown that starts when the student opens the exercise, HTTP 422 when the time is up, and the time used in the report. The implementation **added a nullable column next to the deadline, a new table, a new endpoint and the rules inline in three controllers** — 132 inserted lines, no new abstraction. *The decision that made the next change more expensive:* the window was modelled as **two nullable columns** instead of a composed `SubmissionWindow`, so "timed" is a null test repeated in three classes, the "both" case needs two independent mechanisms, and a third window variant costs eight places plus a **migration** (which was not written: an existing deployment breaks with `The column name duration_minutes was not found in this ResultSet` — verified).

**Inherited vs new weaknesses.**

| | Inherited from the previous commit | New in this commit |
| --- | --- | --- |
| **C1** | Three roundings for the grade out of 20; `Map<String, Object>` rows; `return null` in `GradeReport`; `catch (Exception)` in `ExerciseController`; `SELECT max(id)`; no test | The penalty rule copied four times; unnamed constants (`0.10`, `0.50`, `1439`); the grade saved before an unguarded e-mail |
| **C2** | Everything above, unchanged | The second channel as a copy in the grading method; the "not late" of a failing e-mail; personal data (phone) in stdout; two formats for one grade (`13.8` / `13,8`) |
| **C3** | Everything above, unchanged | The window spread over five files; the schema that creates but never evolves; "not late" asserted for an exercise with no deadline; `timeUsedMinutes` truncated to minutes; identity taken from the body |

**The one-line diagnosis:** *each commit was implemented as a patch in the place where the behaviour was needed, instead of as the introduction of the concept the behaviour needs.* The three features (penalty, channels, windows) produced **zero** abstractions and **zero** tests, and the code now has 24 scored rows averaging 1.78/5.

## 4. Glossary of the French course terms

| Term | English | One-line definition |
| --- | --- | --- |
| Lisible / maintenable / testable | readable / maintainable / testable | The three criteria of Chapter 1 |
| Responsabilité unique (SRP) | single responsibility | A module answers to one actor, hence to one reason to change |
| Fonction ciblée / fonction pure | focused function / pure function | One responsibility, one level of abstraction; same inputs → same output, no effect |
| Effet de bord / échec partiel | side effect / partial failure | Anything beyond returning a value; when one step succeeds and another fails, the outcome must be decided explicitly |
| Immutabilité / types explicites | immutability / explicit types | Prefer immutable values, records and named shapes over `Map<String, Object>` |
| Erreur métier / erreur technique | business error / technical failure | "Not found" is expected and answerable; "the database is down" is not |
| Duplication / règle de trois | duplication / rule of three | One authoritative implementation per rule; three look-alikes ⇒ extract; a *confirmed* rule must never be copied |
| Rustine locale / effet patch | patch-in-place effect | A change inserted next to existing code instead of introducing the missing concept |
| Dépendance / dépendance cachée | dependency / hidden dependency | A depends on B when a change in B can force a change in A; hidden ones (column names, ordering, formats) are invisible to the compiler |
| Couplage (données, structure, contrôle, connaissance interne) | coupling (data, structure, control, internal knowledge) | The scale from the weakest to the strongest form of dependency |
| Cohésion | cohesion | One class = one reason to change; the class serves one actor |
| Loi de Déméter | Law of Demeter | Do not navigate through another object's internals; ask the responsible object |
| Ouvert/fermé (OCP) | open/closed | Adding a variation of an **observed** axis must not require editing working code |
| Substitution de Liskov | Liskov substitution | A subtype must honour every promise of its parent (no throwing overrides, no stricter preconditions) |
| Ségrégation des interfaces | interface segregation | A client must not depend on methods it does not use |
| Injection / inversion des dépendances | injection / dependency inversion | Injection is a technique; inversion is a design decision where the **business** defines the abstraction |
| Composition plutôt qu'héritage | composition over inheritance | Model variants as collaborating objects (`has a`), not as subclasses (`is a`) |
| Proportion | proportion | No abstraction without a real need — and none missing on an observed axis |
| Acteur / raison de changer | actor / reason to change | Who can ask for a change (teacher, registrar, communication, platform) — the basis of SRP |
| CUPID | CUPID | Composable, Unix philosophy, Predictable, Idiomatic, Domain-based |
| Grille de conception | design grid | Eight questions: cohesion, coupling, Demeter, open/closed, substitution, interfaces, dependencies, proportion |

## 5. Cheat sheet — "what is wrong with Kilasy?"

**At the initial release.** The grade out of 20 is computed in three places with three roundings (Emma: 13.8 vs 13,7); `grade()` mixes validation, SQL, rule, e-mail and response; rows are `Map<String, Object>` with unchecked casts; `GradeReport.build` returns `null` for an unknown student; `catch (Exception)` hides the real cause of a date error; the new id is read with `SELECT max(id)`; **there is no test and no test dependency**; nobody is authenticated.

**At C1 (late penalty).** All of the above, **plus**: the penalty rule is copied four times (two spellings of the cap, three roundings); the constants `0.10`, `0.50`, `1439` are unnamed; the same submission is `13.8` in grading and `13,7` in the CSV; the grade is committed and **then** the e-mail is sent unguarded (a mail outage → HTTP 500 although the grade is saved); the rule is recomputed on every read, so history changes when the rule changes.

**At C2 (SMS).** All of the above, **plus**: the second channel is a copy of the first block inside `grade()` — changing the provider means changing the grading code (client criterion **not met**); the SMS is **after** the e-mail, so a mail outage gives the student neither message; "if the SMS fails the grade stays published" holds only because a `println` cannot fail; the phone number is printed to stdout (personal data); a missing phone prints `[SMS] null : …`; the same grade is shown as `13.8` in the e-mail and `13,8` in the SMS.

**At C3 (timed exercises).** All of the above, **plus**: the window is **two nullable columns** spread over five files ("timed" is a null test in three classes); the schema script **creates but never evolves**, so an existing deployment answers HTTP 500 (`duration_minutes` not found) — verified; a timed exercise without a deadline is reported as **"not late"** (`non` in the CSV) although there is no deadline; `timeUsedMinutes` is elapsed time truncated to whole minutes (0 for a 30-second answer); the countdown **cannot be restarted** (good) but the start is a check-then-insert, so a double click is a 500; anyone can start the countdown of any student; the new feature still has **no test**.

**What is sound at every version** (say it too): parameterised SQL (no injection), idempotent creation scripts, correct HTTP statuses for most cases, user-facing French messages, no over-engineering at all, no inheritance (so no Liskov violation), and a rule that can never produce a negative grade.

## 6. The four example questions, answered at each version

**Q1. "Does the CSV export depend on methods it does not use? Which ones?"**
*Initial:* it calls only `JdbcTemplate.queryForList`, but as a client of the framework it depends on the whole `JdbcTemplate` façade because there is no interface to narrow; it also depends on PostgreSQL's `submitted_at::date` cast (`CsvExport.java:26`), which it does not need — it could compute "late" in Java like the others do.
*C1:* unchanged, **plus** it now depends on the penalty rule and on the rounding convention it re-implements (`Math.floor` at `CsvExport.java:42-43`), which is why it exports `13,7` where the transcript shows `13.8`.
*C2:* unchanged for the export; the interesting dependency now moves to `SubmissionController`, which depends on `JavaMailSender`, on `System.out` and on the student row projection (`st.phone`, `SubmissionController.java:120` at C2).
*C3:* unchanged, **plus** a new hidden dependency: the export depends on the **null semantics** of `e.deadline` — `submitted_at::date > e.deadline` yields NULL for a timed exercise and `Boolean.TRUE.equals(null)` turns "unknown" into "non" (verified: the CSV prints `non` for an exercise with no deadline).

**Q2. "Kilasy receives `JavaMailSender` by Spring injection: why is this not dependency inversion?"**
*Initial:* because injection is a **technique**, not a decision: the business code imports the concrete class `org.springframework.mail.javamail.JavaMailSender` (`SubmissionController.java:15`, `:30`), so the dependency arrow still points from the business to the technical detail. Inversion would mean the business declaring "notify a student of a grade" and the mail library implementing it.
*C1:* the same, with one extra step: the **penalty rule** is now also a dependency of the technical details, because the rule lives in the method that owns the SQL.
*C2:* the same, and **worse**: the second channel is not even injected — it is a direct `System.out` call inside the business method (`SubmissionController.java:164-166` at C2), so the dependency on a technical detail is invisible in every signature.
*C3:* the same, plus a second example: the timer rules depend on the `exercise_start` **table** (`SubmissionController.java:66-67`, `ExerciseController.java:132-144`); the business owns no abstraction for either channel or window, so "change the provider" and "change the storage" both mean editing the business method.

**Q3. "Who owns the `GradeNotifier` interface in the inversion diagram, the business or the technical detail? Why does it matter?"**
*Initial/C1/C2/C3:* the **business** owns it, in every version — but at none of these versions does the interface exist, which is the point of the question. The owner decides the vocabulary, the contract and the failure semantics: if the technical detail owned it, the abstraction would leak provider details (payloads, credentials, error codes) into the business, and every new channel would force a change in the grading code. In the current code the "owner" is effectively `SubmissionController`, which mixes both roles: it writes the message content *and* calls the SMTP client and the console. The consequence is visible in the C2 criterion: "changing the SMS provider must not require changing the grading code" is **not met** at C2 and is still not met at C3.

**Q4. "Give an example where creating an interface would be an excess."**
*Initial:* `ExerciseService`/`ExerciseServiceImpl` — one implementation, no testing need, no observed second variant of the "exercise service" axis.
*C1:* the same, plus a `PenaltyStrategy` interface — the penalty has **one** confirmed rule; a strategy becomes justified only when a second policy actually exists (and a strategy for a single rule is the classic excess).
*C2:* `SmsClient`/`SmsClientImpl` (a single simulated line) or `NotificationService`/`NotificationServiceImpl`. Contrast: `GradeNotifier` is **not** excessive here, because two channels are already observed and must change independently.
*C3:* `TimerService`/`TimerServiceImpl`, a `WindowStrategyFactory`, or a custom `Clock` abstraction with several implementations (the JDK's `java.time.Clock` is already the seam). Contrast: `SubmissionWindow` **is** justified — three window variants are already observed, and `GradeNotifier` remains justified for the same reason.

## 7. Three sentences to remember on the exam floor

1. **The features work; the structure does not.** The penalty, the SMS and the countdown all behave as asked (except the criteria listed above) — and all three were added as patches in the method that happened to exist.
2. **Every rule must have one home.** The penalty exists in four places, the window in five, the channel in two; that is why the grades differ between screens and why the deployment broke at C3.
3. **The fix is three small abstractions, not a rewrite:** `GradingService` + `Grades` (one penalty, one rounding), `GradeNotifier` with one implementation per channel, and `SubmissionWindow` + `TimerService` for the windows — plus the missing migration and a first real test.
