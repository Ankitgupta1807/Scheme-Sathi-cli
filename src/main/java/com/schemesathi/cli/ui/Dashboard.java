package com.schemesathi.cli.ui;

import com.schemesathi.cli.model.EligibilityResult;
import com.schemesathi.cli.model.EligibilityResult.CriterionCheck;
import com.schemesathi.cli.model.EligibilityResult.Outcome;
import com.schemesathi.cli.model.Option;
import com.schemesathi.cli.model.SavedScheme;
import com.schemesathi.cli.model.Scheme;
import com.schemesathi.cli.model.User;
import com.schemesathi.cli.service.AuthenticationService;
import com.schemesathi.cli.service.EligibilityService;
import com.schemesathi.cli.service.ProfileService;
import com.schemesathi.cli.service.SchemeService;
import com.schemesathi.cli.service.SchemeService.SaveReport;
import com.schemesathi.cli.service.ValidationException;
import com.schemesathi.cli.util.InputValidator;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;

/**
 * The signed-in user's dashboard. Holds the session: the current user and the last list of
 * schemes shown (so "Save a Scheme" can use the displayed numbers). Logout discards both.
 */
public class Dashboard {

    private final Scanner in;
    private final AuthenticationService authService;
    private final ProfileService profileService;
    private final EligibilityService eligibilityService;
    private final SchemeService schemeService;

    // ---- session state (cleared on logout)
    private User currentUser;
    private List<Scheme> lastShown = new ArrayList<>();
    private String lastShownTitle = "";

    public Dashboard(Scanner in, User user, AuthenticationService authService, ProfileService profileService,
                     EligibilityService eligibilityService, SchemeService schemeService) {
        this.in = in;
        this.currentUser = user;
        this.authService = authService;
        this.profileService = profileService;
        this.eligibilityService = eligibilityService;
        this.schemeService = schemeService;
    }

    public void run() {
        warnIfProfileIncomplete();
        while (currentUser != null) {
            ConsoleUI.heading("DASHBOARD - " + currentUser.getName() + " (" + currentUser.getEmail() + ")");
            System.out.println("1. Check My Eligibility");
            System.out.println("2. View All Schemes");
            System.out.println("3. Search Schemes");
            System.out.println("4. Save a Scheme");
            System.out.println("5. View Saved Schemes");
            System.out.println("6. View Scheme Details");
            System.out.println("7. Update My Profile");
            System.out.println("8. Change Password");
            System.out.println("9. Logout");
            int choice = InputValidator.readMenuChoice(in, "Enter your choice: ", 1, 9);
            try {
                switch (choice) {
                    case 1: checkEligibility(); break;
                    case 2: viewAllSchemes(); break;
                    case 3: searchSchemes(); break;
                    case 4: saveFromLastList(); break;
                    case 5: viewSavedSchemes(); break;
                    case 6: viewSchemeDetailsById(); break;
                    case 7: updateProfile(); break;
                    case 8: changePassword(); break;
                    default: logout(); break;
                }
            } catch (SQLException e) {
                ConsoleUI.printDatabaseError(e);
            }
        }
    }

    // ================================================================== 1. eligibility

