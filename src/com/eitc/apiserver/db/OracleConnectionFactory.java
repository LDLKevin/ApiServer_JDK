package com.eitc.apiserver.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * Creates Oracle JDBC connections using the configured credentials.
 */
public final class OracleConnectionFactory {

    private static final String DRIVER_CLASS = "oracle.jdbc.OracleDriver";

    private final DatabaseConfig config;

    public OracleConnectionFactory(DatabaseConfig config) {
        this.config = config;
        loadDriver();
    }

    public Connection openConnection() throws SQLException {
        return DriverManager.getConnection(
                config.getUrl(), config.getUser(), config.getPassword());
    }

    private static void loadDriver() {
        try {
            Class.forName(DRIVER_CLASS);
        } catch (ClassNotFoundException exception) {
            throw new IllegalStateException(
                    "Oracle JDBC driver was not found on the runtime classpath", exception);
        }
    }
}
