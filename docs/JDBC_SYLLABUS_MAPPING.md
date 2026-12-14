# JDBC Syllabus Mapping — SchemeSathi CLI

Every syllabus topic is implemented in working code. Paths are relative to `src/main/java/com/schemesathi/cli/`. Line numbers refer to the submitted version.

| # | Syllabus topic | File | Class.method (line) | What the code does |
|---|---|---|---|---|
| A | **Relational & SQL concepts** | `dao/SchemeDAO.java` | `SchemeDAO.findCategorySummary()` (48) | `LEFT JOIN` + `GROUP BY` + `COUNT()` over `categories` ↔ `schemes` |
| | | `dao/UserDAO.java` | `UserDAO.findById()` (68) | 3-table `LEFT JOIN` users → user_profiles → states (1:1 and N:1 relationships) |
| | | `dao/SavedSchemeDAO.java` | `SavedSchemeDAO.findByUser()` (71) | M:N junction table `saved_schemes` joined to `schemes` and `categories`, `ORDER BY … DESC` |
| | | `dao/SavedSchemeDAO.java` | `SavedSchemeDAO.save()` (45) | Composite **PRIMARY KEY** (user_id, scheme_id) enforces "no duplicate save"; **FOREIGN KEYs** to users and schemes |
| | | `dao/UserDAO.java` | `UserDAO.register()` (124) | **UNIQUE KEY** `uq_users_email` enforces unique usernames; FK `user_profiles.user_id → users.id` |
| | | `dao/UserDAO.java` | `UserDAO.deleteByUsername()` (265) | `ON DELETE CASCADE` removes the user's profile and saved rows |
| B | **JDBC architecture** | `util/DBConnection.java` | class Javadoc (10-28), `testConnection()` (99) | Java CLI → JDBC API → Connector/J → MySQL. Printed at start-up from `DatabaseMetaData` |
| C | **JDBC drivers** | `util/DBConnection.java` | `DRIVER_CLASS` (32), `loadDriver()` (72) | `com.mysql.cj.jdbc.Driver`, a **Type 4** pure-Java driver. `Class.forName` loads it (JDBC 4 auto-registration also via `META-INF/services`) |
| | | `pom.xml` | `<dependency> mysql-connector-j 9.7.0` | the driver is the only dependency |
| | | `compile-with-javac.bat` | — | driver jar placed on the classpath explicitly |
| D | **JDBC URL** | `util/DBConnection.java` | `init()` (54) | builds `jdbc:mysql://HOST:PORT/DATABASE?properties` from configuration. `safeUrl()` (89) prints it without credentials |
| E | **DriverManager** | `util/DBConnection.java` | `getConnection()` (83) | `DriverManager.getConnection(url, user, password)` |
| | | `util/DBConnection.java` | `shutdown()` (118) | `DriverManager.getDrivers()` / `deregisterDriver()` on exit |
| F | **Connection** | `util/DBConnection.java` | `getConnection()` (83), `testConnection()` (99) | creates the `Connection`. `getMetaData()`, `getCatalog()` |
| | | `dao/UserDAO.java` | `register()` (124), `updateProfile()` (178), `changePassword()` (220) | `setAutoCommit(false)`, `commit()`, `rollback()` on one Connection |
| G | **Statement** (static SQL only) | `dao/SchemeDAO.java` | `countActiveSchemes()` (35) | `con.createStatement()` + `executeQuery("SELECT COUNT(*) FROM schemes WHERE is_active = TRUE")` |
| | | `dao/SchemeDAO.java` | `findCategorySummary()` (48), `findAllActive()` (67), `findRulesOfActiveSchemes()` (83) | fixed SQL text, no user input |
| H | **PreparedStatement** | `dao/UserDAO.java` | `findByUsername()` (46) | login lookup `WHERE email = ?` |
| | | `dao/SchemeDAO.java` | `searchByName()` (139), `findPage()` (113), `findDetailsById()` (179) | search, pagination, details |
| | | `dao/SavedSchemeDAO.java` | `isSaved()` (25), `save()` (45), `remove()` (60), `findByUser()` (71) | all saved-scheme SQL |
| | | `dao/LookupDAO.java` | `findOptions()` (20) | option lists |
| I | **executeQuery()** | `dao/UserDAO.java` | `findByUsername()` (46) | **login verification** |
| | | `dao/SchemeDAO.java` | `findAllActive()` (67), `findPage()` (113), `searchByName()` (139) | **scheme retrieval** |
| | | `dao/SavedSchemeDAO.java` | `findByUser()` (71) | **saved scheme retrieval** |
| J | **executeUpdate()** | `dao/UserDAO.java` | `register()` (124) | INSERT users + user_profiles. Checks the returned row count |
| | | `dao/UserDAO.java` | `updateProfile()` (178), `updateLastLogin()` (164) | UPDATE |
| | | `dao/UserDAO.java` | `changePassword()` (220) | UPDATE `password_hash` + DELETE website sessions. Returns rows deleted |
| | | `dao/SavedSchemeDAO.java` | `save()` (45) INSERT, `remove()` (60) DELETE | `remove()` returning 0 = "not your row" |
| K | **Parameter binding** | `dao/UserDAO.java` | `findByUsername()` (46) | `setString` |
| | | `dao/UserDAO.java` | `bindProfile()` (282) | `setInt` (age), **`setDouble`** (income), `setBoolean` (minority/disability), `setString` (codes), **`setNull`** with `java.sql.Types` |
| | | `dao/SchemeDAO.java` | `findPage()` (113) | `setInt` for `LIMIT ? OFFSET ?` |
| | | `dao/SavedSchemeDAO.java` | `save()` (45), `remove()` (60) | **`setLong`** for BIGINT ids |
| | | `dao/UserDAO.java` | `findById()` (68) | ResultSet getters + `wasNull()` to read SQL NULL |
| | | `dao/UserDAO.java` | `register()` (124) | `Statement.RETURN_GENERATED_KEYS` + `getGeneratedKeys()` |
| L | **Secure SQL** | `dao/UserDAO.java` | `findByUsername()` (46) | `' OR '1'='1` is bound as data, so login fails (tested) |
| | | `dao/SchemeDAO.java` + `util/InputValidator.java` | `searchByName()` (139) + `escapeLike()` (227) | `LIKE ? ESCAPE '!'`. Wildcards in user text are matched literally |
| | | `util/PasswordUtil.java` | `hash()` (42), `verify()` (57) | PBKDF2-HMAC-SHA256 with salt, constant-time compare. **No plain-text passwords** |
| | | `service/AuthenticationService.java` | `login()` (75) | same message for unknown user and wrong password |
| | | `service/SchemeService.java` | `saveSchemes()` (94), `removeSaved()` (132) | user id taken from the session, never from input |
| | | `util/ConfigLoader.java` | `get()` / `require()` | credentials from environment / `.env`, never hard-coded or printed |
| M | **Resource management** | every DAO method | e.g. `SchemeDAO.countActiveSchemes()` (35) | `try (Connection …; Statement …; ResultSet …)` closes all three automatically |
| | | `dao/SchemeDAO.java` | `findDetailsById()` (179) | one Connection, four nested try-with-resources PreparedStatement/ResultSet blocks |
| | | `Main.java` | `main()` `finally` block | `DBConnection.shutdown()` + `Scanner.close()` on Exit |

## How each requirement is shown in a running program

| Requirement | Where to see it |
|---|---|
| Driver, URL, DriverManager, Connection | start-up banner: `JDBC stack : Java CLI -> JDBC API 4.2 -> MySQL Connector/J … -> MySQL 8.0…` |
| Statement | Dashboard → 2 View All Schemes (category summary and page count) |
| PreparedStatement + executeQuery | Main → 1 Sign In. Dashboard → 3 Search |
| executeUpdate | Main → 2 Register. Dashboard → 4 Save, 5 → Remove, 7 Update, 8 Change password |
| Parameter binding (setInt/setDouble/setBoolean/setNull/setLong) | Register / Update profile, pagination, save/remove |
| Secure SQL | `run.bat --self-test`, section "SQL injection prevention" |
| Resource handling | every DAO method. Exit prints "Database resources released" |
