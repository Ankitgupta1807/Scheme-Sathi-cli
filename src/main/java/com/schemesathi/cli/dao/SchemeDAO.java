package com.schemesathi.cli.dao;

import com.schemesathi.cli.model.EligibilityRule;
import com.schemesathi.cli.model.Scheme;
import com.schemesathi.cli.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Read-only access to the existing scheme catalogue: schemes, categories, departments,
 * scheme_benefits, eligibility_criteria, scheme_documents / required_documents and eligibility_rules.
 *
 * Statement vs PreparedStatement:
 *  - java.sql.Statement is used ONLY for fixed SQL text that contains no user input
 *    (counting schemes, the category summary, loading all schemes and rules for eligibility).
 *  - PreparedStatement is used whenever a value comes from the user (page number, search
 *    text, scheme id).
 */
public class SchemeDAO {

    private static final String SCHEME_COLUMNS =
            "s.id, s.name, s.short_name, s.short_description, s.application_url, s.is_verified, c.name AS category_name";

    // ---------------------------------------------------------------- Statement (static SQL)

    /** Statement + executeQuery(): fixed SQL, nothing from the user is involved. */
    public int countActiveSchemes() throws SQLException {
        String sql = "SELECT COUNT(*) FROM schemes WHERE is_active = TRUE";
        try (Connection con = DBConnection.getConnection();
             Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    /**
     * Statement: category name with the number of active schemes in it
     * (LEFT JOIN + GROUP BY + COUNT, so empty categories show 0).
     */
    public List<String[]> findCategorySummary() throws SQLException {
        String sql = "SELECT c.name, COUNT(s.id) AS total"
                + " FROM categories c"
                + " LEFT JOIN schemes s ON s.category_id = c.id AND s.is_active = TRUE"
                + " WHERE c.is_active = TRUE"
                + " GROUP BY c.id, c.name, c.sort_order"
                + " ORDER BY c.sort_order, c.name";
        List<String[]> rows = new ArrayList<>();
        try (Connection con = DBConnection.getConnection();
             Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                rows.add(new String[] {rs.getString("name"), String.valueOf(rs.getInt("total"))});
            }
        }
        return rows;
    }

    /** Statement: every active scheme (the eligibility checker compares the user with all of them). */
    public List<Scheme> findAllActive() throws SQLException {
        String sql = "SELECT " + SCHEME_COLUMNS
                + " FROM schemes s INNER JOIN categories c ON c.id = s.category_id"
                + " WHERE s.is_active = TRUE ORDER BY s.name";
        List<Scheme> list = new ArrayList<>();
        try (Connection con = DBConnection.getConnection();
             Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                list.add(mapSummary(rs));
            }
        }
        return list;
    }

