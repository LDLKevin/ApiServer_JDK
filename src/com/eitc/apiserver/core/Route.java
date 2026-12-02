package com.eitc.apiserver.core;

import java.util.Set;

/**
 * One built endpoint: {@code /api/{category}/v{version}/{service}} mapped to a handler.
 */
final class Route {

    private final String path;
    private final String category;
    private final String version;
    private final String service;
    private final ApiHandler handler;
    private final Set<String> methods;

    Route(String path, String category, String version, String service, ApiHandler handler,
            Set<String> methods) {
        this.path = path;
        this.category = category;
        this.version = version;
        this.service = service;
        this.handler = handler;
        this.methods = methods;
    }

    String path() {
        return path;
    }

    String category() {
        return category;
    }

    /** e.g. {@code "v1"}. */
    String version() {
        return version;
    }

    String service() {
        return service;
    }

    /** {@code "<category>/<version>/<service>"}: the route log file, without {@code .log}. */
    String logKey() {
        return category + "/" + version + "/" + service;
    }

    ApiHandler handler() {
        return handler;
    }

    /** Upper-case methods, in the order the handler declared them. */
    Set<String> methods() {
        return methods;
    }
}
