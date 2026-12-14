package com.schemesathi.cli.util;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Enumeration;

/**
 * JDBC connectivity utility.
 *
 * JDBC architecture used by this project:
 *
 *   Java CLI (Main, services, DAOs)
 *        |   java.sql.* interfaces: DriverManager, Connection, Statement, PreparedStatement, ResultSet
 *        v
 *   JDBC API  (part of the JDK, module java.sql)
 *        |
 *        v
 *   MySQL Connector/J  (com.mysql.cj.jdbc.Driver, a Type 4 "thin" pure-Java driver that speaks
 *        |              the MySQL network protocol directly; no native client library needed)
 *        v
 *   MySQL 8.0 server  -> database scheme_sathi (shared with the SchemeSathi website)
 *
 * Every DAO method opens its own Connection with {@link #getConnection()} inside a
 * try-with-resources block, so the connection is always closed even when an exception occurs.
 */
public final class DBConnection {

    /** Fully-qualified class name of the MySQL Connector/J driver (JDBC driver class). */
    public static final String DRIVER_CLASS = "com.mysql.cj.jdbc.Driver";

    private static final String DEFAULT_PARAMS =
            "sslMode=DISABLED&allowPublicKeyRetrieval=true&connectionTimeZone=UTC&characterEncoding=utf8";

    private static String url;
    private static String user;
    private static String password;

    private DBConnection() {
    }

    /**
     * Builds the JDBC URL from configuration (no hard-coded credentials).
     *
     * JDBC URL format:  jdbc:mysql://HOST:PORT/DATABASE?property=value&property=value
     *   jdbc         - protocol
     *   mysql        - sub-protocol, selects the MySQL driver
     *   HOST:PORT    - MySQL server address (default localhost:3306)
     *   DATABASE     - schema to use (scheme_sathi)
     *   ?params      - driver properties (TLS mode, time zone, character encoding)
     */
    public static synchronized void init() {
        if (url != null) {
            return;
        }
        String host = ConfigLoader.get("DB_HOST", "localhost");
        int port = ConfigLoader.getInt("DB_PORT", 3306);
        String database = ConfigLoader.get("DB_NAME", "scheme_sathi");
        String params = ConfigLoader.get("DB_JDBC_PARAMS", DEFAULT_PARAMS);
        user = ConfigLoader.require("DB_USER");
        password = ConfigLoader.require("DB_PASSWORD");
        url = "jdbc:mysql://" + host + ":" + port + "/" + database + (params.isBlank() ? "" : "?" + params);
    }

    /**
     * Loads the JDBC driver class explicitly. Since JDBC 4.0 DriverManager finds the driver
     * automatically through META-INF/services/java.sql.Driver; the explicit call is kept to
     * show the classic step and to give a clear error when the jar is missing.
     */
    public static void loadDriver() throws ClassNotFoundException {
        Class.forName(DRIVER_CLASS);
    }

    /**
     * Opens a new physical connection with DriverManager.getConnection(url, user, password).
     * The caller MUST close it - always use try-with-resources:
     * <pre>
     *   try (Connection con = DBConnection.getConnection()) { ... }
     * </pre>
     */
    public static Connection getConnection() throws SQLException {
        init();
        return DriverManager.getConnection(url, user, password);
    }

    /** JDBC URL without credentials (safe to display). */
    public static String safeUrl() {
        init();
        int q = url.indexOf('?');
        return q < 0 ? url : url.substring(0, q);
    }

    /**
     * Connectivity check used at start-up: opens a connection, reads DatabaseMetaData and
     * closes everything automatically. Returns a printable summary of the JDBC stack.
     */
    public static String testConnection() throws SQLException, ClassNotFoundException {
        loadDriver();
        try (Connection con = getConnection()) {
            DatabaseMetaData meta = con.getMetaData();
            return "JDBC stack : Java CLI -> JDBC API " + meta.getJDBCMajorVersion() + "." + meta.getJDBCMinorVersion()
                    + " -> " + meta.getDriverName() + " " + meta.getDriverVersion()
                    + " -> " + meta.getDatabaseProductName() + " " + meta.getDatabaseProductVersion()
                    + System.lineSeparator()
                    + "JDBC URL   : " + safeUrl() + "  (catalog: " + con.getCatalog() + ")"
                    + System.lineSeparator()
                    + "Config from: " + ConfigLoader.source();
        }
    }

    /**
     * Releases driver-level resources when the application exits. All Connection, Statement,
     * PreparedStatement and ResultSet objects are already closed by try-with-resources; this
     * deregisters the drivers this application loaded from DriverManager.
     */
    public static void shutdown() {
        ClassLoader own = DBConnection.class.getClassLoader();
        Enumeration<Driver> drivers = DriverManager.getDrivers();
        while (drivers.hasMoreElements()) {
            Driver d = drivers.nextElement();
            if (d.getClass().getClassLoader() == own) {
                try {
                    DriverManager.deregisterDriver(d);
                } catch (SQLException ignored) {
                    // nothing else to release
                }
            }
        }
    }
}