    /** Statement: all stored eligibility rules of active schemes, grouped by scheme id. */
    public Map<Long, List<EligibilityRule>> findRulesOfActiveSchemes() throws SQLException {
        String sql = "SELECT r.id, r.scheme_id, r.rule_group, r.attribute_code, r.operator, r.value_json,"
                + " r.is_mandatory, r.is_verified, r.description"
                + " FROM eligibility_rules r INNER JOIN schemes s ON s.id = r.scheme_id"
                + " WHERE s.is_active = TRUE"
                + " ORDER BY r.scheme_id, r.rule_group, r.id";
        Map<Long, List<EligibilityRule>> byScheme = new LinkedHashMap<>();
        try (Connection con = DBConnection.getConnection();
             Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                EligibilityRule r = new EligibilityRule();
                r.setId(rs.getLong("id"));
                r.setSchemeId(rs.getLong("scheme_id"));
                r.setRuleGroup(rs.getString("rule_group"));
                r.setAttributeCode(rs.getString("attribute_code"));
                r.setOperator(rs.getString("operator"));
                r.setValueJson(rs.getString("value_json"));
                r.setMandatory(rs.getBoolean("is_mandatory"));
                r.setVerified(rs.getBoolean("is_verified"));
                r.setDescription(rs.getString("description"));
                byScheme.computeIfAbsent(r.getSchemeId(), k -> new ArrayList<>()).add(r);
            }
        }
        return byScheme;
    }

    // ---------------------------------------------------------------- PreparedStatement (user input)

    /** One page of the catalogue: LIMIT ? OFFSET ? bound with setInt. */
    public List<Scheme> findPage(int pageSize, int offset) throws SQLException {
        String sql = "SELECT " + SCHEME_COLUMNS
                + " FROM schemes s INNER JOIN categories c ON c.id = s.category_id"
                + " WHERE s.is_active = TRUE"
                + " ORDER BY c.sort_order, s.name"
                + " LIMIT ? OFFSET ?";
        List<Scheme> list = new ArrayList<>();
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, pageSize);
            ps.setInt(2, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapSummary(rs));
                }
            }
        }
        return list;
    }

    /**
     * Search by scheme name / short name. The pattern is built in Java ('%' + escaped text + '%')
     * and passed with setString; the SQL text itself never changes, so input like
     *   %' OR 1=1 --
     * is just a (non-matching) search string.
     */
    public List<Scheme> searchByName(String likePattern, int maxRows) throws SQLException {
        String sql = "SELECT " + SCHEME_COLUMNS
                + " FROM schemes s INNER JOIN categories c ON c.id = s.category_id"
                + " WHERE s.is_active = TRUE"
                + " AND (s.name LIKE ? ESCAPE '!' OR s.short_name LIKE ? ESCAPE '!')"
                + " ORDER BY s.name"
                + " LIMIT ?";
        List<Scheme> list = new ArrayList<>();
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, likePattern);
            ps.setString(2, likePattern);
            ps.setInt(3, maxRows);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapSummary(rs));
                }
            }
        }
        return list;
    }

    /** True when an active scheme with this id exists. */
    public boolean isActiveScheme(long schemeId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM schemes WHERE id = ? AND is_active = TRUE";
        try (Connection con = DBConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, schemeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    /**
     * Full details of one scheme: the scheme row plus its benefits, eligibility criteria and
     * required documents (four PreparedStatements on one Connection).
     *
     * @return null when no active scheme has this id
     */
    public Scheme findDetailsById(long schemeId) throws SQLException {
        String schemeSql = "SELECT s.id, s.name, s.short_name, s.level, s.short_description, s.detailed_description,"
                + " s.benefits_text, s.eligibility_text, s.application_url, s.portal_name, s.deadline_text,"
                + " s.is_verified, c.name AS category_name, d.name AS department_name"
                + " FROM schemes s"
                + " INNER JOIN categories c ON c.id = s.category_id"
                + " LEFT JOIN departments d ON d.id = s.department_id"
                + " WHERE s.id = ? AND s.is_active = TRUE";
        String benefitsSql = "SELECT title, benefit_text FROM scheme_benefits WHERE scheme_id = ? ORDER BY sort_order";
        String criteriaSql = "SELECT criterion_text FROM eligibility_criteria WHERE scheme_id = ? ORDER BY sort_order";
        String documentsSql = "SELECT rd.name, sd.is_mandatory, sd.note"
                + " FROM scheme_documents sd INNER JOIN required_documents rd ON rd.id = sd.document_id"
                + " WHERE sd.scheme_id = ? ORDER BY sd.sort_order, rd.name";

        try (Connection con = DBConnection.getConnection()) {
            Scheme s;
            try (PreparedStatement ps = con.prepareStatement(schemeSql)) {
                ps.setLong(1, schemeId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return null;
                    }
                    s = new Scheme();
                    s.setId(rs.getLong("id"));
                    s.setName(rs.getString("name"));
                    s.setShortName(rs.getString("short_name"));
                    s.setLevel(rs.getString("level"));
                    s.setShortDescription(rs.getString("short_description"));
                    s.setDetailedDescription(rs.getString("detailed_description"));
                    s.setBenefitsText(rs.getString("benefits_text"));
                    s.setEligibilityText(rs.getString("eligibility_text"));
                    s.setApplicationUrl(rs.getString("application_url"));
                    s.setPortalName(rs.getString("portal_name"));
                    s.setDeadlineText(rs.getString("deadline_text"));
                    s.setVerified(rs.getBoolean("is_verified"));
                    s.setCategoryName(rs.getString("category_name"));
                    s.setDepartmentName(rs.getString("department_name"));
                }
            }
            try (PreparedStatement ps = con.prepareStatement(benefitsSql)) {
                ps.setLong(1, schemeId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String title = rs.getString("title");
                        String text = rs.getString("benefit_text");
                        s.getBenefits().add(title == null || title.isBlank() ? text : title + ": " + text);
                    }
                }
            }
            try (PreparedStatement ps = con.prepareStatement(criteriaSql)) {
                ps.setLong(1, schemeId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        s.getEligibilityCriteria().add(rs.getString("criterion_text"));
                    }
                }
            }
            try (PreparedStatement ps = con.prepareStatement(documentsSql)) {
                ps.setLong(1, schemeId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String doc = rs.getString("name");
                        String note = rs.getString("note");
                        if (note != null && !note.isBlank()) {
                            doc += " (" + note + ")";
                        }
                        if (!rs.getBoolean("is_mandatory")) {
                            doc += " [if applicable]";
                        }
                        s.getRequiredDocuments().add(doc);
                    }
                }
            }
            return s;
        }
    }

    private static Scheme mapSummary(ResultSet rs) throws SQLException {
        Scheme s = new Scheme();
        s.setId(rs.getLong("id"));
        s.setName(rs.getString("name"));
        s.setShortName(rs.getString("short_name"));
        s.setShortDescription(rs.getString("short_description"));
        s.setApplicationUrl(rs.getString("application_url"));
        s.setVerified(rs.getBoolean("is_verified"));
        s.setCategoryName(rs.getString("category_name"));
        return s;
    }
}
