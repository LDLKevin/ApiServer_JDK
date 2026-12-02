package com.eitc.apiserver.core.logging;

/**
 * MDC keys shared by the framework and {@code logback-apiserver.xml}.
 */
public final class LogKeys {

    /** {@code "<category>/<service>"} while a request is being handled; selects the route log file. */
    public static final String ROUTE = "apiRoute";

    private LogKeys() {
    }
}
