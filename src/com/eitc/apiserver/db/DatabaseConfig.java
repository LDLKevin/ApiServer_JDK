package com.eitc.apiserver.db;

/**
 * Database settings loaded from process environment variables.
 */
public final class DatabaseConfig {

    private final String url;
    private final String user;
    private final String password;

    private DatabaseConfig(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    public static DatabaseConfig fromEnvironment() {
        return new DatabaseConfig(
                requireEnvironmentVariable("DB_URL"),
                requireEnvironmentVariable("DB_USER"),
                requireEnvironmentVariable("DB_PASSWORD"));
    }

    public String getUrl() {
        return url;
    }

    public String getUser() {
        return user;
    }

    public String getPassword() {
        return password;
    }

    private static String requireEnvironmentVariable(String name) {
        String value = System.getenv(name);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalStateException(
                    "Required environment variable is not set: " + name);
        }
        return value;
    }
}
