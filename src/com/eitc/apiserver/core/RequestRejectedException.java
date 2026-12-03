package com.eitc.apiserver.core;

/**
 * A request the framework refuses before the handler runs, with its own HTTP status
 * (413 body too large, 415 unsupported Content-Type). The message goes to the client.
 */
final class RequestRejectedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final int httpStatus;

    RequestRejectedException(int httpStatus, String message) {
        super(message);
        this.httpStatus = httpStatus;
    }

    int httpStatus() {
        return httpStatus;
    }
}