    private void checkEligibility() throws SQLException {
        warnIfProfileIncomplete();
        List<EligibilityResult> results = eligibilityService.checkAll(currentUser);
        ConsoleUI.heading("ELIGIBILITY RESULTS");
        printProfileLine();
        System.out.println(ConsoleUI.pad("No.", 5) + ConsoleUI.pad("Scheme Name", 52) + ConsoleUI.padLeft("Eligibility", 11)
                + "  " + "Status");
        ConsoleUI.rule();
        List<Scheme> shown = new ArrayList<>();
        int eligible = 0;
        int notEligible = 0;
        int insufficient = 0;
        for (int i = 0; i < results.size(); i++) {
            EligibilityResult r = results.get(i);
            String pct = r.getPercentage() == null ? "N/A" : r.getPercentage() + "%";
            System.out.println(ConsoleUI.pad((i + 1) + ".", 5) + ConsoleUI.pad(r.getSchemeName(), 52)
                    + ConsoleUI.padLeft(pct, 11) + "  " + r.getStatus().label());
            System.out.println("     " + ConsoleUI.truncate(summary(r), ConsoleUI.WIDTH - 5));
            switch (r.getStatus()) {
                case ELIGIBLE: eligible++; break;
                case NOT_ELIGIBLE: notEligible++; break;
                default: insufficient++; break;
            }
            Scheme s = new Scheme();
            s.setId(r.getSchemeId());
            s.setName(r.getSchemeName());
            shown.add(s);
        }
        ConsoleUI.rule();
        System.out.println("Eligible: " + eligible + "   Insufficient data: " + insufficient + "   Not eligible: " + notEligible
                + "   (total " + results.size() + " schemes)");
        printEligibilityLegend(results);
        remember(shown, "Eligibility results");

        while (true) {
            String s = InputValidator.readLine(in,
                    "Enter a result number for the full explanation, S to save schemes, or press Enter for the dashboard: ");
            if (s.isEmpty()) {
                return;
            }
            if (s.equalsIgnoreCase("S")) {
                saveFromList(shown);
                continue;
            }
            Integer n = parseIndex(s, results.size());
            if (n != null) {
                printExplanation(results.get(n - 1), codeLabels());
            }
        }
    }

