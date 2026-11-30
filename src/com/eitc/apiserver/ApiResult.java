package com.eitc.apiserver;

/**
 * Value returned by an API handler before it is written to the HTTP response.
 */
public final class ApiResult {

    private final int statusCode;
    private final String body;

    public ApiResult(int statusCode, String body) {
        this.statusCode = statusCode;
        this.body = body;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public String getBody() {
        return body;
    }
}
