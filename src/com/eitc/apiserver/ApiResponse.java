package com.eitc.apiserver;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import com.sun.net.httpserver.HttpExchange;

/**
 * Writes consistent JSON responses for the API server.
 */
public final class ApiResponse {

    private static final String CONTENT_TYPE = "application/json; charset=UTF-8";

    private ApiResponse() {
        // Utility class; do not instantiate.
    }

    public static void send(HttpExchange exchange, int statusCode, String body)
            throws IOException {
        byte[] responseBytes = body.getBytes(StandardCharsets.UTF_8);

        exchange.getResponseHeaders().set("Content-Type", CONTENT_TYPE);
        exchange.sendResponseHeaders(statusCode, responseBytes.length);

        try (OutputStream output = exchange.getResponseBody()) {
            output.write(responseBytes);
        }
    }

    public static void sendNotFound(HttpExchange exchange) throws IOException {
        send(exchange, 404, "{\"error\":\"API Not Found\"}");
    }

    public static void sendMethodNotAllowed(HttpExchange exchange, Set<String> allowedMethods)
            throws IOException {
        String allowedMethodList = String.join(", ", allowedMethods);
        exchange.getResponseHeaders().set("Allow", allowedMethodList);
        send(exchange, 405,
                "{\"error\":\"Method Not Allowed\",\"allowed\":\""
                        + allowedMethodList + "\"}");
    }

    public static void sendInternalServerError(HttpExchange exchange) throws IOException {
        send(exchange, 500, "{\"error\":\"Internal Server Error\"}");
    }
}
