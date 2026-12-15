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
