package com.schemesathi.cli.util;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.security.spec.InvalidKeySpecException;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Password hashing compatible with the existing SchemeSathi website
 * (backend/src/main/java/com/schemesathi/security/PasswordHasher.java).
 *
 * Algorithm: PBKDF2-HMAC-SHA256, 16-byte random salt, 256-bit key.
 * Stored text: pbkdf2-sha256$&lt;iterations&gt;$&lt;base64 salt&gt;$&lt;base64 hash&gt;
 *
 * Because the format is identical, an account registered in the CLI can sign in on the
 * website and vice versa. Plain-text passwords are never stored or printed.
 */
public final class PasswordUtil {

    public static final String ALGORITHM_ID = "pbkdf2-sha256";
    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 128;
    private static final int MIN_ITERATIONS = 10_000;
    private static final int DEFAULT_ITERATIONS = 600_000;
    private static final int SALT_BYTES = 16;
    private static final int KEY_BITS = 256;
    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordUtil() {
    }

    /** Iteration count shared with the website (PASSWORD_HASH_ITERATIONS in backend/.env). */
    public static int iterations() {
        return Math.max(MIN_ITERATIONS, ConfigLoader.getInt("PASSWORD_HASH_ITERATIONS", DEFAULT_ITERATIONS));
    }

    /** Hashes a password with a fresh random salt. */
    public static String hash(char[] password) {
        if (password == null || password.length == 0 || password.length > MAX_LENGTH) {
            throw new IllegalArgumentException("Password must be 1-" + MAX_LENGTH + " characters");
        }
        int iterations = iterations();
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        byte[] derived = derive(password, salt, iterations);
        Base64.Encoder b64 = Base64.getEncoder();
        String stored = ALGORITHM_ID + "$" + iterations + "$" + b64.encodeToString(salt) + "$" + b64.encodeToString(derived);
        Arrays.fill(derived, (byte) 0);
        return stored;
    }

    /** Re-derives the hash with the stored salt and compares in constant time. */
    public static boolean verify(char[] password, String stored) {
        if (password == null || password.length == 0 || password.length > MAX_LENGTH || stored == null) {
            return false;
        }
        String[] parts = stored.split("\\$");
        if (parts.length != 4 || !ALGORITHM_ID.equals(parts[0])) {
            return false;
        }
        try {
            int iterations = Integer.parseInt(parts[1]);
            byte[] salt = Base64.getDecoder().decode(parts[2]);
            byte[] expected = Base64.getDecoder().decode(parts[3]);
            if (iterations <= 0 || salt.length == 0 || expected.length == 0) {
                return false;
            }
            byte[] actual = derive(password, salt, iterations);
            boolean same = MessageDigest.isEqual(actual, expected);
            Arrays.fill(actual, (byte) 0);
            return same;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Password policy (same limits as the website): 8-128 characters, not only spaces. */
    public static String validatePolicy(char[] password) {
        if (password == null || password.length < MIN_LENGTH) {
            return "Password must be at least " + MIN_LENGTH + " characters.";
        }
        if (password.length > MAX_LENGTH) {
            return "Password must be at most " + MAX_LENGTH + " characters.";
        }
        if (new String(password).isBlank()) {
            return "Password cannot be only spaces.";
        }
        return null;
    }

    private static byte[] derive(char[] password, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, KEY_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException e) {
            throw new IllegalStateException("PBKDF2WithHmacSHA256 is not available in this JDK", e);
        } finally {
            spec.clearPassword();
        }
    }
}
