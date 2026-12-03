package com.eitc.apiserver.core;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What {@link RequestDispatcher} decided to send: the HTTP status, headers and the JSON
 * body of an {@link ApiResult}. The HTTP adapter writes it as is.
 */
record OutgoingResponse(int status, Map<String, String> headers, String body) {

    private static final String CONTENT_TYPE = "application/json; charset=UTF-8";

    OutgoingResponse {
        headers = Map.copyOf(headers);
    }

    /** A JSON response; {@code extraHeaders} are added after Content-Type (e.g. Allow). */
    static OutgoingResponse json(int status, String body, Map<String, String> extraHeaders) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", CONTENT_TYPE);
        headers.putAll(extraHeaders);
        return new OutgoingResponse(status, headers, body);
    }
}
