package com.eitc.apiserver.core;

import java.util.Set;

/**
 * One registered endpoint: {@code /api/{category}/{service}} mapped to a handler.
 */
final class Route {

    private final String path;
    private final String category;
    private final String service;
    private final ApiHandler handler;
    private final Set<String> methods;

    Route(String path, String category, String service, ApiHandler handler,
            Set<String> methods) {
        this.path = path;
        this.category = category;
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

    String service() {
        return service;
    }

    ApiHandler handler() {
        return handler;
    }

    /** Upper-case methods, in the order the handler declared them. */
    Set<String> methods() {
        return methods;
    }
}
