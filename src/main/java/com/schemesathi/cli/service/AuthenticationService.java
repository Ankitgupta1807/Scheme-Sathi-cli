package com.schemesathi.cli.service;

import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.Arrays;

import com.schemesathi.cli.dao.UserDAO;
import com.schemesathi.cli.model.User;
import com.schemesathi.cli.util.InputValidator;
import com.schemesathi.cli.util.PasswordUtil;

/**
 * Registration, sign-in and password change. Re-validates every input (the UI already did)
 * so the rules hold no matter who calls the service.
 */
public class AuthenticationService {

    /** One message for both "unknown user" and "wrong password", so usernames cannot be probed. */
    public static final String INVALID_CREDENTIALS = "Invalid username or password.";

    private final UserDAO userDAO;

    public AuthenticationService(UserDAO userDAO) {
        this.userDAO = userDAO;
    }

    /**
     * Creates the account (users) and its eligibility profile (user_profiles).
     *
     * @param profile name, e-mail (username) and the profile fields; id and hash are set here
     * @return the new users.id
     */
    public long register(User profile, char[] password, char[] confirmPassword) throws ValidationException, SQLException {
        try {
            String nameError = InputValidator.validateName(profile.getName());
            if (nameError != null) {
                throw new ValidationException(nameError);
            }
            profile.setName(profile.getName().trim());
            String email = InputValidator.normaliseUsername(profile.getEmail());
            String userError = InputValidator.validateUsername(email);
            if (userError != null) {
                throw new ValidationException(userError);
            }
            profile.setEmail(email);
            ProfileService.validateProfile(profile);
            String pwError = PasswordUtil.validatePolicy(password);
            if (pwError != null) {
                throw new ValidationException(pwError);
            }
            if (!Arrays.equals(password, confirmPassword)) {
                throw new ValidationException("Password and confirm password do not match.");
            }
            if (userDAO.usernameExists(email)) {
                throw new ValidationException("Username '" + email + "' is already registered. Please sign in or choose another.");
            }
            profile.setPasswordHash(PasswordUtil.hash(password));
            try {
                return userDAO.register(profile);
            } catch (SQLIntegrityConstraintViolationException e) {
                // UNIQUE KEY uq_users_email: someone registered the same username a moment ago
                throw new ValidationException("Username '" + email + "' is already registered.");
            }
        }finally {
            Arrays.fill(password, '\0');
            Arrays.fill(confirmPassword, '\0');
        }
    }

    /**
     * Verifies the credentials and returns the full user (account + profile).
     *
     * @throws ValidationException with a generic message when the username or password is wrong
     */
    public User login(String username, char[] password) throws ValidationException, SQLException {
        try {
            String email = InputValidator.normaliseUsername(username);
            if (email.isEmpty() || password.length == 0) {
                throw new ValidationException("Username and password are required.");
            }
            User account = userDAO.findByUsername(email);           // PreparedStatement + executeQuery()
            if (account == null || !PasswordUtil.verify(password, account.getPasswordHash())) {
                throw new ValidationException(INVALID_CREDENTIALS);
            }
            if (!account.isActive()) {
                throw new ValidationException("This account has been deactivated. Please contact the administrator.");
            }
            userDAO.updateLastLogin(account.getId());               // executeUpdate()
            User full = userDAO.findById(account.getId());
            full.setPasswordHash(null);                             // the hash is not kept in the session
            return full;
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    /**
     * Verifies the current password, validates the new one and stores its hash.
     *
     * @return number of website sessions that were signed out
     */
    public int changePassword(long userId, char[] current, char[] newPassword, char[] confirm)
            throws ValidationException, SQLException {
        try {
            String storedHash = userDAO.findPasswordHash(userId);
            if (storedHash == null || !PasswordUtil.verify(current, storedHash)) {
                throw new ValidationException("Current password is incorrect.");
            }
            String pwError = PasswordUtil.validatePolicy(newPassword);
            if (pwError != null) {
                throw new ValidationException(pwError);
            }
            if (!Arrays.equals(newPassword, confirm)) {
                throw new ValidationException("New password and confirmation do not match.");
            }
            if (Arrays.equals(current, newPassword)) {
                throw new ValidationException("New password must be different from the current password.");
            }
            return userDAO.changePassword(userId, PasswordUtil.hash(newPassword));
        } finally {
            Arrays.fill(current, '\0');
            Arrays.fill(newPassword, '\0');
            Arrays.fill(confirm, '\0');
        }
    }
}