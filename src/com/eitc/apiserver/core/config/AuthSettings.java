package com.eitc.apiserver.core.config;

import java.util.List;

/**
 * {@code AUTH_*} settings from {@code .env}.
 *
 * @param enabled         {@code AUTH_ENABLED}; {@code false} only on a developer's own machine
 * @param trustedProxies  {@code AUTH_TRUSTED_PROXIES}: IP literals of the WAF; only connections
 *                        from these are served while {@code enabled}
 * @param connectionName  {@code AUTH_CONNECTION}: the connection that holds WPWB_APIC
 */
public record AuthSettings(boolean enabled, List<String> trustedProxies, String connectionName) {

    public AuthSettings {
        trustedProxies = List.copyOf(trustedProxies);
    }
}
