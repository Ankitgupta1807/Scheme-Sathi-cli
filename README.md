# SchemeSathi CLI — JDBC and Database Programming

A command-line version of SchemeSathi built with **Java 17, JDBC, MySQL 8.0 and MySQL Connector/J**, and nothing else. It uses no Spring, Hibernate/JPA or other ORM. It runs on the **same `scheme_sathi` database as the existing website**, so accounts, schemes and saved schemes are shared. The website is not modified in any way.

| Deliverable | Where |
|---|---|
| Java source (model / dao / service / util / ui + `Main`) | `src/main/java/com/schemesathi/cli/` |
| Maven configuration | `pom.xml` (+ wrapper `mvnw.cmd`) |
| Windows start-up scripts | `build.bat`, `run.bat`, `compile-with-javac.bat` |
| SQL migration scripts | **None needed** — existing tables reused. `sql/check-prerequisites.sql` is a read-only check |
| Sample terminal outputs | `docs/sample-output/` |
| Test results | `docs/TEST_RESULTS.md` |
| JDBC syllabus mapping | `docs/JDBC_SYLLABUS_MAPPING.md` |

---

## 1. Quick start (Windows CMD)

Prerequisites: JDK 17 (`java -version`), MySQL 8.0 running with the `scheme_sathi` database that the website's `scripts\setup-db.bat` created.

```bat
cd C:\Users\MI\OneDrive\Desktop\SchemeSaathiJavaCLI\schemesathi-cli
build.bat
run.bat
```

`run.bat` builds the jar on the first run, switches the console to UTF-8 (so `₹` displays correctly) and starts:

```bat
java -jar target\schemesathi-cli.jar
```

Run the automated end-to-end tests against your real database:

```bat
run.bat --self-test
```

The self-test creates two temporary accounts (`cli.selftest.<time>.a/b@example.com`) and deletes them at the end. It only reads existing users, schemes and rules.

Build without Maven (shows the driver jar on the classpath explicitly):

```bat
compile-with-javac.bat
java -cp "out\classes;%USERPROFILE%\.m2\repository\com\mysql\mysql-connector-j\9.7.0\mysql-connector-j-9.7.0.jar" com.schemesathi.cli.Main
```

---

## 2. Database configuration

No credential is written in the source code. Settings are read in this order: **environment variable → `.env` file → default**.

The `.env` file is found in this order:

1. the path in `SCHEMESATHI_ENV_FILE`
2. `schemesathi-cli\.env` (optional; copy `.env.example`)
3. **`..\..\Scheme-Sathi\backend\.env`**, the website's existing file, reused as-is (default)

