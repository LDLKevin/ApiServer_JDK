package com.eitc.apiserver.core.db;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import com.eitc.apiserver.core.config.AppConfig;
import com.eitc.apiserver.core.config.ConfigIni;
import com.eitc.apiserver.core.config.ConfigIni.OracleEndpoint;
import com.eitc.apiserver.core.config.ConnectionSettings;

/**
 * The named database connections available to repositories, built once per
 * server start. Use {@link #getDefault()} unless an endpoint needs another database.
 */
public final class Databases {

    public static final String DEFAULT = AppConfig.DEFAULT_CONNECTION;

    private static final String DRIVER_CLASS = "oracle.jdbc.OracleDriver";
    private static final int TEST_LOGIN_TIMEOUT_SECONDS = 10;

    private final Map<String, ConnectionProvider> providers;

    public Databases(Collection<DatabaseConfig> configs) {
        loadDriver();
        Map<String, ConnectionProvider> map = new LinkedHashMap<>();
        for (DatabaseConfig config : configs) {
            map.put(config.getName(), new OracleConnectionProvider(config));
        }
        if (!map.containsKey(DEFAULT)) {
            throw new IllegalStateException("The " + DEFAULT + " database connection is not configured");
        }
        this.providers = Collections.unmodifiableMap(map);
    }

    /**
     * Resolves every connection in {@code .env} against Config.ini (read now, once per
     * server start). Throws {@link IllegalStateException} naming the missing file,
     * section or field.
     */
    public static Databases fromConfig(AppConfig config) {
        ConfigIni ini = ConfigIni.load(config.configIniPath());
        List<DatabaseConfig> resolved = new ArrayList<>();
        for (ConnectionSettings connection : config.connections()) {
            OracleEndpoint endpoint;
            try {
                endpoint = ini.endpoint(connection.section());
            } catch (IllegalStateException exception) {
                throw new IllegalStateException("連線 " + connection.name() + "："
                        + exception.getMessage(), exception);
            }
            resolved.add(new DatabaseConfig(connection.name(), endpoint.jdbcUrl(),
                    connection.username(), connection.password()));
        }
        return new Databases(resolved);
    }

    /**
     * Opens and closes one connection to check the settings; used by the GUI.
     *
     * @return the JDBC URL that was used
     */
    public static String testConnection(Path configIniPath, ConnectionSettings connection)
            throws SQLException {
        loadDriver();
        String url = ConfigIni.load(configIniPath).endpoint(connection.section()).jdbcUrl();
        DriverManager.setLoginTimeout(TEST_LOGIN_TIMEOUT_SECONDS);
        try (Connection opened = DriverManager.getConnection(
                url, connection.username(), connection.password())) {
            if (!opened.isValid(TEST_LOGIN_TIMEOUT_SECONDS)) {
                throw new SQLException("Connection opened but did not respond: " + url);
            }
            return url;
        }
    }

    /** The {@value #DEFAULT} connection. */
    public ConnectionProvider getDefault() {
        return get(DEFAULT);
    }

    /** A connection by name; throws when it is not configured, which stops the server from starting. */
    public ConnectionProvider get(String name) {
        ConnectionProvider provider = providers.get(name);
        if (provider == null) {
            throw new IllegalStateException("Database connection is not configured: " + name
                    + " (configured: " + new TreeSet<>(providers.keySet()) + ")");
        }
        return provider;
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
