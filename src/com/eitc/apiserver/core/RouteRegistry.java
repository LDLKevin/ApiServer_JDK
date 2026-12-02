package com.eitc.apiserver.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.eitc.apiserver.api.Routes;
import com.eitc.apiserver.core.db.Databases;

/**
 * Collects the endpoints declared in {@link Routes}.
 *
 * <p>Every path must be {@code /api/{category}/v{version}/{service}}: category and service
 * lower-case letters and digits, version a positive integer without leading zeros. The
 * three segments also name the endpoint's log file.
 *
 * <p>Declaring a route only records its path and {@link HandlerFactory}; handlers are built
 * by {@link #build} for the categories a process serves. So the list of categories is
 * available without a database (the GUI settings tab uses {@link #declaredCategories()}).
 */
public final class RouteRegistry {

    private static final Pattern PATH_PATTERN =
            Pattern.compile("/api/([a-z0-9]+)/(v[1-9][0-9]*)/([a-z0-9]+)");

    private final Map<String, Declaration> declarations = new LinkedHashMap<>();

    RouteRegistry() {
    }

    /**
     * Declares an endpoint. Throws when the path is malformed or already declared,
     * which stops the server from starting.
     */
    public void add(String path, HandlerFactory factory) {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(factory, "factory");

        Matcher matcher = PATH_PATTERN.matcher(path);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Route path must be /api/{category}/v{version}/{service} "
                    + "using lower-case letters and digits only (e.g. /api/kuanmao/v1/container): " + path);
        }
        if (declarations.containsKey(path)) {
            throw new IllegalArgumentException("Route is registered twice: " + path);
        }
        declarations.put(path, new Declaration(path, matcher.group(1), matcher.group(2),
                matcher.group(3), factory));
    }

    /** Every route in {@link Routes}, declared but not built. */
    static RouteRegistry declared() {
        RouteRegistry registry = new RouteRegistry();
        Routes.register(registry);
        return registry;
    }

    /** Categories that have at least one route in {@link Routes}, sorted. */
    public static List<String> declaredCategories() {
        return declared().categories();
    }

    /** Categories in this registry, sorted. */
    List<String> categories() {
        Set<String> categories = new java.util.TreeSet<>();
        for (Declaration declaration : declarations.values()) {
            categories.add(declaration.category);
        }
        return new ArrayList<>(categories);
    }

    /**
     * Builds the handlers of the routes whose category is in {@code categories}.
     * Every category must have at least one route; the caller checks that first.
     */
    Map<String, Route> build(Collection<String> categories, Databases databases) {
        Map<String, Route> routes = new LinkedHashMap<>();
        for (Declaration declaration : declarations.values()) {
            if (!categories.contains(declaration.category)) {
                continue;
            }
            ApiHandler handler = Objects.requireNonNull(declaration.factory.create(databases),
                    () -> "HandlerFactory returned null for " + declaration.path);
            routes.put(declaration.path, new Route(declaration.path, declaration.category,
                    declaration.version, declaration.service, handler,
                    normalizeMethods(declaration.path, handler.methods())));
        }
        return Collections.unmodifiableMap(routes);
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

    private static final class Declaration {
        final String path;
        final String category;
        final String version;
        final String service;
        final HandlerFactory factory;

        Declaration(String path, String category, String version, String service,
                HandlerFactory factory) {
            this.path = path;
            this.category = category;
            this.version = version;
            this.service = service;
            this.factory = factory;
        }
    }
}
