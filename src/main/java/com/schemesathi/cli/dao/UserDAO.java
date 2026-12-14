package com.schemesathi.cli.dao;

import com.schemesathi.cli.model.User;
import com.schemesathi.cli.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;

/**
 * Data access for the existing {@code users} and {@code user_profiles} tables.
 *
 * JDBC topics shown here:
 *  - PreparedStatement with '?' placeholders for every value that comes from the user
 *  - parameter binding: setString, setInt, setLong, setDouble, setBoolean, setNull
 *  - executeQuery() for SELECT (login, uniqueness check, profile load)
 *  - executeUpdate() for INSERT / UPDATE / DELETE and its "rows affected" return value
 *  - try-with-resources for Connection, PreparedStatement and ResultSet
 *  - a basic transaction (setAutoCommit(false) / commit / rollback) where two tables must change together
 */
public class UserDAO {

    // ---------------------------------------------------------------- SELECT (executeQuery)

    /** Username (= e-mail) uniqueness check before registration. */
    public boolean usernameExists(String email) throws SQLException {
        String sql = "SELECT COUNT(*) FROM users WHERE email = ?";
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, email);                       // parameter binding: the value is sent as data, not SQL
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    /**
     * Login lookup. Even input such as  ' OR '1'='1  is harmless here: it is bound with
     * setString and compared literally with the email column.
     *
     * @return the account with its password hash, or null when the username does not exist
     */
    public User findByUsername(String email) throws SQLException {
        String sql = "SELECT id, name, email, password_hash, role, is_active FROM users WHERE email = ?";
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                User u = new User();
                u.setId(rs.getLong("id"));
                u.setName(rs.getString("name"));
                u.setEmail(rs.getString("email"));
                u.setPasswordHash(rs.getString("password_hash"));
                u.setRole(rs.getString("role"));
                u.setActive(rs.getBoolean("is_active"));
                return u;
            }
        }
    }

    /** Loads the account and its eligibility profile (LEFT JOIN: the profile row may not exist). */
    public User findById(long userId) throws SQLException {
        String sql = "SELECT u.id, u.name, u.email, u.role, u.is_active,"
                + " p.user_id AS profile_user_id, p.age, p.gender, p.occupation_code, p.education_code,"
                + " p.annual_family_income, p.is_minority, p.has_disability,"
                + " p.social_category_code, p.area_type, p.employment_code, p.is_bpl, st.code AS state_code"
                + " FROM users u"
                + " LEFT JOIN user_profiles p ON p.user_id = u.id"
                + " LEFT JOIN states st ON st.id = p.state_id"
                + " WHERE u.id = ?";
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                User u = new User();
                u.setId(rs.getLong("id"));
                u.setName(rs.getString("name"));
                u.setEmail(rs.getString("email"));
                u.setRole(rs.getString("role"));
                u.setActive(rs.getBoolean("is_active"));

                rs.getLong("profile_user_id");
                u.setProfileExists(!rs.wasNull());       // wasNull(): distinguishes SQL NULL from 0

                int age = rs.getInt("age");
                u.setAge(rs.wasNull() ? null : age);
                u.setGender(rs.getString("gender"));
                u.setOccupationCode(rs.getString("occupation_code"));
                u.setEducationCode(rs.getString("education_code"));
                double income = rs.getDouble("annual_family_income");
                u.setAnnualIncome(rs.wasNull() ? null : income);
                boolean minority = rs.getBoolean("is_minority");
                u.setMinority(rs.wasNull() ? null : minority);
                boolean disability = rs.getBoolean("has_disability");
                u.setDisability(rs.wasNull() ? null : disability);
                u.setSocialCategoryCode(rs.getString("social_category_code"));
                u.setAreaType(rs.getString("area_type"));
                u.setEmploymentCode(rs.getString("employment_code"));
                boolean bpl = rs.getBoolean("is_bpl");
                u.setBpl(rs.wasNull() ? null : bpl);
                u.setStateCode(rs.getString("state_code"));
                return u;
            }
        }
    }

    // ---------------------------------------------------------------- INSERT / UPDATE (executeUpdate)

    /**
     * Registration: inserts the users row and its user_profiles row as ONE unit of work, so a
     * failure in the second INSERT never leaves an account without a profile.
     *
     * @return the generated users.id
     */
    public long register(User u) throws SQLException {
        String insertUser = "INSERT INTO users (name, email, password_hash, role, preferred_language, is_active)"
                + " VALUES (?, ?, ?, 'CITIZEN', 'en', TRUE)";
        String insertProfile = "INSERT INTO user_profiles"
                + " (user_id, age, gender, occupation_code, education_code, annual_family_income, is_minority, has_disability)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection con = DBConnection.getConnection()) {
            con.setAutoCommit(false);
            try {
                long userId;
                try (PreparedStatement ps = con.prepareStatement(insertUser, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, u.getName());
                    ps.setString(2, u.getEmail());
                    ps.setString(3, u.getPasswordHash());  // PBKDF2 hash only - never the plain password
                    int rows = ps.executeUpdate();          // returns the number of rows inserted (1)
                    if (rows != 1) {
                        throw new SQLException("Registration failed: user row was not inserted");
                    }
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException("Registration failed: no generated id returned");
                        }
                        userId = keys.getLong(1);
                    }
                }
                try (PreparedStatement ps = con.prepareStatement(insertProfile)) {
                    ps.setLong(1, userId);
                    bindProfile(ps, 2, u);
                    ps.executeUpdate();
                }
                con.commit();
                return userId;
            } catch (SQLException e) {
                con.rollback();
                throw e;
            }
        }
    }

    /** Records the successful sign-in time (same column the website uses). */
    public int updateLastLogin(long userId) throws SQLException {
        String sql = "UPDATE users SET last_login_at = CURRENT_TIMESTAMP WHERE id = ?";
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, userId);
            return ps.executeUpdate();
        }
    }

    /**
     * Profile update: users.name plus the user_profiles row. If the account was created on the
     * website it may have no profile row yet, so the row is updated when present and inserted
     * otherwise. Both tables change in one transaction.
     */
    public void updateProfile(User u) throws SQLException {
        String updateName = "UPDATE users SET name = ? WHERE id = ?";
        String exists = "SELECT COUNT(*) FROM user_profiles WHERE user_id = ?";
        String updateProfile = "UPDATE user_profiles SET age = ?, gender = ?, occupation_code = ?, education_code = ?,"
                + " annual_family_income = ?, is_minority = ?, has_disability = ? WHERE user_id = ?";
        String insertProfile = "INSERT INTO user_profiles"
                + " (age, gender, occupation_code, education_code, annual_family_income, is_minority, has_disability, user_id)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection con = DBConnection.getConnection()) {
            con.setAutoCommit(false);
            try {
                try (PreparedStatement ps = con.prepareStatement(updateName)) {
                    ps.setString(1, u.getName());
                    ps.setLong(2, u.getId());
                    ps.executeUpdate();
                }
                boolean hasProfile;
                try (PreparedStatement ps = con.prepareStatement(exists)) {
                    ps.setLong(1, u.getId());
                    try (ResultSet rs = ps.executeQuery()) {
                        hasProfile = rs.next() && rs.getInt(1) > 0;
                    }
                }
                try (PreparedStatement ps = con.prepareStatement(hasProfile ? updateProfile : insertProfile)) {
                    int next = bindProfile(ps, 1, u);
                    ps.setLong(next, u.getId());
                    ps.executeUpdate();
                }
                con.commit();
            } catch (SQLException e) {
                con.rollback();
                throw e;
            }
        }
    }

    /**
     * Stores a new password hash and signs the account out of the website (deletes its rows in
     * the existing sessions table), in one transaction.
     *
     * @return number of website sessions that were ended
     */
    public int changePassword(long userId, String newHash) throws SQLException {
        String updateHash = "UPDATE users SET password_hash = ? WHERE id = ?";
        String endSessions = "DELETE FROM sessions WHERE user_id = ?";
        try (Connection con = DBConnection.getConnection()) {
            con.setAutoCommit(false);
            try {
                int updated;
                try (PreparedStatement ps = con.prepareStatement(updateHash)) {
                    ps.setString(1, newHash);
                    ps.setLong(2, userId);
                    updated = ps.executeUpdate();
                }
                if (updated != 1) {
                    throw new SQLException("Password was not updated (account not found)");
                }
                int ended;
                try (PreparedStatement ps = con.prepareStatement(endSessions)) {
                    ps.setLong(1, userId);
                    ended = ps.executeUpdate();
                }
                con.commit();
                return ended;
            } catch (SQLException e) {
                con.rollback();
                throw e;
            }
        }
    }

    /** Fetches only the stored hash (used to verify the current password before a change). */
    public String findPasswordHash(long userId) throws SQLException {
        String sql = "SELECT password_hash FROM users WHERE id = ?";
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    /**
     * Deletes an account by username. Used ONLY by the self-test to remove the temporary
     * account it created; user_profiles, saved_schemes and sessions rows go with it (ON DELETE CASCADE).
     */
    public int deleteByUsername(String email) throws SQLException {
        String sql = "DELETE FROM users WHERE email = ?";
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, email);
            return ps.executeUpdate();
        }
    }

    // ---------------------------------------------------------------- helpers

    /**
     * Binds the seven profile columns starting at {@code index}, in this order:
     * age, gender, occupation_code, education_code, annual_family_income, is_minority, has_disability.
     *
     * @return the next free parameter index
     */
    private static int bindProfile(PreparedStatement ps, int index, User u) throws SQLException {
        if (u.getAge() == null) {
            ps.setNull(index++, Types.TINYINT);
        } else {
            ps.setInt(index++, u.getAge());
        }
        setNullableString(ps, index++, u.getGender());
        setNullableString(ps, index++, u.getOccupationCode());
        setNullableString(ps, index++, u.getEducationCode());
        if (u.getAnnualIncome() == null) {
            ps.setNull(index++, Types.DECIMAL);
        } else {
            ps.setDouble(index++, u.getAnnualIncome());
        }
        setNullableBoolean(ps, index++, u.getMinority());
        setNullableBoolean(ps, index++, u.getDisability());
        return index;
    }

    private static void setNullableString(PreparedStatement ps, int index, String value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.VARCHAR);
        } else {
            ps.setString(index, value);
        }
    }

    private static void setNullableBoolean(PreparedStatement ps, int index, Boolean value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.BOOLEAN);
        } else {
            ps.setBoolean(index, value);
        }
    }
}
