package com.eitc.apiserver.core.auth;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.eitc.apiserver.core.config.AuthSettings;
import com.eitc.apiserver.core.db.ConnectionProvider;

/**
 * Decides whether a client may call a route (see ADR 0007).
 *
 * <ul>
 * <li>Requests must arrive from a trusted proxy (the WAF), which sets
 * {@code X-Forwarded-For}. The <b>right-most</b> address is the client: it is the one the
 * WAF saw, whereas anything to its left was sent by the client and can be forged.</li>
 * <li>Grants live in WPWB_APIC, one row per IP and scope, queried on every request.
 * A scope ending in {@code /} ({@code /api/hr/}) grants a whole category; otherwise it
 * must equal the route path ({@code /api/hr/department}).</li>
 * </ul>
 */
public final class ClientAuthorizer {

    public static final String FORWARDED_FOR = "X-Forwarded-For";

    private static final String SELECT_SCOPES =
            "SELECT APIC_SCOPE FROM WPWB_APIC WHERE APIC_IP = ? AND APIC_STATUS = 'A'";

    private final List<InetAddress> trustedProxies;
    private final ConnectionProvider connections;

    public ClientAuthorizer(AuthSettings settings, ConnectionProvider connections) {
        this.trustedProxies = parseAddresses(settings.trustedProxies());
        this.connections = connections;
    }

    /** Whether the TCP peer is one of {@code AUTH_TRUSTED_PROXIES}. */
    public boolean isTrustedProxy(InetAddress remote) {
        return remote != null && trustedProxies.contains(remote);
    }

    /**
     * The right-most address of all {@code X-Forwarded-For} header values, or {@code null}
     * when there is none.
     */
    public static String clientIp(List<String> forwardedForValues) {
        if (forwardedForValues == null) {
            return null;
        }
        String last = null;
        for (String value : forwardedForValues) {
            for (String part : value.split(",")) {
                String trimmed = part.trim();
                if (!trimmed.isEmpty()) {
                    last = trimmed;
                }
            }
        }
        return last;
    }

    /** Whether an active WPWB_APIC row for {@code clientIp} grants {@code path}. */
    public boolean isAllowed(String clientIp, String path) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_SCOPES)) {
            statement.setString(1, clientIp);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    if (scopeMatches(rs.getString("APIC_SCOPE"), path)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** {@code /api/hr/} matches every {@code /api/hr/...}; anything else must match exactly. */
    static boolean scopeMatches(String scope, String path) {
        if (scope == null) {
            return false;
        }
        String normalized = scope.trim().toLowerCase(Locale.ROOT);
        return normalized.endsWith("/") ? path.startsWith(normalized) : path.equals(normalized);
    }

    private static List<InetAddress> parseAddresses(List<String> literals) {
        List<InetAddress> addresses = new ArrayList<>();
        for (String literal : literals) {
            try {
                // AppConfig has checked these are IP literals, so no DNS lookup happens here.
                addresses.add(InetAddress.getByName(literal));
            } catch (UnknownHostException exception) {
                throw new IllegalStateException("AUTH_TRUSTED_PROXIES 不是有效的 IP：" + literal,
                        exception);
            }
        }
        return addresses;
    }
}
