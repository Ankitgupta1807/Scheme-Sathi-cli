package com.schemesathi.cli.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import com.schemesathi.cli.model.Option;
import com.schemesathi.cli.util.DBConnection;

/**
 * Reads the allowed answers for profile questions (occupation, gender, education level)
 * from the existing {@code attribute_options} table, so the CLI never hard-codes them and
 * always stores the same codes the eligibility rules use.
 */
public class LookupDAO {

    public List<Option> findOptions(String attributeCode) throws SQLException {
        String sql = "SELECT option_code, label FROM attribute_options"
                + " WHERE attribute_code = ? AND is_active = TRUE ORDER BY sort_order, label";
        List<Option> list = new ArrayList<>();
        try (Connection con = DBConnection.getConnection();PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, attributeCode);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new Option(rs.getString("option_code"), rs.getString("label")));
                }
            }
        }
        return list;
    }
}
