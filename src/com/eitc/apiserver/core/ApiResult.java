package com.eitc.apiserver.core;

import java.util.Optional;

/**
 * What an {@link ApiHandler} returns. The framework serializes it to JSON as
 * {@code {"code":0,"message":"操作成功","data":...}}.
 *
 * <ul>
 * <li>{@code code}: {@link #SUCCESS} (0) or {@link #FAILURE} (1), nothing else.</li>
 * <li>{@code data}: any object, usually a {@code record} or a {@code List} of records
 * from the database. Gson serializes it; {@code null} fields are written as {@code null}.</li>
 * <li>The HTTP status is carried alongside but is not part of the body:
 * {@code success} is always 200, {@code error} is 400 unless given.</li>
 * </ul>
 *
 * <p>Pitfall: {@code success("新增成功")} calls {@link #success(Object)} and puts the text
 * in {@code data}. For a message without data write {@code success("新增成功", null)}.
 *
 * @param <T> type of {@code data}
 */
public final class ApiResult<T> {

    public static final int SUCCESS = 0;
    public static final int FAILURE = 1;
    public static final String DEFAULT_SUCCESS_MESSAGE = "操作成功";

    private final transient int httpStatus;
    private final int code;
    private final String message;
    private final T data;

    private ApiResult(int httpStatus, int code, String message, T data) {
        this.httpStatus = httpStatus;
        this.code = code;
        this.message = message;
        this.data = data;
    }

    /** 200, {@code message} "操作成功", {@code data} null. */
    public static <T> ApiResult<T> success() {
        return new ApiResult<>(200, SUCCESS, DEFAULT_SUCCESS_MESSAGE, null);
    }

    /** 200, {@code message} "操作成功". */
    public static <T> ApiResult<T> success(T data) {
        return new ApiResult<>(200, SUCCESS, DEFAULT_SUCCESS_MESSAGE, data);
    }

    /** 200 with a custom message; {@code data} may be {@code null}. */
    public static <T> ApiResult<T> success(String message, T data) {
        return new ApiResult<>(200, SUCCESS, requireMessage(message), data);
    }

    /** {@code success(value)} when present, otherwise 404 "查無資料". For lookups by key. */
    public static <T> ApiResult<T> found(Optional<T> value) {
        return value.isPresent() ? success(value.get()) : error(404, "查無資料");
    }

    /** 400 (bad parameters or data), {@code data} null. */
    public static <T> ApiResult<T> error(String message) {
        return error(400, message);
    }

    /**
     * Failure with an explicit HTTP status, e.g. {@code error(404, "查無資料")} or
     * {@code error(409, "資料已存在")}. {@code httpStatus} must be 400–599.
     */
    public static <T> ApiResult<T> error(int httpStatus, String message) {
        if (httpStatus < 400 || httpStatus > 599) {
            throw new IllegalStateException("error() needs a 4xx/5xx status, got " + httpStatus);
        }
        return new ApiResult<>(httpStatus, FAILURE, requireMessage(message), null);
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    public T getData() {
        return data;
    }

    private static String requireMessage(String message) {
        if (message == null || message.isBlank()) {
            throw new IllegalStateException("ApiResult message must not be empty");
        }
        return message;
    }
}
