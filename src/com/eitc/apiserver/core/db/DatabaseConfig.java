package com.eitc.apiserver.core.db;

/**
 * Resolved settings for one named database connection.
 */
public final class DatabaseConfig {

    private final String name;
    private final String url;
    private final String user;
    private final String password;

    public DatabaseConfig(String name, String url, String user, String password) {
        this.name = name;
        this.url = url;
        this.user = user;
        this.password = password;
    }

    public String getName() {
        return name;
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
}
