package com.eitc.apiserver.core.logging;

/**
 * MDC keys shared by the framework and {@code logback-apiserver.xml}.
 */
public final class LogKeys {

    /** {@code "<category>/<version>/<service>"} while a request is being handled; selects the route log file. */
    public static final String ROUTE = "apiRoute";

    /** Client IP (right-most {@code X-Forwarded-For}, else the TCP peer) while a request is handled. */
    public static final String CLIENT_IP = "clientIp";

    private LogKeys() {
    }
}
