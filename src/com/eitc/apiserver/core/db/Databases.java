package com.eitc.apiserver.core.db;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;

/**
 * The named database connections available to repositories, built once per
 * server start. Use {@link #getDefault()} unless an endpoint needs another database.
 */
public final class Databases {

    public static final String DEFAULT = "DEFAULT";

    private static final String DRIVER_CLASS = "oracle.jdbc.OracleDriver";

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
     * Temporary: reads the DEFAULT connection from DB_URL, DB_USER and DB_PASSWORD.
     * Replaced by .env + Config.ini.
     */
    public static Databases fromEnvironment() {
        return new Databases(Collections.singletonList(new DatabaseConfig(DEFAULT,
                requireEnvironmentVariable("DB_URL"),
                requireEnvironmentVariable("DB_USER"),
                requireEnvironmentVariable("DB_PASSWORD"))));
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

    private static String requireEnvironmentVariable(String name) {
        String value = System.getenv(name);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalStateException("Required environment variable is not set: " + name);
        }
        return value;
    }
}
