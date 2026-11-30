package com.eitc.apiserver;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import com.sun.net.httpserver.HttpExchange;

/**
 * Parses URL query strings and application/x-www-form-urlencoded bodies.
 */
public final class RequestParameters {

    private static final int MAX_FORM_SIZE_BYTES = 8 * 1024;
    private static final ThreadLocal<String> BODY_FOR_LOG = new ThreadLocal<>();

    private RequestParameters() {
        // Utility class; do not instantiate.
    }

    public static Map<String, String> fromQuery(HttpExchange exchange) {
        return parse(exchange.getRequestURI().getRawQuery());
    }

    public static Map<String, String> fromFormBody(HttpExchange exchange) throws IOException {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null
                || !contentType.toLowerCase(Locale.ROOT)
                        .startsWith("application/x-www-form-urlencoded")) {
            throw new IllegalArgumentException(
                    "Content-Type must be application/x-www-form-urlencoded");
        }

        Map<String, String> parameters = parse(readLimited(exchange.getRequestBody()));
        BODY_FOR_LOG.set(formatForLog(parameters));
        return parameters;
    }

    public static String getBodyForLog() {
        return BODY_FOR_LOG.get();
    }

    public static void clearBodyForLog() {
        BODY_FOR_LOG.remove();
    }

    public static String require(Map<String, String> parameters, String name) {
        if (!parameters.containsKey(name)) {
            throw new IllegalArgumentException("Missing parameter: " + name);
        }
        return parameters.get(name);
    }

    private static Map<String, String> parse(String encodedParameters) {
        if (encodedParameters == null || encodedParameters.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<String, String> parameters = new LinkedHashMap<>();
        String[] pairs = encodedParameters.split("&");

        for (String pair : pairs) {
            if (pair.isEmpty()) {
                continue;
            }

            String[] keyAndValue = pair.split("=", 2);
            String key = decode(keyAndValue[0]);
            String value = keyAndValue.length == 2 ? decode(keyAndValue[1]) : "";

            if (key.isEmpty()) {
                throw new IllegalArgumentException("Parameter name must not be empty");
            }
            if (parameters.containsKey(key)) {
                throw new IllegalArgumentException("Duplicate parameter: " + key);
            }

            parameters.put(key, value);
        }

        return parameters;
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8.name());
        } catch (Exception exception) {
            throw new IllegalArgumentException("Invalid URL-encoded parameter", exception);
        }
    }

    private static String formatForLog(Map<String, String> parameters) {
        StringBuilder logValue = new StringBuilder();

        for (Map.Entry<String, String> entry : parameters.entrySet()) {
            if (logValue.length() > 0) {
                logValue.append('&');
            }

            String key = entry.getKey();
            String lowerCaseKey = key.toLowerCase(Locale.ROOT);
            boolean sensitive = lowerCaseKey.contains("password")
                    || lowerCaseKey.contains("token")
                    || lowerCaseKey.contains("secret");

            logValue.append(key)
                    .append('=')
                    .append(sensitive ? "<masked>" : entry.getValue());
        }

        return logValue.toString();
    }

    private static String readLimited(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        int totalBytes = 0;
        int bytesRead;

        while ((bytesRead = input.read(buffer)) != -1) {
            totalBytes += bytesRead;
            if (totalBytes > MAX_FORM_SIZE_BYTES) {
                throw new IllegalArgumentException("Request body is too large");
            }
            output.write(buffer, 0, bytesRead);
        }

        return new String(output.toByteArray(), StandardCharsets.UTF_8);
    }
}
