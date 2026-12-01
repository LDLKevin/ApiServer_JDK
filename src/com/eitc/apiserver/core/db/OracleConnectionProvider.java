package com.eitc.apiserver.core.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * Opens Oracle JDBC connections for one {@link DatabaseConfig}.
 */
final class OracleConnectionProvider implements ConnectionProvider {

    private final DatabaseConfig config;

    OracleConnectionProvider(DatabaseConfig config) {
        this.config = config;
    }

    @Override
    public String name() {
        return config.getName();
    }

    @Override
    public Connection openConnection() throws SQLException {
        return DriverManager.getConnection(
                config.getUrl(), config.getUser(), config.getPassword());
    }
}
