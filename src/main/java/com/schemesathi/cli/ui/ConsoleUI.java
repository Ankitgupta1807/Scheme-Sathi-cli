package com.schemesathi.cli.ui;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Small text-formatting helpers for the terminal (fixed-width columns, wrapping, headings). */
public final class ConsoleUI {

    public static final int WIDTH = 96;

    private ConsoleUI() {
    }

    public static void heading(String title) {
        System.out.println();
        System.out.println("========== " + title + " ==========");
    }

    public static void rule() {
        System.out.println("-".repeat(WIDTH));
    }

    /** Left-aligns to exactly {@code width} characters (truncating with "..." when longer). */
    public static String pad(String s, int width) {
        String v = truncate(s == null ? "" : s, width);
        return v + " ".repeat(Math.max(0, width - v.length()));
    }

    /** Right-aligns to {@code width} characters. */
    public static String padLeft(String s, int width) {
        String v = s == null ? "" : s;
        return " ".repeat(Math.max(0, width - v.length())) + v;
    }

    public static String truncate(String s, int width) {
        if (s == null) {
            return "";
        }
        String oneLine = s.replace('\n', ' ').replace('\r', ' ');
        return oneLine.length() <= width ? oneLine : oneLine.substring(0, Math.max(0, width - 3)) + "...";
    }

    /** Prints text wrapped at the console width; existing line breaks (Markdown bullets) are kept. */
    public static void printWrapped(String text, String indent) {
        if (text == null || text.isBlank()) {
            System.out.println(indent + "Information not available.");
            return;
        }
        for (String paragraph : text.split("\\r?\\n")) {
            if (paragraph.isBlank()) {
                continue;
            }
            for (String line : wrap(paragraph.strip(), WIDTH - indent.length())) {
                System.out.println(indent + line);
            }
        }
    }

    public static List<String> wrap(String text, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split("\\s+")) {
            if (line.length() > 0 && line.length() + 1 + word.length() > width) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) {
                line.append(' ');
            }
            line.append(word);
        }
        if (line.length() > 0) {
            lines.add(line.toString());
        }
        return lines;
    }

    public static String formatTimestamp(LocalDateTime ts) {
        return ts == null ? "-" : ts.format(DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm", Locale.ENGLISH));
    }

    public static String orDash(String s) {
        return s == null || s.isBlank() ? "-" : s;
    }

    /** User-facing message for a database error (no stack trace, no credentials). */
    public static void printDatabaseError(SQLException e) {
        System.out.println();
        System.out.println("  [DATABASE ERROR] " + e.getMessage());
        System.out.println("  (SQLState " + e.getSQLState() + ", error code " + e.getErrorCode()
                + "). Check that MySQL is running and try again.");
    }
}
