package com.eitc.apiserver;

import java.util.Set;

import com.sun.net.httpserver.HttpExchange;

/**
 * Defines the contract implemented by every API handler.
 */
public interface ApiHandler {

    /**
     * Returns the HTTP methods accepted by this handler.
     */
    Set<String> methods();

    /**
     * Handles a request and returns its HTTP status and JSON response body.
     */
    ApiResult handle(HttpExchange exchange) throws Exception;
}