| Key | Default | Meaning |
|---|---|---|
| `DB_HOST` | `localhost` | MySQL host |
| `DB_PORT` | `3306` | MySQL port (`33999` = the website's scratch server) |
| `DB_NAME` | `scheme_sathi` | Database |
| `DB_USER` | *required* | e.g. `schemesathi_app` (least-privilege account from `database/schema/01_app_user.sql`) |
| `DB_PASSWORD` | *required* | its password |
| `DB_JDBC_PARAMS` | `sslMode=DISABLED&allowPublicKeyRetrieval=true&connectionTimeZone=UTC&characterEncoding=utf8` | Connector/J properties |
| `PASSWORD_HASH_ITERATIONS` | `600000` | must match the website |

> Your `backend\.env` currently points at the scratch server on port 33999. Start it with `scripts\start-scratch-mysql.bat`, or override for the main server for one session only:
> ```bat
> set DB_PORT=3306
> run.bat
> ```

The JDBC URL that is built (and printed at start-up, without the password):

```
jdbc:mysql://localhost:3306/scheme_sathi?sslMode=DISABLED&allowPublicKeyRetrieval=true&connectionTimeZone=UTC&characterEncoding=utf8
```

| Part | Value | Meaning |
|---|---|---|
| protocol | `jdbc` | always `jdbc` |
| sub-protocol | `mysql` | selects the MySQL Connector/J driver |
| host:port | `localhost:3306` | where MySQL listens |
| database | `scheme_sathi` | the website's database |
| properties | `?sslMode=…&…` | driver settings: TLS, time zone, character encoding |

Optional read-only check of the database: `mysql -u root -p scheme_sathi < sql\check-prerequisites.sql`.

---

## 3. Architecture

```
 Java CLI  ──►  JDBC API (java.sql)  ──►  MySQL Connector/J (Type 4 driver)  ──►  MySQL 8.0 / scheme_sathi
 Main / ui       DriverManager, Connection,     com.mysql.cj.jdbc.Driver                (shared with the website)
 services        Statement, PreparedStatement,
 DAOs            ResultSet
```

```
com.schemesathi.cli
├── Main.java                 start-up, connectivity check, main menu, Sign In, Register
├── SelfTest.java             run.bat --self-test (68 automated checks)
├── model/   User, Scheme, EligibilityResult, EligibilityRule, SavedScheme, Option
├── dao/     UserDAO, SchemeDAO, SavedSchemeDAO, LookupDAO        ← all SQL lives here
├── service/ AuthenticationService, EligibilityService, SchemeService, ProfileService, ValidationException
├── util/    DBConnection, ConfigLoader, PasswordUtil, InputValidator
└── ui/      Dashboard (options 1-9), ProfilePrompts, ConsoleUI
```

Rules followed throughout:

- Every DAO method opens its own `Connection` with `DBConnection.getConnection()` (`DriverManager`) inside **try-with-resources**. `Connection`, `Statement`, `PreparedStatement` and `ResultSet` are always closed.
- **`Statement` only for fixed SQL** (scheme count, category summary, loading all schemes and rules). **`PreparedStatement` for everything involving user input.** User input is never concatenated into SQL.
- `executeQuery()` for SELECT and `executeUpdate()` for INSERT/UPDATE/DELETE. Its return value is used (e.g. "0 rows deleted" means the saved scheme was not yours).
- Registration, profile update and password change touch two tables, so each uses one short transaction (`setAutoCommit(false)` / `commit` / `rollback`).

---

## 4. Existing database reused (Phase 1 findings)

| Need | Existing object reused | Notes |
|---|---|---|
| Users / login | `users` (`email` UNIQUE, `password_hash`) | No `username` column exists. **The e-mail is the username**, so the same account works on the website and the CLI |
| Profile | `user_profiles` (1:1, FK `ON DELETE CASCADE`) | age, gender, occupation_code, education_code, annual_family_income, is_minority, has_disability |
| Schemes | `schemes` + `categories`, `departments`, `scheme_benefits`, `eligibility_criteria`, `scheme_documents`/`required_documents` | read-only |
| Eligibility | `eligibility_rules` (attribute, operator, `value_json`, `is_mandatory`, `is_verified`) | already structured, **no text matching** |
| Allowed answers | `attribute_options` (OCCUPATION, GENDER, EDUCATION_LEVEL) | the CLI never hard-codes option lists |
| Saved schemes | `saved_schemes (user_id, scheme_id, created_at)`, PK (user_id, scheme_id) | the suggested `user_saved_schemes` table is **not needed**: same columns, PK prevents duplicates, FKs + triggers already exist |
| Website sessions | `sessions` | rows deleted on password change (signs the account out of the website) |

**No table, column or row of existing data is changed by installing the CLI.** Passwords use the website's exact format, `pbkdf2-sha256$<iterations>$<salt>$<hash>` (PBKDF2-HMAC-SHA256), so CLI and website accounts are interchangeable.

---

## 5. Eligibility method (option 1)

Source: the existing `eligibility_rules` rows (82 rules for the 28 curated schemes). Profile values used: age, occupation, annual family income, minority status, gender, education level and disability. All seven are required at registration. State, social category, area, employment status and BPL status are also used when the website has stored them.

1. Each rule gives **SATISFIED**, **FAILED** or **NO DATA** (no profile value for that attribute). Missing data is never counted as satisfied.
2. Rules in group `default` are separate AND-conditions. Rules sharing another group name are alternatives (OR) and count as one criterion.
3. **Eligibility % = criteria satisfied ÷ criteria stored × 100.** There are no invented weights or hard-coded scores.
4. Status: any **mandatory** criterion FAILED → **NOT ELIGIBLE**. Otherwise any mandatory criterion with NO DATA → **INSUFFICIENT DATA**. Otherwise → **ELIGIBLE**. A scheme with no stored rules shows **N/A / INSUFFICIENT DATA**.
5. Results are sorted by % descending. Ties are ordered ELIGIBLE > INSUFFICIENT DATA > NOT ELIGIBLE, then by name.
6. Each row shows what failed or was missing. Typing its number shows every criterion with the user's own value.

Every results screen states that the percentage is a **recommendation indicator, not official government approval**. All 82 stored rules are flagged `is_verified = FALSE` in your database ("carried over from the legacy matcher"), and the CLI says so.

> **Finding about the website (not changed):** the seed documents `rule_group = 'default'` as AND. The website's `EligibilityEvaluator` treats every rule in the same group as OR alternatives, so with all rules in `default` the website considers one matching rule enough. The CLI follows the seed's documented AND meaning. You may want to review this in the website backend separately.

---

## 6. Menus

```
Main menu: 1 Sign In · 2 Register · 3 Exit
Dashboard: 1 Check My Eligibility · 2 View All Schemes (10 per page, N/P) · 3 Search Schemes
           4 Save a Scheme (by displayed numbers, e.g. "1, 2, 3") · 5 View Saved Schemes (details / remove)
           6 View Scheme Details (by ID) · 7 Update My Profile (eligibility recalculated) · 8 Change Password · 9 Logout
```

- "Save a Scheme" uses the **last list shown in this session** (eligibility results, a page of all schemes, or search results). Invalid, out-of-range and duplicate numbers are reported. The user id always comes from the session.
- Saved schemes show ID, name, current eligibility %, status, category, official URL and saved date.
- Passwords are read without echo when a real console is attached (`Console.readPassword`).

See `docs/sample-output/01-interactive-session.txt` for a full recorded session.

---

## 7. Troubleshooting

| Message | Fix |
|---|---|
| `Cannot connect to the database … Communications link failure` | MySQL is not running or `DB_HOST`/`DB_PORT` is wrong |
| `Access denied for user …` | wrong `DB_USER`/`DB_PASSWORD` |
| `Missing configuration 'DB_USER'` | no `.env` found: set `SCHEMESATHI_ENV_FILE` or the variables |
| `Unknown database 'scheme_sathi'` | run the website's `scripts\setup-db.bat` first |
| `MySQL Connector/J … not on the classpath` | build with `build.bat` (the jar bundles the driver) |
| Garbled `₹` | start through `run.bat` (it sets code page 65001) |

*SchemeSathi CLI is an academic project. Eligibility results are indicative only; final responsibility for decisions rests with the user and the issuing authority.*
