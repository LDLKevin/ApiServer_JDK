package com.eitc.apiserver.core;

import java.io.InputStream;
import java.net.URI;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * One HTTP request as received, before routing: what the HTTP adapter in
 * {@link ApiHttpServer} hands to {@link RequestDispatcher}. Tests build one in memory.
 *
 * @param method        HTTP method; stored upper-case
 * @param uri           request URI (path and raw query)
 * @param headers       request headers; looked up case-insensitively
 * @param body          the request body, read at most once by {@link ApiRequest}
 * @param remoteAddress the TCP peer as text, for the request log (the WAF in production)
 * @param peerIp        the TCP peer's IP, the client IP when there is no {@code X-Forwarded-For}
 */
record IncomingRequest(String method, URI uri, Map<String, List<String>> headers,
        InputStream body, String remoteAddress, String peerIp) {

    IncomingRequest {
        method = method.toUpperCase(Locale.ROOT);
        Map<String, List<String>> copy = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        headers.forEach((name, values) -> {
            if (name != null && values != null) {
                copy.put(name, List.copyOf(values));
            }
        });
        headers = Collections.unmodifiableMap(copy);
    }

    /** First value of a header, or {@code null}. */
    String header(String name) {
        List<String> values = headers.get(name);
        return values == null || values.isEmpty() ? null : values.get(0);
    }
}
