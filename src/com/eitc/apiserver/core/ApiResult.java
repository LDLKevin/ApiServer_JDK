package com.eitc.apiserver.core;

import java.util.Objects;

/**
 * HTTP status and JSON body returned by an {@link ApiHandler}.
 *
 * <p>Build JSON by hand and pass every dynamic value through
 * {@link JsonUtil#quote(String)}.
 */
public final class ApiResult {

    private final int statusCode;
    private final String body;

    private ApiResult(int statusCode, String body) {
        if (statusCode < 100 || statusCode > 599) {
            throw new IllegalArgumentException("Invalid HTTP status: " + statusCode);
        }
        this.statusCode = statusCode;
        this.body = Objects.requireNonNull(body, "body");
    }

    /** Any status with a raw JSON body. */
    public static ApiResult of(int statusCode, String jsonBody) {
        return new ApiResult(statusCode, jsonBody);
    }

    /** 200 with a raw JSON body. */
    public static ApiResult ok(String jsonBody) {
        return new ApiResult(200, jsonBody);
    }

    /** 201 with a raw JSON body. */
    public static ApiResult created(String jsonBody) {
        return new ApiResult(201, jsonBody);
    }

    /** Any status with body {@code {"error":"<message>"}}. */
    public static ApiResult error(int statusCode, String message) {
        return new ApiResult(statusCode, "{\"error\":" + JsonUtil.quote(message) + "}");
    }

    /** 400 with body {@code {"error":"<message>"}}. */
    public static ApiResult badRequest(String message) {
        return error(400, message);
    }

    /** 404 with body {@code {"error":"<message>"}}. */
    public static ApiResult notFound(String message) {
        return error(404, message);
    }

    /** 409 with body {@code {"error":"<message>"}}. */
    public static ApiResult conflict(String message) {
        return error(409, message);
    }

    public int getStatusCode() {
        return statusCode;
    }

    public String getBody() {
        return body;
    }
}
