package com.eitc.apiserver.core;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import com.eitc.apiserver.core.config.ServerSettings;
import com.eitc.apiserver.core.logging.LogKeys;

/**
 * Turns one {@link IncomingRequest} into the {@link OutgoingResponse} to send, without
 * touching the network: everything the framework does to a request lives here.
 *
 * <ol>
 * <li>Unknown route (including a category this process does not serve) → 404.</li>
 * <li>Method not in {@link ApiHandler#methods()} → 405 with {@code Allow}.</li>
 * <li>Parameters and body parsed into an {@link ApiRequest} (415, 413 and 400 on bad input).</li>
 * <li>Handler runs; its exceptions are mapped: {@link IllegalArgumentException} → 400 with
 * its message, ORA-00001 → 409, Oracle constraint errors caused by client data → 400 with a
 * fixed message, anything else → generic 500 (details only in the log).</li>
 * <li>The {@link ApiResult} is serialized; the request is written to the access log and
 * reported to the listener.</li>
 * </ol>
 *
 * MDC {@link LogKeys#CLIENT_IP} is set for the whole request and {@link LogKeys#ROUTE} from
 * the handler call to the access log line, so both land in the route log file.
 * {@link #dispatch} never throws. Responses never carry SQL, stack traces or credentials.
 */
final class RequestDispatcher {

    private static final int MAX_LOG_BODY_CHARACTERS = 2_000;
    private static final int ORACLE_UNIQUE_CONSTRAINT_ERROR = 1;
    private static final int ORACLE_CANNOT_INSERT_NULL = 1400;
    private static final int ORACLE_CANNOT_UPDATE_TO_NULL = 1407;
    private static final int ORACLE_NUMBER_PRECISION = 1438;
    private static final int ORACLE_CHECK_CONSTRAINT = 2290;
    private static final int ORACLE_PARENT_KEY_NOT_FOUND = 2291;
    private static final int ORACLE_VALUE_TOO_LARGE = 12899;
    private static final String FORWARDED_FOR = "X-Forwarded-For";
    private static final OutgoingResponse INTERNAL_ERROR = OutgoingResponse.json(500,
            JsonUtil.toJson(ApiResult.error(500, "伺服器錯誤")), Map.of());
    private static final Logger LOG = LoggerFactory.getLogger(RequestDispatcher.class);
    private static final Logger ACCESS = LoggerFactory.getLogger("com.eitc.apiserver.access");

    private final Map<String, Route> routes;
    private final ServerSettings settings;
    private final ServerEventListener listener;

    /**
     * @param routes   built routes by path (only the served categories)
     * @param settings body size limits
     * @param listener receives {@code onRequest} and {@code onServerError}; must not throw
     */
    RequestDispatcher(Map<String, Route> routes, ServerSettings settings,
            ServerEventListener listener) {
        this.routes = routes;
        this.settings = settings;
        this.listener = listener;
    }

    /** Paths of the routes this dispatcher serves, in declaration order. */
    List<String> paths() {
        return List.copyOf(routes.keySet());
    }

    OutgoingResponse dispatch(IncomingRequest request) {
        long startedAt = System.nanoTime();
        String uri = request.uri().toASCIIString();
        String clientIp = forwardedClientIp(request.headers().get(FORWARDED_FOR));
        if (clientIp == null) {
            clientIp = request.peerIp();
        }
        MDC.put(LogKeys.CLIENT_IP, clientIp);

        String[] requestBody = new String[1];
        OutgoingResponse response;
        try {
            response = respond(request, requestBody);
        } catch (Exception exception) {
            LOG.error("Unhandled exception for {} {}", request.method(), uri, exception);
            listener.onServerError(exception);
            response = INTERNAL_ERROR;
        }

        try {
            RequestLog requestLog = new RequestLog(
                    LocalDateTime.now(),
                    request.remoteAddress(),
                    clientIp,
                    request.method(),
                    uri,
                    truncate(requestBody[0]),
                    response.status(),
                    truncate(response.body()),
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt));
            ACCESS.info(requestLog.toLogLine());
            listener.onRequest(requestLog);
        } finally {
            MDC.remove(LogKeys.ROUTE);
            MDC.remove(LogKeys.CLIENT_IP);
        }
        return response;
    }

    /** @param requestBody receives the masked body for the log once it has been parsed */
    private OutgoingResponse respond(IncomingRequest request, String[] requestBody)
            throws Exception {
        Route route = routes.get(request.uri().getPath());
        if (route == null) {
            return toResponse(ApiResult.error(404, "API 不存在"), Map.of());
        }
        if (!route.methods().contains(request.method())) {
            String allowed = String.join(", ", route.methods());
            return toResponse(ApiResult.error(405, "不支援此 HTTP 方法，可用：" + allowed),
                    Map.of("Allow", allowed));
        }

        MDC.put(LogKeys.ROUTE, route.logKey());
        ApiResult<?> result;
        try {
            ApiRequest apiRequest = ApiRequest.parse(request, route, settings);
            requestBody[0] = apiRequest.bodyForLog();
            result = route.handler().handle(apiRequest);
            if (result == null) {
                throw new IllegalStateException("Handler returned null for " + route.path());
            }
        } catch (RequestRejectedException exception) {
            result = ApiResult.error(exception.httpStatus(), exception.getMessage());
        } catch (IllegalArgumentException exception) {
            result = ApiResult.error(exception.getMessage() == null
                    ? "請求參數錯誤" : exception.getMessage());
        } catch (SQLException exception) {
            result = constraintError(exception);
            if (result == null) {
                throw exception;
            }
        }
        return toResponse(result, Map.of());
    }

    private static OutgoingResponse toResponse(ApiResult<?> result, Map<String, String> headers) {
        return OutgoingResponse.json(result.getHttpStatus(), JsonUtil.toJson(result), headers);
    }

    /**
     * Oracle errors caused by the client's data, mapped to a response; {@code null} for
     * anything else (→ 500). The messages never include SQL or constraint names.
     */
    private static ApiResult<?> constraintError(SQLException exception) {
        switch (exception.getErrorCode()) {
            case ORACLE_UNIQUE_CONSTRAINT_ERROR:
                return ApiResult.error(409, "資料已存在");
            case ORACLE_CANNOT_INSERT_NULL:
            case ORACLE_CANNOT_UPDATE_TO_NULL:
                return ApiResult.error("缺少必填欄位");
            case ORACLE_CHECK_CONSTRAINT:
                return ApiResult.error("欄位值不符合規則");
            case ORACLE_PARENT_KEY_NOT_FOUND:
                return ApiResult.error("關聯的資料不存在");
            case ORACLE_VALUE_TOO_LARGE:
            case ORACLE_NUMBER_PRECISION:
                return ApiResult.error("欄位長度或數值超過上限");
            default:
                return null;
        }
    }

    /** Right-most {@code X-Forwarded-For} address across all header values, or {@code null}. */
    static String forwardedClientIp(List<String> forwardedForValues) {
        if (forwardedForValues == null) {
            return null;
        }
        String last = null;
        for (String value : forwardedForValues) {
            for (String part : value.split(",")) {
                String trimmed = part.trim();
                if (!trimmed.isEmpty()) {
                    last = trimmed;
                }
            }
        }
        return last;
    }

    private static String truncate(String value) {
        if (value == null || value.length() <= MAX_LOG_BODY_CHARACTERS) {
            return value;
        }
        return value.substring(0, MAX_LOG_BODY_CHARACTERS) + "... [truncated]";
    }
}
