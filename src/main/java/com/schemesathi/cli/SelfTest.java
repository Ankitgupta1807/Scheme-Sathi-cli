package com.schemesathi.cli;

import com.schemesathi.cli.dao.LookupDAO;
import com.schemesathi.cli.dao.SavedSchemeDAO;
import com.schemesathi.cli.dao.SchemeDAO;
import com.schemesathi.cli.dao.UserDAO;
import com.schemesathi.cli.model.EligibilityResult;
import com.schemesathi.cli.model.EligibilityResult.Outcome;
import com.schemesathi.cli.model.EligibilityResult.Status;
import com.schemesathi.cli.model.EligibilityRule;
import com.schemesathi.cli.model.SavedScheme;
import com.schemesathi.cli.model.Scheme;
import com.schemesathi.cli.model.User;
import com.schemesathi.cli.service.AuthenticationService;
import com.schemesathi.cli.service.EligibilityService;
import com.schemesathi.cli.service.ProfileService;
import com.schemesathi.cli.service.SchemeService;
import com.schemesathi.cli.service.SchemeService.SaveOutcome;
import com.schemesathi.cli.service.SchemeService.SaveReport;
import com.schemesathi.cli.service.ValidationException;
import com.schemesathi.cli.ui.Dashboard;
import com.schemesathi.cli.util.DBConnection;
import com.schemesathi.cli.util.InputValidator;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

/**
 * Automated end-to-end tests against the configured MySQL database:
 *   run.bat --self-test
 *
 * Uses only temporary accounts it creates itself (cli.selftest.*@example.com) and deletes
 * them at the end; their saved_schemes / user_profiles / sessions rows are removed by
 * ON DELETE CASCADE. Existing users, schemes and rules are only READ.
 */
public final class SelfTest {

    private static int passed;
    private static int failed;
    private static final List<String> FAILURES = new ArrayList<>();

    private final UserDAO userDAO = new UserDAO();
    private final SchemeDAO schemeDAO = new SchemeDAO();
    private final SavedSchemeDAO savedDAO = new SavedSchemeDAO();
    private final LookupDAO lookupDAO = new LookupDAO();
    private final AuthenticationService auth = new AuthenticationService(userDAO);
    private final ProfileService profiles = new ProfileService(userDAO, lookupDAO);
    private final EligibilityService eligibility = new EligibilityService(schemeDAO);
    private final SchemeService schemes = new SchemeService(schemeDAO, savedDAO, eligibility);

    private final String stamp = String.valueOf(System.currentTimeMillis());
    private final String userA = "cli.selftest." + stamp + ".a@example.com";
    private final String userB = "cli.selftest." + stamp + ".b@example.com";
    private static final String PASSWORD = "Test@12345";
    private static final String NEW_PASSWORD = "Changed@6789";

    private SelfTest() {
    }

    /** @return number of failed checks */
    public static int run() {
        System.out.println("SchemeSathi CLI - self-test");
        System.out.println("===========================");
        SelfTest t = new SelfTest();
        try {
            t.all();
        } catch (Exception e) {
            fail("Unexpected exception: " + e);
        } finally {
            t.cleanup();
        }
        System.out.println("===========================");
        System.out.println("RESULT: " + passed + " passed, " + failed + " failed");
        for (String f : FAILURES) {
            System.out.println("  FAILED: " + f);
        }
        return failed;
    }

