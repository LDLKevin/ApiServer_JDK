package com.eitc.apiserver.core;

import java.util.Set;

/**
 * Contract implemented by every API endpoint.
 *
 * <p>The framework has already matched the route, checked the HTTP method
 * against {@link #methods()} and parsed the parameters before calling
 * {@link #handle(ApiRequest)}. Error mapping is also done by the framework:
 * <ul>
 * <li>{@link IllegalArgumentException} becomes 400 and its message is returned
 * to the client, so write those messages for API callers;</li>
 * <li>an Oracle unique-constraint violation (ORA-00001) becomes 409;</li>
 * <li>any other exception becomes a generic 500, with details only in the log.</li>
 * </ul>
 */
public interface ApiHandler {

    /**
     * Returns the HTTP methods this endpoint accepts, e.g. {@code Set.of("GET", "POST")}.
     */
    Set<String> methods();

    /**
     * Handles one request: {@code ApiResult.success(data)} or {@code ApiResult.error(...)}.
     * The framework serializes the result to JSON.
     */
    ApiResult<?> handle(ApiRequest request) throws Exception;
}
