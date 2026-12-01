package com.eitc.apiserver.core;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Immutable request/response information emitted by the HTTP server.
 */
public final class RequestLog {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    private final LocalDateTime timestamp;
    private final String remoteAddress;
    private final String clientIp;
    private final String method;
    private final String uri;
    private final String requestBody;
    private final int statusCode;
    private final String responseBody;
    private final long durationMillis;

    /**
     * @param remoteAddress TCP peer (the WAF in production)
     * @param clientIp      right-most {@code X-Forwarded-For}, or the TCP peer when absent
     */
    public RequestLog(LocalDateTime timestamp, String remoteAddress, String clientIp,
            String method, String uri, String requestBody, int statusCode, String responseBody,
            long durationMillis) {
        this.timestamp = timestamp;
        this.remoteAddress = remoteAddress;
        this.clientIp = clientIp;
        this.method = method;
        this.uri = uri;
        this.requestBody = requestBody;
        this.statusCode = statusCode;
        this.responseBody = responseBody;
        this.durationMillis = durationMillis;
    }

    /** One line for the log file; line breaks inside bodies are escaped. */
    public String toLogLine() {
        StringBuilder text = new StringBuilder();
        text.append(statusCode).append(' ').append(method).append(' ').append(uri)
                .append(' ').append(durationMillis).append("ms client ").append(clientIp)
                .append(" via ").append(remoteAddress);
        if (requestBody != null && !requestBody.isEmpty()) {
            text.append(" | request: ").append(oneLine(requestBody));
        }
        text.append(" | response: ").append(oneLine(responseBody));
        return text.toString();
    }

    private static String oneLine(String value) {
        return value == null ? "" : value.replace("\r", "\\r").replace("\n", "\\n");
    }

    public String toDisplayString() {
        StringBuilder text = new StringBuilder();
        text.append('[').append(timestamp.format(TIME_FORMAT)).append("]\n")
                .append("Client: ").append(clientIp).append(" (via ").append(remoteAddress)
                .append(")\n")
                .append("Request: ").append(method).append(' ').append(uri).append('\n');

        if (requestBody != null && !requestBody.isEmpty()) {
            text.append("Request Body: ").append(requestBody).append('\n');
        }

        text.append("Response Status: ").append(statusCode).append('\n')
                .append("Response Body: ").append(responseBody).append('\n')
                .append("Duration: ").append(durationMillis).append(" ms");
        return text.toString();
    }
}