    private void all() throws Exception {
        // ---------------------------------------------------------------- 1. connectivity
        section("Database connectivity (DriverManager / Connection)");
        try {
            String info = DBConnection.testConnection();
            System.out.println(indent(info));
            pass("Connected through MySQL Connector/J");
        } catch (Exception e) {
            fail("Cannot connect: " + e.getMessage());
            return;    // nothing else can run
        }

        section("Database connection failure is reported as SQLException");
        try (java.sql.Connection con = DriverManager.getConnection(
                "jdbc:mysql://127.0.0.1:1/scheme_sathi?connectTimeout=2000", "nobody", "wrong")) {
            fail("Connection to a closed port unexpectedly succeeded (" + con.getCatalog() + ")");
        } catch (SQLException e) {
            pass("Unreachable server -> SQLException (SQLState " + e.getSQLState() + ")");
        }

        // ---------------------------------------------------------------- 2. registration
        section("User registration (PreparedStatement + executeUpdate)");
        int schemeCount = schemeDAO.countActiveSchemes();
        long idA = auth.register(newProfile("Self Test A", userA, 22, "STUDENT", 200000.0, false,
                "FEMALE", "UNDERGRADUATE", false), PASSWORD.toCharArray(), PASSWORD.toCharArray());
        check(idA > 0, "Registered temporary user A (id " + idA + ")");
        User loadedA = userDAO.findById(idA);
        check(loadedA != null && loadedA.isProfileExists() && Integer.valueOf(22).equals(loadedA.getAge())
                        && "STUDENT".equals(loadedA.getOccupationCode()) && Boolean.FALSE.equals(loadedA.getMinority()),
                "users + user_profiles rows stored and read back");
        String hash = userDAO.findPasswordHash(idA);
        check(hash != null && hash.startsWith("pbkdf2-sha256$") && !hash.contains(PASSWORD),
                "Password stored as PBKDF2 hash, not plain text");

        section("Duplicate username validation");
        expectValidation(() -> auth.register(newProfile("Dup", userA.toUpperCase(), 30, "FARMER", 1.0, false, "MALE",
                "BELOW_10", false), PASSWORD.toCharArray(), PASSWORD.toCharArray()), "already registered",
                "Same username (different case) rejected");

        section("Registration input validation");
        expectValidation(() -> auth.register(newProfile("  ", "x." + stamp + "@example.com", 30, "FARMER", 1.0, false,
                "MALE", "BELOW_10", false), PASSWORD.toCharArray(), PASSWORD.toCharArray()), "Name", "Empty name rejected");
        expectValidation(() -> auth.register(newProfile("Neg Income", "y." + stamp + "@example.com", 30, "FARMER", -5.0,
                false, "MALE", "BELOW_10", false), PASSWORD.toCharArray(), PASSWORD.toCharArray()), "negative",
                "Negative income rejected");
        expectValidation(() -> auth.register(newProfile("Mismatch", "z." + stamp + "@example.com", 30, "FARMER", 1.0,
                false, "MALE", "BELOW_10", false), PASSWORD.toCharArray(), "Other@12345".toCharArray()), "match",
                "Password/confirm mismatch rejected");
        check(!userDAO.usernameExists("x." + stamp + "@example.com") && !userDAO.usernameExists("z." + stamp + "@example.com"),
                "Rejected registrations wrote nothing");
        checkThrows(() -> InputValidator.parseAge("abc"), "Non-numeric age rejected");
        checkThrows(() -> InputValidator.parseAge("0"), "Age 0 rejected");
        checkThrows(() -> InputValidator.parseIncome("-1"), "Negative income string rejected");

        // ---------------------------------------------------------------- 3. login
        section("Login (executeQuery + password verification)");
        User a = auth.login(userA, PASSWORD.toCharArray());
        check(a != null && a.getId() == idA && a.getPasswordHash() == null, "Valid credentials accepted; hash not kept in session");
        expectValidation(() -> auth.login(userA, "Wrong@pass1".toCharArray()), AuthenticationService.INVALID_CREDENTIALS,
                "Invalid password rejected");
        expectValidation(() -> auth.login("nobody." + stamp + "@example.com", PASSWORD.toCharArray()),
                AuthenticationService.INVALID_CREDENTIALS, "Unknown username rejected with the same message");

        section("SQL injection prevention");
        expectValidation(() -> auth.login("' OR '1'='1", "' OR '1'='1".toCharArray()),
                AuthenticationService.INVALID_CREDENTIALS, "Login: ' OR '1'='1 does not bypass authentication");
        expectValidation(() -> auth.login(userA + "' -- ", "anything".toCharArray()),
                AuthenticationService.INVALID_CREDENTIALS, "Login: comment-out attack does not bypass the password");
        check(schemes.search("' OR 1=1 -- ").isEmpty(), "Search: ' OR 1=1 -- returns no rows (treated as text)");
        check(schemes.search("%").size() <= countNamesContaining("%"), "Search: '%' is matched literally, not as wildcard");
        try {
            schemes.search("x'; DROP TABLE schemes; --");
            pass("Search: stacked DROP TABLE text is harmless");
        } catch (SQLException e) {
            fail("Search with injection text raised SQLException: " + e.getMessage());
        }
        check(schemeDAO.countActiveSchemes() == schemeCount, "schemes table unchanged after injection attempts");

        // ---------------------------------------------------------------- 4. schemes
        section("Scheme retrieval (Statement) and pagination (PreparedStatement)");
        check(schemeCount > 0, "Active schemes in database: " + schemeCount);
        List<Scheme> page1 = schemes.page(1);
        check(page1.size() == Math.min(SchemeService.PAGE_SIZE, schemeCount), "Page 1 has " + page1.size() + " rows");
        if (schemeCount > SchemeService.PAGE_SIZE) {
            List<Scheme> page2 = schemes.page(2);
            check(!page2.isEmpty() && page2.get(0).getId() != page1.get(0).getId(), "Page 2 shows different schemes");
        }
        check(!schemes.categorySummary().isEmpty(), "Category summary (Statement + GROUP BY) returned rows");
        Scheme details = schemes.details(page1.get(0).getId());
        check(details != null && details.getName() != null, "Scheme details loaded for id " + page1.get(0).getId());
        check(schemes.details(-1) == null, "Unknown scheme id returns no details");

        section("Scheme searching (LIKE ? with parameter binding)");
        String word = firstWord(page1.get(0).getName());
        List<Scheme> found = schemes.search(word.toLowerCase());
        boolean allMatch = !found.isEmpty();
        for (Scheme s : found) {
            String hay = (s.getName() + " " + (s.getShortName() == null ? "" : s.getShortName())).toLowerCase();
            allMatch &= hay.contains(word.toLowerCase());
        }
        check(allMatch, "Search '" + word.toLowerCase() + "' found " + found.size() + " matching scheme(s), case-insensitive");
        check(schemes.search("zzqqxx-no-such-scheme").isEmpty(), "Search with no match returns empty list");
        expectValidation(() -> schemes.search("   "), "type part", "Empty search rejected");

        // ---------------------------------------------------------------- 5. eligibility
        section("Eligibility calculation and descending sort");
        List<EligibilityResult> results = eligibility.checkAll(a);
        check(results.size() == schemeCount, "One result per active scheme (" + results.size() + ")");
        boolean sorted = true;
        boolean rangeOk = true;
        for (int i = 0; i < results.size(); i++) {
            Integer p = results.get(i).getPercentage();
            rangeOk &= (p == null || (p >= 0 && p <= 100));
            if (i > 0) {
                int prev = results.get(i - 1).getPercentage() == null ? -1 : results.get(i - 1).getPercentage();
                int cur = p == null ? -1 : p;
                sorted &= prev >= cur;
            }
        }
        check(sorted, "Results sorted by eligibility % descending");
        check(rangeOk, "Every percentage is between 0 and 100 (or N/A)");
        boolean statusConsistent = true;
        for (EligibilityResult r : results) {
            boolean hasMandatoryFail = false;
            boolean hasMandatoryUnknown = false;
            for (EligibilityResult.CriterionCheck c : r.getChecks()) {
                hasMandatoryFail |= c.isMandatory() && c.getOutcome() == Outcome.FAILED;
                hasMandatoryUnknown |= c.isMandatory() && c.getOutcome() == Outcome.INSUFFICIENT_DATA;
            }
            Status expected = hasMandatoryFail ? Status.NOT_ELIGIBLE
                    : hasMandatoryUnknown ? Status.INSUFFICIENT_DATA : Status.ELIGIBLE;
            statusConsistent &= expected == r.getStatus();
        }
        check(statusConsistent, "Status of every DB result follows its mandatory criteria");
        printTop(results, 5);

        section("Mandatory eligibility failure (rule logic)");
        Scheme demo = new Scheme();
        demo.setId(-1);
        demo.setName("Rule-logic test (not a real scheme)");
        List<EligibilityRule> rules = Arrays.asList(
                new EligibilityRule(-1, "default", "AGE", "BETWEEN", "[18, 60]", true, false, "Age 18-60"),
                new EligibilityRule(-1, "default", "ANNUAL_INCOME", "LTE", "250000", true, false, "Income <= 2.5L"),
                new EligibilityRule(-1, "default", "OCCUPATION", "IN", "[\"FARMER\"]", true, false, "Farmer"),
                new EligibilityRule(-1, "default", "IS_MINORITY", "IS_TRUE", "true", true, false, "Minority"));
        Map<String, Object> ans = new HashMap<>();
        ans.put("AGE", 30);
        ans.put("ANNUAL_INCOME", 100000.0);
        ans.put("OCCUPATION", "STUDENT");
        ans.put("IS_MINORITY", Boolean.TRUE);
        EligibilityResult r1 = EligibilityService.evaluate(demo, rules, ans);
        check(r1.getStatus() == Status.NOT_ELIGIBLE && r1.getPercentage() == 75,
                "3 of 4 met but mandatory Occupation failed -> NOT ELIGIBLE at 75%");
        ans.put("OCCUPATION", "FARMER");
        EligibilityResult r2 = EligibilityService.evaluate(demo, rules, ans);
        check(r2.getStatus() == Status.ELIGIBLE && r2.getPercentage() == 100, "All mandatory met -> ELIGIBLE at 100%");
        ans.remove("IS_MINORITY");
        EligibilityResult r3 = EligibilityService.evaluate(demo, rules, ans);
        check(r3.getStatus() == Status.INSUFFICIENT_DATA && r3.getPercentage() == 75,
                "Missing value -> INSUFFICIENT DATA (not counted as met)");
        EligibilityResult r4 = EligibilityService.evaluate(demo, new ArrayList<>(), ans);
        check(r4.getStatus() == Status.INSUFFICIENT_DATA && r4.getPercentage() == null,
                "No stored rules -> INSUFFICIENT DATA with N/A percentage");
        List<EligibilityRule> orRules = Arrays.asList(
                new EligibilityRule(-1, "occ", "OCCUPATION", "IN", "[\"FARMER\"]", true, true, "Farmer"),
                new EligibilityRule(-1, "occ", "OCCUPATION", "IN", "[\"WORKER\"]", true, true, "Worker"));
        Map<String, Object> worker = new HashMap<>();
        worker.put("OCCUPATION", "WORKER");
        EligibilityResult r5 = EligibilityService.evaluate(demo, orRules, worker);
        check(r5.getStatus() == Status.ELIGIBLE && r5.getConditionsTotal() == 1,
                "Rules sharing a named group are alternatives (OR) and count as one criterion");
        List<EligibilityResult> sortMe = new ArrayList<>(Arrays.asList(r4, r1, r2, r3));
        EligibilityService.sortDescending(sortMe);
        check(sortMe.get(0) == r2 && sortMe.get(sortMe.size() - 1) == r4,
                "Sort: 100% first, N/A last, ties ordered ELIGIBLE > INSUFFICIENT > NOT ELIGIBLE");
        check(sortMe.get(1) == r3 && sortMe.get(2) == r1, "Tie at 75%: INSUFFICIENT DATA ranked above NOT ELIGIBLE");

        // ---------------------------------------------------------------- 6. saved schemes
        section("Saving schemes (multiple selection)");
        List<Scheme> pick = new ArrayList<>();
        for (int i = 0; i < Math.min(3, results.size()); i++) {
            Scheme s = new Scheme();
            s.setId(results.get(i).getSchemeId());
            s.setName(results.get(i).getSchemeName());
            pick.add(s);
        }
        List<Integer> numbers = InputValidator.parseNumberList("1, 2,3, 2", 3);
        check(numbers.equals(Arrays.asList(1, 2, 3)), "Input '1, 2,3, 2' parsed to [1, 2, 3] (duplicates ignored)");
        checkThrows(() -> InputValidator.parseNumberList("1, 9", 3), "Out-of-range scheme number rejected");
        checkThrows(() -> InputValidator.parseNumberList("one", 3), "Non-numeric scheme number rejected");
        List<SaveReport> first = schemes.saveSchemes(idA, pick);
        check(countOutcome(first, SaveOutcome.SAVED) == pick.size(), "Saved " + pick.size() + " scheme(s)");

        section("Duplicate saving prevention");
        List<SaveReport> again = schemes.saveSchemes(idA, pick);
        check(countOutcome(again, SaveOutcome.ALREADY_SAVED) == pick.size(), "Second save reported ALREADY SAVED");
        try {
            savedDAO.save(idA, pick.get(0).getId());
            fail("Direct duplicate INSERT was accepted");
        } catch (SQLIntegrityConstraintViolationException e) {
            pass("Primary key (user_id, scheme_id) blocks a direct duplicate INSERT");
        }

        section("Viewing saved schemes");
        List<SavedScheme> saved = schemes.savedSchemes(a);
        check(saved.size() == pick.size(), "Saved list has " + saved.size() + " row(s)");
        boolean complete = true;
        for (SavedScheme s : saved) {
            complete &= s.getSavedAt() != null && s.getSchemeName() != null && s.getEligibilityStatus() != null;
        }
        check(complete, "Each saved row has name, category, status/percentage and saved_at");

        section("Ownership: users cannot see or delete another user's saved schemes");
        long idB = auth.register(newProfile("Self Test B", userB, 65, "SENIOR_CITIZEN", 50000.0, false, "MALE",
                "BELOW_10", false), PASSWORD.toCharArray(), PASSWORD.toCharArray());
        User b = userDAO.findById(idB);
        check(schemes.savedSchemes(b).isEmpty(), "User B sees none of user A's saved schemes");
        check(!schemes.removeSaved(idB, pick.get(0).getId()), "User B cannot delete user A's saved scheme");
        check(schemes.savedSchemes(a).size() == pick.size(), "User A's saved schemes untouched");

        section("Removing saved schemes");
        check(schemes.removeSaved(idA, pick.get(0).getId()), "Removed one saved scheme");
        check(!schemes.removeSaved(idA, pick.get(0).getId()), "Removing it again affects 0 rows");
        check(schemes.savedSchemes(a).size() == pick.size() - 1, "Saved list shrank by one");

        // ---------------------------------------------------------------- 7. profile + password
        section("Profile update and recalculated eligibility");
        User changed = userDAO.findById(idA);
        changed.setName("Self Test A Updated");
        changed.setAge(45);
        changed.setOccupationCode("FARMER");
        changed.setAnnualIncome(90000.0);
        changed.setMinority(true);
        User updated = profiles.updateProfile(changed);
        check("Self Test A Updated".equals(updated.getName()) && Integer.valueOf(45).equals(updated.getAge())
                && "FARMER".equals(updated.getOccupationCode()) && Boolean.TRUE.equals(updated.getMinority())
                && Double.valueOf(90000.0).equals(updated.getAnnualIncome()), "Name and profile updated in MySQL");
        List<EligibilityResult> after = eligibility.checkAll(updated);
        check(!sameRanking(results, after), "Eligibility recalculated with the new profile (ranking changed)");
        User bad = userDAO.findById(idA);
        bad.setAge(500);
        expectValidation(() -> profiles.updateProfile(bad), "Age", "Invalid age on update rejected");
        User badCode = userDAO.findById(idA);
        badCode.setOccupationCode("ASTRONAUT");
        expectValidation(() -> profiles.updateProfile(badCode), "not a valid", "Unknown occupation code rejected");

        section("Password change");
        expectValidation(() -> auth.changePassword(idA, "Wrong@pass1".toCharArray(), NEW_PASSWORD.toCharArray(),
                NEW_PASSWORD.toCharArray()), "Current password is incorrect", "Wrong current password rejected");
        expectValidation(() -> auth.changePassword(idA, PASSWORD.toCharArray(), "short".toCharArray(),
                "short".toCharArray()), "at least", "Too-short new password rejected");
        auth.changePassword(idA, PASSWORD.toCharArray(), NEW_PASSWORD.toCharArray(), NEW_PASSWORD.toCharArray());
        check(auth.login(userA, NEW_PASSWORD.toCharArray()) != null, "Login works with the new password");
        expectValidation(() -> auth.login(userA, PASSWORD.toCharArray()), AuthenticationService.INVALID_CREDENTIALS,
                "Old password no longer works");

        // ---------------------------------------------------------------- 8. menus / logout
        section("Invalid menu input and logout (scripted dashboard session)");
        String out = runDashboard(updated, "abc\n0\n10\n\n9\n");
        check(out.contains("Invalid choice 'abc'") && out.contains("Invalid choice '0'") && out.contains("Invalid choice '10'"),
                "Non-numeric and out-of-range menu choices are rejected and re-prompted");
        check(out.contains("DASHBOARD") && countOccurrences(out, "Enter your choice:") == 5,
                "Logout (9) ends the dashboard session and returns to the caller (main menu)");
        String out2 = runDashboard(updated, "4\n9\n");
        check(out2.contains("no list to save from"), "Fresh session after logout has no remembered scheme list");
    }

