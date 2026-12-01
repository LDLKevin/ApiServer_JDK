package com.eitc.apiserver.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Collects the endpoints declared in {@code com.eitc.apiserver.api.Routes}.
 *
 * <p>Every path must be {@code /api/{category}/{service}}, both segments lower-case
 * letters and digits. The category and service also name the endpoint's log file.
 */
public final class RouteRegistry {

    private static final Pattern PATH_PATTERN =
            Pattern.compile("/api/([a-z0-9]+)/([a-z0-9]+)");

    private final Map<String, Route> routes = new LinkedHashMap<>();

    RouteRegistry() {
    }

    /**
     * Registers an endpoint. Throws when the path is malformed or already registered,
     * which stops the server from starting.
     */
    public void add(String path, ApiHandler handler) {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(handler, "handler");

        Matcher matcher = PATH_PATTERN.matcher(path);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Route path must be /api/{category}/{service} "
                    + "using lower-case letters and digits only: " + path);
        }
        if (routes.containsKey(path)) {
            throw new IllegalArgumentException("Route is registered twice: " + path);
        }

        routes.put(path, new Route(path, matcher.group(1), matcher.group(2), handler,
                normalizeMethods(path, handler.methods())));
    }

    Map<String, Route> toMap() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(routes));
    }

    private static Set<String> normalizeMethods(String path, Set<String> methods) {
        if (methods == null || methods.isEmpty()) {
            throw new IllegalArgumentException("Handler declares no HTTP methods: " + path);
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String method : methods) {
            normalized.add(method.trim().toUpperCase(Locale.ROOT));
        }
        return Collections.unmodifiableSet(normalized);
    }
}
