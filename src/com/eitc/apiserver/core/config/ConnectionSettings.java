package com.eitc.apiserver.core.config;

/**
 * One named connection from {@code .env}: {@code DB_<NAME>_SECTION / USERNAME / PASSWORD}.
 * The section is looked up in Config.ini for host, port and SID.
 */
public record ConnectionSettings(String name, String section, String username, String password) {

    @Override
    public String toString() {
        return "ConnectionSettings[name=" + name + ", section=" + section
                + ", username=" + username + "]";
    }
}
