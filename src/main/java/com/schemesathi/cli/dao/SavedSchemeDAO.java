package com.schemesathi.cli.dao;

import com.schemesathi.cli.model.SavedScheme;
import com.schemesathi.cli.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Data access for the existing {@code saved_schemes} mapping table
 * (PRIMARY KEY (user_id, scheme_id), created_at = time saved, FKs to users and schemes).
 * The same table backs the website's "Saved schemes" page.
 *
 * Ownership rule: every statement filters on user_id, and the user id always comes from
 * the signed-in session - so one user can never read or delete another user's rows.
 */
public class SavedSchemeDAO {

    /** executeQuery(): has this user already saved this scheme? */
    public boolean isSaved(long userId, long schemeId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM saved_schemes WHERE user_id = ? AND scheme_id = ?";
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setLong(2, schemeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    /**
     * executeUpdate() INSERT. saved_at is filled by the column default (CURRENT_TIMESTAMP).
     * The composite primary key is the final guard against duplicates: a second insert of the
     * same pair raises SQLIntegrityConstraintViolationException, which the service reports as
     * "already saved".
     *
     * @return rows inserted (1)
     */
    public int save(long userId, long schemeId) throws SQLException {
        String sql = "INSERT INTO saved_schemes (user_id, scheme_id) VALUES (?, ?)";
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setLong(2, schemeId);
            return ps.executeUpdate();
        }
    }

    /**
     * executeUpdate() DELETE restricted to the signed-in user's own row.
     *
     * @return rows deleted (0 when the row did not belong to this user / did not exist)
     */
    public int remove(long userId, long schemeId) throws SQLException {
        String sql = "DELETE FROM saved_schemes WHERE user_id = ? AND scheme_id = ?";
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setLong(2, schemeId);
            return ps.executeUpdate();
        }
    }

    /** executeQuery(): the signed-in user's saved schemes, newest first. */
    public List<SavedScheme> findByUser(long userId) throws SQLException {
        String sql = "SELECT ss.scheme_id, s.name, c.name AS category_name, s.application_url, ss.created_at"
                + " FROM saved_schemes ss"
                + " INNER JOIN schemes s ON s.id = ss.scheme_id"
                + " INNER JOIN categories c ON c.id = s.category_id"
                + " WHERE ss.user_id = ?"
                + " ORDER BY ss.created_at DESC, ss.scheme_id DESC";
        List<SavedScheme> list = new ArrayList<>();
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    SavedScheme s = new SavedScheme();
                    s.setSchemeId(rs.getLong("scheme_id"));
                    s.setSchemeName(rs.getString("name"));
                    s.setCategoryName(rs.getString("category_name"));
                    s.setApplicationUrl(rs.getString("application_url"));
                    // DATETIME -> LocalDateTime keeps the stored wall-clock time (no time-zone shift)
                    s.setSavedAt(rs.getObject("created_at", LocalDateTime.class));
                    list.add(s);
                }
            }
        }
        return list;
    }
}