    // ==================================================================== helpers

    private static User newProfile(String name, String email, int age, String occupation, double income, boolean minority,
                                   String gender, String education, boolean disability) {
        User u = new User();
        u.setName(name);
        u.setEmail(email);
        u.setAge(age);
        u.setOccupationCode(occupation);
        u.setAnnualIncome(income);
        u.setMinority(minority);
        u.setGender(gender);
        u.setEducationCode(education);
        u.setDisability(disability);
        return u;
    }

    private String runDashboard(User user, String script) {
        PrintStream original = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
        try {
            new Dashboard(new Scanner(script), user, auth, profiles, eligibility, schemes).run();
        } catch (RuntimeException e) {
            System.setOut(original);
            fail("Dashboard script threw " + e);
        } finally {
            System.setOut(original);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }

    private void cleanup() {
        section("Cleanup of temporary accounts");
        try {
            int removed = userDAO.deleteByUsername(userA) + userDAO.deleteByUsername(userB);
            check(!userDAO.usernameExists(userA) && !userDAO.usernameExists(userB),
                    "Deleted " + removed + " temporary account(s); their profiles/saved rows cascade-deleted");
        } catch (SQLException e) {
            fail("Cleanup failed: " + e.getMessage() + " - delete users " + userA + " / " + userB + " manually");
        }
    }

    private int countNamesContaining(String fragment) throws SQLException {
        int n = 0;
        for (Scheme s : schemeDAO.findAllActive()) {
            String hay = s.getName() + " " + (s.getShortName() == null ? "" : s.getShortName());
            if (hay.contains(fragment)) {
                n++;
            }
        }
        return n;
    }

    private static boolean sameRanking(List<EligibilityResult> x, List<EligibilityResult> y) {
        if (x.size() != y.size()) {
            return false;
        }
        for (int i = 0; i < x.size(); i++) {
            if (x.get(i).getSchemeId() != y.get(i).getSchemeId()
                    || !String.valueOf(x.get(i).getPercentage()).equals(String.valueOf(y.get(i).getPercentage()))) {
                return false;
            }
        }
        return true;
    }

    private static long countOutcome(List<SaveReport> reports, SaveOutcome o) {
        long n = 0;
        for (SaveReport r : reports) {
            if (r.getOutcome() == o) {
                n++;
            }
        }
        return n;
    }

    private static int countOccurrences(String text, String part) {
        int n = 0;
        int i = text.indexOf(part);
        while (i >= 0) {
            n++;
            i = text.indexOf(part, i + part.length());
        }
        return n;
    }

    private static String firstWord(String name) {
        for (String w : name.split("[^A-Za-z]+")) {
            if (w.length() >= 4) {
                return w;
            }
        }
        return name.substring(0, Math.min(3, name.length()));
    }

    private static void printTop(List<EligibilityResult> results, int n) {
        for (int i = 0; i < Math.min(n, results.size()); i++) {
            EligibilityResult r = results.get(i);
            System.out.println("      " + (i + 1) + ". " + r.getSchemeName() + " - "
                    + (r.getPercentage() == null ? "N/A" : r.getPercentage() + "%") + " " + r.getStatus().label());
        }
    }

    private static String indent(String s) {
        return "      " + s.replace(System.lineSeparator(), System.lineSeparator() + "      ");
    }

    // -------- tiny assertion helpers

    private interface Action {
        Object run() throws Exception;
    }

    private static void expectValidation(Action action, String messagePart, String label) {
        try {
            action.run();
            fail(label + " (no error was raised)");
        } catch (ValidationException e) {
            if (e.getMessage().toLowerCase().contains(messagePart.toLowerCase())) {
                pass(label + "  -> \"" + e.getMessage() + "\"");
            } else {
                fail(label + " (unexpected message: " + e.getMessage() + ")");
            }
        } catch (Exception e) {
            fail(label + " (unexpected " + e + ")");
        }
    }

    private static void checkThrows(Action action, String label) {
        try {
            action.run();
            fail(label + " (accepted)");
        } catch (IllegalArgumentException e) {
            pass(label + "  -> \"" + e.getMessage() + "\"");
        } catch (Exception e) {
            fail(label + " (unexpected " + e + ")");
        }
    }

    private static void section(String title) {
        System.out.println();
        System.out.println("## " + title);
    }

    private static void check(boolean ok, String label) {
        if (ok) {
            pass(label);
        } else {
            fail(label);
        }
    }

    private static void pass(String label) {
        passed++;
        System.out.println("  [PASS] " + label);
    }

    private static void fail(String label) {
        failed++;
        FAILURES.add(label);
        System.out.println("  [FAIL] " + label);
    }
}
