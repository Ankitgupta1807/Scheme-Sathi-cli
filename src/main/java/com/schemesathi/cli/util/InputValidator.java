package com.schemesathi.cli.util;

import java.io.Console;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Scanner;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Console input (java.util.Scanner) and validation rules.
 *
 * Validation here is for usability; SQL safety does NOT depend on it - every value that
 * reaches the database is bound with PreparedStatement setters, never concatenated.
 */
public final class InputValidator {

    /** Thrown when standard input is closed (Ctrl+Z / end of piped input). Main exits cleanly. */
    public static final class InputClosedException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public InputClosedException() {
            super("Input closed");
        }
    }

    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$");
    public static final double MAX_INCOME = 9_999_999_999.99;   // DECIMAL(12,2)

    private InputValidator() {
    }

    // ------------------------------------------------------------------ raw reading

    /**
     * When started with -Dschemesathi.echoInput=true and input is redirected from a file, typed
     * answers are echoed so a recorded session reads like a real terminal (used for sample outputs).
     */
    private static final boolean ECHO_INPUT = Boolean.getBoolean("schemesathi.echoInput");

    public static String readLine(Scanner in, String prompt) {
        System.out.print(prompt);
        System.out.flush();
        try {
            String line = in.nextLine().trim();
            if (ECHO_INPUT) {
                System.out.println(line);
            }
            return line;
        } catch (NoSuchElementException | IllegalStateException e) {
            throw new InputClosedException();
        }
    }

    /** Re-prompts until a whole number between min and max is entered. */
    public static int readMenuChoice(Scanner in, String prompt, int min, int max) {
        while (true) {
            String s = readLine(in, prompt);
            try {
                int n = Integer.parseInt(s);
                if (n >= min && n <= max) {
                    return n;
                }
            } catch (NumberFormatException ignored) {
                // falls through to the message below
            }
            System.out.println("  Invalid choice '" + s + "'. Please enter a number from " + min + " to " + max + ".");
        }
    }

    /**
     * Reads a password. Uses Console.readPassword (no echo) when a real console is attached;
     * falls back to Scanner when input is redirected (e.g. automated tests).
     */
    public static char[] readPassword(Scanner in, String prompt) {
        Console console = System.console();
        if (console != null) {
            char[] pw = console.readPassword(prompt);
            if (pw == null) {
                throw new InputClosedException();
            }
            return pw;
        }
        System.out.print(prompt);
        System.out.flush();
        try {
            String line = in.nextLine();
            if (ECHO_INPUT) {
                System.out.println("*".repeat(line.length()));   // never echo a password
            }
            return line.toCharArray();
        } catch (NoSuchElementException | IllegalStateException e) {
            throw new InputClosedException();
        }
    }

    /** Asks a yes/no question until Y/N is entered. */
    public static boolean readYesNo(Scanner in, String prompt) {
        while (true) {
            Boolean b = parseYesNo(readLine(in, prompt));
            if (b != null) {
                return b;
            }
            System.out.println("  Please answer Y (yes) or N (no).");
        }
    }

    // ------------------------------------------------------------------ pure validators

    /** @return error message, or null when valid. Same limits as the website (2-120 characters). */
    public static String validateName(String name) {
        if (name == null || name.isBlank()) {
            return "Name cannot be empty.";
        }
        String n = name.trim();
        if (n.length() < 2 || n.length() > 120) {
            return "Name must be between 2 and 120 characters.";
        }
        return null;
    }

    /** Username = e-mail address (the users table's unique login key). */
    public static String validateUsername(String email) {
        if (email == null || email.isBlank()) {
            return "Username (e-mail) cannot be empty.";
        }
        if (email.length() > 255 || !EMAIL.matcher(email.trim()).matches()) {
            return "Username must be a valid e-mail address, e.g. asha@example.com.";
        }
        return null;
    }

    public static String normaliseUsername(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    /** Age in completed years: 1-120 (matches CHECK chk_user_profiles_age). */
    public static int parseAge(String s) {
        int age;
        try {
            age = Integer.parseInt(s.trim());
        } catch (NumberFormatException | NullPointerException e) {
            throw new IllegalArgumentException("Age must be a whole number, e.g. 21.");
        }
        if (age < 1 || age > 120) {
            throw new IllegalArgumentException("Age must be between 1 and 120.");
        }
        return age;
    }

    /** Annual family income in rupees; commas, spaces and the rupee sign are ignored. */
    public static double parseIncome(String s) {
        if (s == null || s.isBlank()) {
            throw new IllegalArgumentException("Income cannot be empty (enter 0 if there is no income).");
        }
        String cleaned = s.replace(",", "").replace(" ", "").replace("₹", "").replace("Rs.", "").replace("Rs", "");
        double v;
        try {
            v = Double.parseDouble(cleaned);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Income must be a number, e.g. 250000.");
        }
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            throw new IllegalArgumentException("Income must be a number, e.g. 250000.");
        }
        if (v < 0) {
            throw new IllegalArgumentException("Income cannot be negative.");
        }
        if (v > MAX_INCOME) {
            throw new IllegalArgumentException("Income is too large.");
        }
        return Math.round(v * 100.0) / 100.0;
    }

    /** Y/YES/N/NO (any case) -> Boolean; anything else -> null. */
    public static Boolean parseYesNo(String s) {
        if (s == null) {
            return null;
        }
        String v = s.trim().toUpperCase(Locale.ROOT);
        if (v.equals("Y") || v.equals("YES")) {
            return Boolean.TRUE;
        }
        if (v.equals("N") || v.equals("NO")) {
            return Boolean.FALSE;
        }
        return null;
    }

    /**
     * Parses a selection such as "1, 2,3" into distinct numbers, each within 1..max.
     * Throws IllegalArgumentException naming the first invalid entry.
     */
    public static List<Integer> parseNumberList(String s, int max) {
        if (s == null || s.isBlank()) {
            throw new IllegalArgumentException("Enter at least one number.");
        }
        Set<Integer> picked = new LinkedHashSet<>();
        for (String part : s.split("[,\\s]+")) {
            if (part.isEmpty()) {
                continue;
            }
            int n;
            try {
                n = Integer.parseInt(part);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("'" + part + "' is not a number.");
            }
            if (n < 1 || n > max) {
                throw new IllegalArgumentException("Number " + n + " is not in the list (valid: 1-" + max + ").");
            }
            picked.add(n);
        }
        if (picked.isEmpty()) {
            throw new IllegalArgumentException("Enter at least one number.");
        }
        return new ArrayList<>(picked);
    }

    /**
     * Escapes LIKE wildcards so user text is matched literally. Used with
     * "LIKE ? ESCAPE '!'" - the value is still bound as a parameter, never concatenated.
     */
    public static String escapeLike(String s) {
        return s.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
