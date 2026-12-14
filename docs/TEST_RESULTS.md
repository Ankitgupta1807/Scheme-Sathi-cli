# Test Results — SchemeSathi CLI

**Date:** 18-Nov-2026  **Result: 68 / 68 automated checks passed** + 3 scripted interactive sessions.

## How it was tested (and what still needs to be run by you)

| Item | Environment used | Status |
|---|---|---|
| Compilation | JDK compiler (`javac`), `-Xlint:all`, all 24 source files | **0 errors, 0 warnings** |
| JDBC driver | **Real MySQL Connector/J 9.7.0** (the same jar version the website uses) | used for every test |
| Database | The build sandbox had no MySQL 8 server and no internet access. Tests used a **local MySQL-protocol test server backed by SQLite**, loaded with **your own seed scripts** (`database/seed/00`–`07`: 28 schemes, 82 eligibility rules, 10 categories, 42 options). Connector/J connected to it over TCP exactly as it connects to MySQL | passed |
| Your real MySQL 8.0 database | — | **Run `run.bat --self-test` once.** It executes the same 68 checks against your server and cleans up after itself |

Differences between the test server and real MySQL that were checked by reading the code: MySQL's case-insensitive collation (matched with `COLLATE NOCASE`), `ESCAPE '!'`, `TRUE/FALSE`, `LIMIT ? OFFSET ?`, `ON DELETE CASCADE`, unique/PK violations mapped to SQLState 23000 → `SQLIntegrityConstraintViolationException`. The SQL uses only standard constructs that MySQL 8 supports. Triggers (e.g. `save_count`) were not in the test server; on MySQL they run automatically and do not affect the CLI.

## Required test list

| # | Test | How | Result |
|---|---|---|---|
| 1 | Database connectivity | `DBConnection.testConnection()`: driver, URL, `DriverManager`, `DatabaseMetaData` | PASS |
| 2 | User registration | users + user_profiles inserted in one transaction, read back | PASS |
| 3 | Password stored securely | stored value starts with `pbkdf2-sha256$` and does not contain the password | PASS |
| 4 | Duplicate username validation | same e-mail in different case rejected; nothing written | PASS |
| 5 | Registration validation | empty name, non-numeric/0 age, negative income, password mismatch, short password, invalid e-mail | PASS |
| 6 | Login | valid credentials; hash not kept in session | PASS |
| 7 | Invalid password | "Invalid username or password." (same text for an unknown user) | PASS |
| 8 | Scheme retrieval | count via `Statement` = 28; page 1 = 10 rows; page 2 different; details by ID; unknown ID → none | PASS |
| 9 | Scheme searching | `kisan` → 3 schemes, case-insensitive; no-match → empty; blank → validation message | PASS |
| 10 | Eligibility calculation | one result per active scheme; every % within 0–100; status consistent with mandatory criteria for all 28 | PASS |
| 11 | Descending sorting | % non-increasing; ties ELIGIBLE > INSUFFICIENT DATA > NOT ELIGIBLE; N/A last | PASS |
| 12 | Mandatory eligibility failure | 3 of 4 met but mandatory occupation failed → NOT ELIGIBLE at 75%; missing value → INSUFFICIENT DATA; no rules → N/A; OR-group counted once | PASS |
| 13 | Saving schemes | input `1, 2,3, 2` → [1,2,3]; 3 saved | PASS |
| 14 | Duplicate saving prevention | second save → ALREADY SAVED; direct duplicate INSERT blocked by PK | PASS |
| 15 | Invalid scheme numbers | `1, 9` (list of 3) and `one` rejected; `2, 3, 40` → "Number 40 is not in the list … Nothing was saved." | PASS |
| 16 | Viewing saved schemes | ID, name, %, status, category, URL, saved date | PASS |
| 17 | Removing saved schemes | removed; removing again affects 0 rows | PASS |
| 18 | Ownership | user B sees none of A's saved schemes and cannot delete them | PASS |
| 19 | Profile updates | name/age/occupation/income/minority saved; eligibility ranking recalculated; invalid age and unknown occupation code rejected | PASS |
| 20 | Password changes | wrong current rejected; short new rejected; new works; old no longer works | PASS |
| 21 | Logout | option 9 ends the dashboard; next session has no remembered list | PASS |
| 22 | Invalid menu input | `abc`, `0`, `10`, empty, `x`, `12` → "Invalid choice …" and re-prompt | PASS |
| 23 | SQL injection prevention | login `' OR '1'='1` and `<user>' -- ` fail; search `' OR 1=1 --` → 0 rows; `x'; DROP TABLE schemes; --` harmless; scheme count unchanged | PASS |
| 24 | Database connection failure | at start-up: clear message + exit code 1 (`docs/sample-output/03`, A); missing config: named key, no secret shown (B); server stopped mid-session: `[DATABASE ERROR] …`, app keeps running and exits cleanly (C) | PASS |
| 25 | Cleanup | temporary accounts deleted; profile/saved rows cascade-deleted | PASS |

## Evidence files

- `sample-output/02-self-test.txt`: full self-test log (68 PASS)
- `sample-output/01-interactive-session.txt`: a recorded run covering every menu option, with typed input shown (passwords as `*`)
- `sample-output/03-connection-failures.txt`: the three failure scenarios

**Driver evidence of parameter binding:** with the test server logging the SQL that Connector/J sent, the login attempt with `' OR '1'='1` arrived as `… WHERE email = x'27206f72202731273d2731'`. The driver sent the whole input as one literal value, so it never became SQL.

## Your confirmation run on the real database

```bat
cd C:\Users\MI\OneDrive\Desktop\SchemeSaathiJavaCLI\schemesathi-cli
run.bat --self-test > docs\sample-output\04-self-test-real-mysql.txt
type docs\sample-output\04-self-test-real-mysql.txt
```

Expected last line: `RESULT: 68 passed, 0 failed`. The first lines will show `MySQL 8.0.x` as the database product.
