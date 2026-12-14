package com.schemesathi.cli.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads configuration WITHOUT hard-coding any credential.
 *
 * Precedence: real environment variable  >  value in a .env file  >  default.
 * The .env file is looked up in this order:
 *   1. the path in the environment variable SCHEMESATHI_ENV_FILE
 *   2. .env in the current folder (schemesathi-cli\.env, optional)
 *   3. ..\..\Scheme-Sathi\backend\.env  (the existing website backend's file, reused as-is)
 *
 * Secret values are never printed; only the file path and key names are reported.
 */
public final class ConfigLoader {

    private static final Map<String, String> FILE_VALUES = new HashMap<>();
    private static Path loadedFrom;
    private static boolean loaded;

    private ConfigLoader() {
    }

    private static synchronized void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        List<Path> candidates = new java.util.ArrayList<>();
        String explicit = System.getenv("SCHEMESATHI_ENV_FILE");
        if (explicit != null && !explicit.isBlank()) {
            candidates.add(Path.of(explicit.trim()));
        }
        candidates.add(Path.of(".env"));
        candidates.add(Path.of("..", "..", "Scheme-Sathi", "backend", ".env"));
        candidates.add(Path.of("..", "Scheme-Sathi", "backend", ".env"));

        for (Path p : candidates) {
            if (Files.isRegularFile(p)) {
                readFile(p);
                loadedFrom = p.toAbsolutePath().normalize();
                return;
            }
        }
    }

    private static void readFile(Path path) {
        try {
            for (String raw : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                String line = raw.strip();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                int eq = line.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String key = line.substring(0, eq).strip();
                String value = line.substring(eq + 1).strip();
                if (value.length() >= 2 && ((value.startsWith("\"") && value.endsWith("\""))
                        || (value.startsWith("'") && value.endsWith("'")))) {
                    value = value.substring(1, value.length() - 1);
                }
                FILE_VALUES.put(key, value);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read configuration file " + path.toAbsolutePath()
                    + ": " + e.getMessage(), e);
        }
    }

    /** Returns the configured value, or {@code defaultValue} when it is missing or blank. */
    public static String get(String key, String defaultValue) {
        load();
        String env = System.getenv(key);
        if (env != null && !env.isBlank()) {
            return env.trim();
        }
        String file = FILE_VALUES.get(key);
        return (file == null || file.isBlank()) ? defaultValue : file;
    }

    /** Fails with a message that names the missing key, never a value. */
    public static String require(String key) {
        String v = get(key, null);
        if (v == null) {
            throw new IllegalStateException("Missing configuration '" + key + "'. Set it as an environment variable"
                    + " or in a .env file (see README.md, section 'Database configuration').");
        }
        return v;
    }

    public static int getInt(String key, int defaultValue) {
        String v = get(key, null);
        if (v == null) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("Configuration '" + key + "' must be a whole number");
        }
    }

    /** Where the .env values came from (for the startup banner); "environment variables only" if no file. */
    public static String source() {
        load();
        return loadedFrom == null ? "environment variables only" : loadedFrom.toString();
    }
}
