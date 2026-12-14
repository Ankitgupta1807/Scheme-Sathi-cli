package com.schemesathi.cli.ui;

import com.schemesathi.cli.model.Option;
import com.schemesathi.cli.service.EligibilityService;
import com.schemesathi.cli.util.InputValidator;

import java.util.List;
import java.util.Scanner;

/**
 * Re-prompting questions shared by Register and Update Profile.
 * When {@code current} is not null the question shows it and an empty answer keeps it.
 */
public final class ProfilePrompts {

    private final Scanner in;

    public ProfilePrompts(Scanner in) {
        this.in = in;
    }

    public String askName(String label, String current) {
        while (true) {
            String s = InputValidator.readLine(in, label + hint(current) + ": ");
            if (s.isEmpty() && current != null) {
                return current;
            }
            String error = InputValidator.validateName(s);
            if (error == null) {
                return s;
            }
            System.out.println("  " + error);
        }
    }

    public int askAge(String label, Integer current) {
        while (true) {
            String s = InputValidator.readLine(in, label + hint(current == null ? null : current.toString()) + ": ");
            if (s.isEmpty() && current != null) {
                return current;
            }
            try {
                return InputValidator.parseAge(s);
            } catch (IllegalArgumentException e) {
                System.out.println("  " + e.getMessage());
            }
        }
    }

    public double askIncome(String label, Double current) {
        String shown = current == null ? null : "Rs " + EligibilityService.formatIndian(current);
        while (true) {
            String s = InputValidator.readLine(in, label + hint(shown) + ": ");
            if (s.isEmpty() && current != null) {
                return current;
            }
            try {
                return InputValidator.parseIncome(s);
            } catch (IllegalArgumentException e) {
                System.out.println("  " + e.getMessage());
            }
        }
    }

    public boolean askYesNo(String label, Boolean current) {
        String shown = current == null ? null : (current ? "Yes" : "No");
        while (true) {
            String s = InputValidator.readLine(in, label + " (Y/N)" + hint(shown) + ": ");
            if (s.isEmpty() && current != null) {
                return current;
            }
            Boolean b = InputValidator.parseYesNo(s);
            if (b != null) {
                return b;
            }
            System.out.println("  Please answer Y (yes) or N (no).");
        }
    }

    /** Shows the options loaded from attribute_options as a numbered list and returns the chosen code. */
    public String askOption(String label, List<Option> options, String currentCode) {
        System.out.println(label + ":");
        String currentLabel = null;
        for (int i = 0; i < options.size(); i++) {
            Option o = options.get(i);
            boolean isCurrent = o.getCode().equals(currentCode);
            if (isCurrent) {
                currentLabel = o.getLabel();
            }
            System.out.println("   " + (i + 1) + ". " + o.getLabel() + (isCurrent ? "  (current)" : ""));
        }
        while (true) {
            String s = InputValidator.readLine(in, "Choose 1-" + options.size() + hint(currentLabel) + ": ");
            if (s.isEmpty() && currentLabel != null) {
                return currentCode;
            }
            try {
                int n = Integer.parseInt(s);
                if (n >= 1 && n <= options.size()) {
                    return options.get(n - 1).getCode();
                }
            } catch (NumberFormatException ignored) {
                // falls through
            }
            System.out.println("  Invalid choice '" + s + "'. Enter a number from 1 to " + options.size() + ".");
        }
    }

    private static String hint(String current) {
        return current == null ? "" : " [" + current + ", Enter to keep]";
    }

    /** Label of a code (falls back to the code itself). */
    public static String labelOf(List<Option> options, String code) {
        if (code == null) {
            return "not provided";
        }
        for (Option o : options) {
            if (o.getCode().equals(code)) {
                return o.getLabel();
            }
        }
        return code;
    }
}