    private static String summary(EligibilityResult r) {
        if (r.getPercentage() == null) {
            return "No structured rules stored - check the official criteria (option 6).";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(r.getConditionsMet()).append(" of ").append(r.getConditionsTotal())
                .append(r.getConditionsTotal() == 1 ? " criterion met" : " criteria met");
        List<String> failed = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (CriterionCheck c : r.getChecks()) {
            if (c.getOutcome() == Outcome.FAILED) {
                failed.add(c.getDescription());
            } else if (c.getOutcome() == Outcome.INSUFFICIENT_DATA) {
                missing.add(c.getDescription());
            }
        }
        if (!failed.isEmpty()) {
            sb.append(" | Failed: ").append(String.join("; ", failed));
        }
        if (!missing.isEmpty()) {
            sb.append(" | No data: ").append(String.join("; ", missing));
        }
        return sb.toString();
    }

    /** Option code -> label (e.g. STUDENT -> Student) for occupation, gender and education. */
    private Map<String, String> codeLabels() throws SQLException {
        Map<String, String> labels = new HashMap<>();
        for (String attribute : new String[] {ProfileService.OCCUPATION, ProfileService.GENDER, ProfileService.EDUCATION}) {
            for (Option o : profileService.options(attribute)) {
                labels.put(o.getCode(), o.getLabel());
            }
        }
        return labels;
    }

    private void printExplanation(EligibilityResult r, Map<String, String> labels) {
        ConsoleUI.heading("WHY? - " + r.getSchemeName());
        System.out.println("Status     : " + r.getStatus().label());
        System.out.println("Eligibility: " + (r.getPercentage() == null ? "N/A" : r.getPercentage() + "% ("
                + r.getConditionsMet() + " of " + r.getConditionsTotal() + " stored criteria met)"));
        for (CriterionCheck c : r.getChecks()) {
            String tag;
            switch (c.getOutcome()) {
                case MET: tag = "[SATISFIED]   "; break;
                case FAILED: tag = "[FAILED]      "; break;
                default: tag = "[NO DATA]     "; break;
            }
            System.out.println("  " + tag + c.getDescription() + (c.isMandatory() ? "  (mandatory)" : "  (optional)"));
            if (c.getUserValue() != null) {
                System.out.println("                Your value: " + labels.getOrDefault(c.getUserValue(), c.getUserValue()));
            }
        }
        if (r.getStatus() == EligibilityResult.Status.NOT_ELIGIBLE) {
            System.out.println("A mandatory criterion failed, so you are NOT eligible according to the stored rules.");
        } else if (r.getStatus() == EligibilityResult.Status.INSUFFICIENT_DATA) {
            System.out.println("Some criteria could not be checked because the data is missing - update your profile (option 7)");
            System.out.println("or read the official eligibility criteria (option 6).");
        }
        if (r.isBasedOnUnverifiedRules()) {
            System.out.println("Note: these rules are stored as NOT YET VERIFIED against the official guideline.");
        }
        System.out.println("Official application URL: " + ConsoleUI.orDash(r.getApplicationUrl()));
    }

    private void printProfileLine() throws SQLException {
        User u = currentUser;
        System.out.println("Profile used: Age " + (u.getAge() == null ? "not provided" : u.getAge())
                + " | Occupation " + ProfilePrompts.labelOf(profileService.options(ProfileService.OCCUPATION), u.getOccupationCode())
                + " | Income " + EligibilityService.displayValue("ANNUAL_INCOME", u.getAnnualIncome())
                + " | Minority " + EligibilityService.displayValue("IS_MINORITY", u.getMinority()));
        System.out.println("              Gender " + ProfilePrompts.labelOf(profileService.options(ProfileService.GENDER), u.getGender())
                + " | Education " + ProfilePrompts.labelOf(profileService.options(ProfileService.EDUCATION), u.getEducationCode())
                + " | Disability " + EligibilityService.displayValue("HAS_DISABILITY", u.getDisability()));
        System.out.println();
    }

    private static void printEligibilityLegend(List<EligibilityResult> results) {
        boolean unverified = false;
        for (EligibilityResult r : results) {
            unverified |= r.isBasedOnUnverifiedRules();
        }
        System.out.println("How to read this: Eligibility % = stored criteria you meet / stored criteria for the scheme.");
        System.out.println("  ELIGIBLE          - every mandatory criterion is met.");
        System.out.println("  NOT ELIGIBLE      - at least one mandatory criterion failed (the % shows how close you are).");
        System.out.println("  INSUFFICIENT DATA - a criterion could not be checked (missing profile data or no stored rules).");
        System.out.println("IMPORTANT: the percentage is a recommendation indicator only - it is NOT an official government");
        System.out.println("approval. Always confirm eligibility on the official portal before applying.");
        if (unverified) {
            System.out.println("Some rules are marked in the database as not yet verified against the official guidelines.");
        }
    }

    // ================================================================== 2. view all (paginated)

    private void viewAllSchemes() throws SQLException {
        ConsoleUI.heading("SCHEME CATEGORIES");
        for (String[] row : schemeService.categorySummary()) {
            System.out.println("  " + ConsoleUI.pad(row[0], 24) + ConsoleUI.padLeft(row[1], 4) + " scheme(s)");
        }
        int page = 1;
        while (true) {
            int pages = schemeService.totalPages();
            page = Math.min(Math.max(1, page), pages);
            List<Scheme> list = schemeService.page(page);
            ConsoleUI.heading("ALL SCHEMES - page " + page + " of " + pages + " (" + schemeService.countActiveSchemes() + " schemes)");
            printSchemeTable(list);
            remember(list, "All schemes, page " + page);
            String s = InputValidator.readLine(in,
                    "[N] next  [P] previous  [S] save  [number] details  [Enter] dashboard: ").toUpperCase(Locale.ROOT);
            if (s.isEmpty() || s.equals("B")) {
                return;
            } else if (s.equals("N")) {
                if (page < pages) {
                    page++;
                } else {
                    System.out.println("  You are on the last page.");
                }
            } else if (s.equals("P")) {
                if (page > 1) {
                    page--;
                } else {
                    System.out.println("  You are on the first page.");
                }
            } else if (s.equals("S")) {
                saveFromList(list);
            } else {
                Integer n = parseIndex(s, list.size());
                if (n != null) {
                    printDetails(list.get(n - 1).getId());
                }
            }
        }
    }

    private static void printSchemeTable(List<Scheme> list) {
        System.out.println(ConsoleUI.pad("No.", 5) + ConsoleUI.pad("ID", 6) + ConsoleUI.pad("Scheme Name", 58) + " Category");
        ConsoleUI.rule();
        for (int i = 0; i < list.size(); i++) {
            Scheme s = list.get(i);
            System.out.println(ConsoleUI.pad((i + 1) + ".", 5) + ConsoleUI.pad(String.valueOf(s.getId()), 6)
                    + ConsoleUI.pad(s.getName(), 58) + " " + ConsoleUI.orDash(s.getCategoryName()));
        }
        ConsoleUI.rule();
    }

    // ================================================================== 3. search

    private void searchSchemes() throws SQLException {
        ConsoleUI.heading("SEARCH SCHEMES");
        String term = InputValidator.readLine(in, "Enter part of the scheme name: ");
        List<Scheme> found;
        try {
            found = schemeService.search(term);
        } catch (ValidationException e) {
            System.out.println("  " + e.getMessage());
            return;
        }
        if (found.isEmpty()) {
            System.out.println("No schemes match '" + term + "'.");
            return;
        }
        System.out.println(found.size() + " scheme(s) match '" + term + "':");
        printSchemeTable(found);
        remember(found, "Search results for '" + term + "'");
        while (true) {
            String s = InputValidator.readLine(in, "[S] save  [number] details  [Enter] dashboard: ");
            if (s.isEmpty()) {
                return;
            }
            if (s.equalsIgnoreCase("S")) {
                saveFromList(found);
                continue;
            }
            Integer n = parseIndex(s, found.size());
            if (n != null) {
                printDetails(found.get(n - 1).getId());
            }
        }
    }

    // ================================================================== 4. save

    private void saveFromLastList() throws SQLException {
        if (lastShown.isEmpty()) {
            System.out.println("There is no list to save from yet. First use option 1 (eligibility), 2 (all schemes)");
            System.out.println("or 3 (search); then choose schemes by their displayed numbers.");
            return;
        }
        ConsoleUI.heading("SAVE A SCHEME - from: " + lastShownTitle);
        for (int i = 0; i < lastShown.size(); i++) {
            System.out.println("  " + ConsoleUI.pad((i + 1) + ".", 5) + lastShown.get(i).getName());
        }
        saveFromList(lastShown);
    }

    /** Numbers refer only to the list shown in THIS session; the user id comes from the session. */
    private void saveFromList(List<Scheme> list) throws SQLException {
        if (list.isEmpty()) {
            System.out.println("The list is empty.");
            return;
        }
        String input = InputValidator.readLine(in, "Enter scheme numbers to save (e.g. 1, 2, 3) or press Enter to cancel: ");
        if (input.isEmpty()) {
            return;
        }
        List<Integer> numbers;
        try {
            numbers = InputValidator.parseNumberList(input, list.size());
        } catch (IllegalArgumentException e) {
            System.out.println("  " + e.getMessage() + " Nothing was saved.");
            return;
        }
        List<Scheme> chosen = new ArrayList<>();
        for (int n : numbers) {
            chosen.add(list.get(n - 1));
        }
        for (SaveReport r : schemeService.saveSchemes(currentUser.getId(), chosen)) {
            switch (r.getOutcome()) {
                case SAVED:
                    System.out.println("  [SAVED]          " + r.getSchemeName());
                    break;
                case ALREADY_SAVED:
                    System.out.println("  [ALREADY SAVED]  " + r.getSchemeName() + " - not saved twice");
                    break;
                default:
                    System.out.println("  [NOT FOUND]      " + r.getSchemeName() + " - no longer available");
                    break;
            }
        }
    }

    // ================================================================== 5. saved schemes

    private void viewSavedSchemes() throws SQLException {
        while (true) {
            List<SavedScheme> saved = schemeService.savedSchemes(currentUser);
            ConsoleUI.heading("MY SAVED SCHEMES (" + saved.size() + ")");
            if (saved.isEmpty()) {
                System.out.println("You have not saved any schemes yet. Use option 4 after viewing a list.");
                return;
            }
            System.out.println(ConsoleUI.pad("No.", 5) + ConsoleUI.pad("ID", 6) + ConsoleUI.pad("Scheme Name", 46)
                    + ConsoleUI.padLeft("Match", 6) + "  " + ConsoleUI.pad("Category", 20) + "Saved on");
            ConsoleUI.rule();
            for (int i = 0; i < saved.size(); i++) {
                SavedScheme s = saved.get(i);
                String pct = s.getEligibilityPercentage() == null ? "N/A" : s.getEligibilityPercentage() + "%";
                System.out.println(ConsoleUI.pad((i + 1) + ".", 5) + ConsoleUI.pad(String.valueOf(s.getSchemeId()), 6)
                        + ConsoleUI.pad(s.getSchemeName(), 46) + ConsoleUI.padLeft(pct, 6) + "  "
                        + ConsoleUI.pad(s.getCategoryName(), 20) + ConsoleUI.formatTimestamp(s.getSavedAt()));
                System.out.println("     Status: " + ConsoleUI.orDash(s.getEligibilityStatus())
                        + " | Apply: " + ConsoleUI.orDash(s.getApplicationUrl()));
            }
            ConsoleUI.rule();
            System.out.println("1. View Scheme Details");
            System.out.println("2. Remove Saved Scheme");
            System.out.println("3. Back to Dashboard");
            int choice = InputValidator.readMenuChoice(in, "Enter your choice: ", 1, 3);
            if (choice == 3) {
                return;
            }
            int n = InputValidator.readMenuChoice(in, "Enter the saved scheme number (1-" + saved.size() + "): ", 1, saved.size());
            SavedScheme target = saved.get(n - 1);
            if (choice == 1) {
                printDetails(target.getSchemeId());
            } else {
                if (InputValidator.readYesNo(in, "Remove '" + target.getSchemeName() + "' from your saved schemes? (Y/N): ")) {
                    boolean removed = schemeService.removeSaved(currentUser.getId(), target.getSchemeId());
                    System.out.println(removed ? "  Removed." : "  It was already removed.");
                } else {
                    System.out.println("  Not removed.");
                }
            }
        }
    }

    // ================================================================== 6. details

    private void viewSchemeDetailsById() throws SQLException {
        String s = InputValidator.readLine(in, "Enter the Scheme ID (shown in the ID column of the lists): ");
        long id;
        try {
            id = Long.parseLong(s.trim());
            if (id <= 0) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException e) {
            System.out.println("  '" + s + "' is not a valid scheme ID.");
            return;
        }
        printDetails(id);
    }

    private void printDetails(long schemeId) throws SQLException {
        Scheme s = schemeService.details(schemeId);
        if (s == null) {
            System.out.println("  No active scheme has ID " + schemeId + ".");
            return;
        }
        ConsoleUI.heading("SCHEME DETAILS");
        System.out.println("ID         : " + s.getId());
        System.out.println("Name       : " + s.getName() + (s.getShortName() == null ? "" : " (" + s.getShortName() + ")"));
        System.out.println("Category   : " + ConsoleUI.orDash(s.getCategoryName()) + "   Level: " + ConsoleUI.orDash(s.getLevel()));
        System.out.println("Department : " + (s.getDepartmentName() == null ? "Information not available" : s.getDepartmentName()));
        System.out.println();
        System.out.println("DESCRIPTION");
        ConsoleUI.printWrapped(s.getDetailedDescription() != null ? s.getDetailedDescription() : s.getShortDescription(), "  ");
        System.out.println();
        System.out.println("BENEFITS");
        printListOrText(s.getBenefits(), s.getBenefitsText());
        System.out.println();
        System.out.println("ELIGIBILITY CRITERIA");
        printListOrText(s.getEligibilityCriteria(), s.getEligibilityText());
        System.out.println();
        System.out.println("REQUIRED DOCUMENTS");
        printListOrText(s.getRequiredDocuments(), null);
        System.out.println();
        if (s.getDeadlineText() != null) {
            System.out.println("Deadline   : " + s.getDeadlineText());
        }
        System.out.println("Official application URL: " + (s.getApplicationUrl() == null ? "Information not available" : s.getApplicationUrl())
                + (s.getPortalName() == null ? "" : "  (" + s.getPortalName() + ")"));
        if (!s.isVerified()) {
            System.out.println("Note: this record is not yet marked as verified against the official page -");
            System.out.println("      confirm the details on the official portal before applying.");
        }
    }

    private static void printListOrText(List<String> items, String fallbackText) {
        if (!items.isEmpty()) {
            for (String item : items) {
                List<String> lines = ConsoleUI.wrap(item, ConsoleUI.WIDTH - 4);
                for (int i = 0; i < lines.size(); i++) {
                    System.out.println((i == 0 ? "  - " : "    ") + lines.get(i));
                }
            }
        } else {
            ConsoleUI.printWrapped(fallbackText, "  ");
        }
    }

    // ================================================================== 7. profile

    private void updateProfile() throws SQLException {
        ConsoleUI.heading("UPDATE MY PROFILE");
        System.out.println("Press Enter to keep the value shown in [brackets].");
        ProfilePrompts ask = new ProfilePrompts(in);
        User u = currentUser;
        User changed = new User();
        changed.setId(u.getId());
        changed.setEmail(u.getEmail());
        changed.setName(ask.askName("Name", u.getName()));
        changed.setAge(ask.askAge("Age (years)", u.getAge()));
        List<Option> occupations = profileService.options(ProfileService.OCCUPATION);
        changed.setOccupationCode(ask.askOption("Occupation", occupations, u.getOccupationCode()));
        changed.setAnnualIncome(ask.askIncome("Annual family income (Rs)", u.getAnnualIncome()));
        changed.setMinority(ask.askYesNo("Minority community", u.getMinority()));
        changed.setGender(ask.askOption("Gender", profileService.options(ProfileService.GENDER), u.getGender()));
        changed.setEducationCode(ask.askOption("Highest education level", profileService.options(ProfileService.EDUCATION),
                u.getEducationCode()));
        changed.setDisability(ask.askYesNo("Person with benchmark disability (40% or more)", u.getDisability()));
        try {
            currentUser = profileService.updateProfile(changed);
            System.out.println("Profile updated successfully. Recalculating your eligibility...");
            checkEligibility();
        } catch (ValidationException e) {
            System.out.println("  [NOT SAVED] " + e.getMessage());
        }
    }

    // ================================================================== 8. password

    private void changePassword() throws SQLException {
        ConsoleUI.heading("CHANGE PASSWORD");
        char[] current = InputValidator.readPassword(in, "Current password: ");
        char[] next = InputValidator.readPassword(in, "New password (min 8 characters): ");
        char[] confirm = InputValidator.readPassword(in, "Confirm new password: ");
        try {
            int ended = authService.changePassword(currentUser.getId(), current, next, confirm);
            System.out.println("Password changed successfully."
                    + (ended > 0 ? " " + ended + " website session(s) were signed out." : ""));
        } catch (ValidationException e) {
            System.out.println("  [NOT CHANGED] " + e.getMessage());
        }
    }

    // ================================================================== 9. logout

    private void logout() {
        currentUser = null;           // ends the session: run() loop stops
        lastShown = new ArrayList<>();
        lastShownTitle = "";
    }

    // ================================================================== helpers

    private void remember(List<Scheme> list, String title) {
        lastShown = new ArrayList<>(list);
        lastShownTitle = title;
    }

    private void warnIfProfileIncomplete() {
        List<String> missing = currentUser.missingRequiredProfileFields();
        if (!missing.isEmpty()) {
            System.out.println();
            System.out.println("[PROFILE INCOMPLETE] Missing: " + String.join(", ", missing) + ".");
            System.out.println("Criteria that need these values will show INSUFFICIENT DATA. Use option 7 to complete your profile.");
        }
    }

    private static Integer parseIndex(String s, int max) {
        try {
            int n = Integer.parseInt(s.trim());
            if (n >= 1 && n <= max) {
                return n;
            }
        } catch (NumberFormatException ignored) {
            // falls through
        }
        System.out.println("  Invalid input '" + s + "'. Enter a number from 1 to " + max + ", or one of the letters shown.");
        return null;
    }
}
