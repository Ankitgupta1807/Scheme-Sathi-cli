package com.schemesathi.cli;

import com.schemesathi.cli.dao.LookupDAO;
import com.schemesathi.cli.dao.SavedSchemeDAO;
import com.schemesathi.cli.dao.SchemeDAO;
import com.schemesathi.cli.dao.UserDAO;
import com.schemesathi.cli.model.User;
import com.schemesathi.cli.service.AuthenticationService;
import com.schemesathi.cli.service.EligibilityService;
import com.schemesathi.cli.service.ProfileService;
import com.schemesathi.cli.service.SchemeService;
import com.schemesathi.cli.service.ValidationException;
import com.schemesathi.cli.ui.ConsoleUI;
import com.schemesathi.cli.ui.Dashboard;
import com.schemesathi.cli.ui.ProfilePrompts;
import com.schemesathi.cli.util.DBConnection;
import com.schemesathi.cli.util.InputValidator;
import com.schemesathi.cli.util.PasswordUtil;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Scanner;

/**
 * SchemeSathi CLI entry point.
 *
 *   java -jar target\schemesathi-cli.jar              interactive application
 *   java -jar target\schemesathi-cli.jar --self-test  automated tests against the configured database
 */
public class Main {

    private final Scanner in;
    private final UserDAO userDAO = new UserDAO();
    private final SchemeDAO schemeDAO = new SchemeDAO();
    private final SavedSchemeDAO savedDAO = new SavedSchemeDAO();
    private final LookupDAO lookupDAO = new LookupDAO();
    private final AuthenticationService authService = new AuthenticationService(userDAO);
    private final ProfileService profileService = new ProfileService(userDAO, lookupDAO);
    private final EligibilityService eligibilityService = new EligibilityService(schemeDAO);
    private final SchemeService schemeService = new SchemeService(schemeDAO, savedDAO, eligibilityService);

    Main(Scanner in) {
        this.in = in;
    }

    public static void main(String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("--self-test")) {
            int failures = SelfTest.run();
            DBConnection.shutdown();
            System.exit(failures == 0 ? 0 : 1);
            return;
        }

        System.out.println("==================================================");
        System.out.println("   SchemeSathi CLI - Government Scheme Finder");
        System.out.println("   Java + JDBC + MySQL Connector/J");
        System.out.println("==================================================");

        // Connectivity check before anything else: a clear message instead of a stack trace.
        try {
            System.out.println(DBConnection.testConnection());
        } catch (ClassNotFoundException e) {
            System.out.println("[ERROR] MySQL Connector/J (" + DBConnection.DRIVER_CLASS + ") is not on the classpath.");
            System.out.println("        Build with 'mvnw.cmd package' and start with run.bat.");
            System.exit(1);
            return;
        } catch (IllegalStateException e) {
            System.out.println("[CONFIGURATION ERROR] " + e.getMessage());
            System.exit(1);
            return;
        } catch (SQLException e) {
            System.out.println("[ERROR] Cannot connect to the database.");
            System.out.println("        " + e.getMessage());
            System.out.println("        SQLState " + e.getSQLState() + ", error code " + e.getErrorCode());
            System.out.println("        Check that MySQL is running and that DB_HOST / DB_PORT / DB_NAME /");
            System.out.println("        DB_USER / DB_PASSWORD are correct (README.md, 'Database configuration').");
            DBConnection.shutdown();
            System.exit(1);
            return;
        }

        Scanner scanner = new Scanner(System.in, StandardCharsets.UTF_8);
        try {
            new Main(scanner).mainMenu();
        } catch (InputValidator.InputClosedException e) {
            System.out.println();
            System.out.println("Input closed.");
        } finally {
            // All Connection/Statement/ResultSet objects were closed by try-with-resources;
            // release the driver and the console.
            DBConnection.shutdown();
            scanner.close();
            System.out.println("Database resources released. Goodbye!");
        }
    }

    void mainMenu() {
        while (true) {
            ConsoleUI.heading("MAIN MENU");
            System.out.println("1. Sign In");
            System.out.println("2. Register");
            System.out.println("3. Exit");
            int choice = InputValidator.readMenuChoice(in, "Enter your choice: ", 1, 3);
            switch (choice) {
                case 1:
                    signIn();
                    break;
                case 2:
                    register();
                    break;
                default:
                    System.out.println("Closing SchemeSathi CLI...");
                    return;
            }
        }
    }

    private void signIn() {
        ConsoleUI.heading("SIGN IN");
        String username = InputValidator.readLine(in, "Username (e-mail): ");
        char[] password = InputValidator.readPassword(in, "Password: ");
        try {
            User user = authService.login(username, password);
            System.out.println("Login successful. Welcome, " + user.getName() + "!");
            new Dashboard(in, user, authService, profileService, eligibilityService, schemeService).run();
            System.out.println("You have been logged out.");
        } catch (ValidationException e) {
            System.out.println("  [LOGIN FAILED] " + e.getMessage());
        } catch (SQLException e) {
            ConsoleUI.printDatabaseError(e);
        }
    }

    private void register() {
        ConsoleUI.heading("REGISTER");
        System.out.println("All fields are required. Your profile is used only to match you with schemes.");
        try {
            ProfilePrompts ask = new ProfilePrompts(in);
            User u = new User();
            u.setName(ask.askName("1. Name", null));
            u.setAge(ask.askAge("2. Age (years)", null));
            u.setOccupationCode(ask.askOption("3. Occupation", profileService.options(ProfileService.OCCUPATION), null));
            u.setAnnualIncome(ask.askIncome("4. Annual family income (Rs)", null));
            u.setMinority(ask.askYesNo("5. Do you belong to a notified minority community?", null));
            u.setGender(ask.askOption("6. Gender", profileService.options(ProfileService.GENDER), null));
            u.setEducationCode(ask.askOption("7. Highest education level", profileService.options(ProfileService.EDUCATION), null));
            u.setDisability(ask.askYesNo("8. Person with benchmark disability (40% or more)?", null));

            while (true) {
                String username = InputValidator.normaliseUsername(InputValidator.readLine(in, "9. Username (your e-mail): "));
                String error = InputValidator.validateUsername(username);
                if (error == null && userDAO.usernameExists(username)) {
                    error = "Username '" + username + "' is already registered. Please choose another.";
                }
                if (error == null) {
                    u.setEmail(username);
                    break;
                }
                System.out.println("  " + error);
            }

            while (true) {
                char[] pw = InputValidator.readPassword(in, "10. Password (min " + PasswordUtil.MIN_LENGTH + " characters): ");
                char[] confirm = InputValidator.readPassword(in, "11. Confirm Password: ");
                String policy = PasswordUtil.validatePolicy(pw);
                if (policy != null) {
                    System.out.println("  " + policy);
                    Arrays.fill(pw, '\0');
                    Arrays.fill(confirm, '\0');
                    continue;
                }
                if (!Arrays.equals(pw, confirm)) {
                    System.out.println("  Password and confirm password do not match. Please try again.");
                    Arrays.fill(pw, '\0');
                    Arrays.fill(confirm, '\0');
                    continue;
                }
                long id = authService.register(u, pw, confirm);
                System.out.println("Registration successful (user id " + id + "). You can now sign in as " + u.getEmail() + ".");
                return;
            }
        } catch (ValidationException e) {
            System.out.println("  [REGISTRATION FAILED] " + e.getMessage());
        } catch (SQLException e) {
            ConsoleUI.printDatabaseError(e);
        }
    }
}
