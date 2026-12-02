package com.eitc.apiserver.core;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import com.eitc.apiserver.api.Routes;
import com.eitc.apiserver.core.config.AppConfig;
import com.eitc.apiserver.core.db.Databases;
import com.eitc.apiserver.core.logging.LogConfigurator;
import com.eitc.apiserver.core.logging.LogKeys;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * The HTTP server core shared by the CLI and Swing front ends.
 *
 * <p>Each {@link #start(int)} reloads {@code .env}, reconfigures Logback, reads Config.ini,
 * builds the database connections and the routes declared in {@link Routes} whose category
 * is in {@code API_CATEGORIES}, then serves them under {@code /api}. Routes of other
 * categories do not exist for this process (404). It owns routing, the method check,
 * parameter parsing, error mapping and request logging, so handlers only hold endpoint logic.
 *
 * <p>MDC {@link LogKeys#CLIENT_IP} is set for every request, and {@link LogKeys#ROUTE}
 * while a handler runs, so anything logged through SLF4J lands in that route's log file.
 */
public final class ApiHttpServer {

    private static final int THREAD_POOL_SIZE = 10;
    private static final int MAX_LOG_BODY_CHARACTERS = 2_000;
    private static final int ORACLE_UNIQUE_CONSTRAINT_ERROR = 1;
    private static final int ORACLE_CANNOT_INSERT_NULL = 1400;
    private static final int ORACLE_CANNOT_UPDATE_TO_NULL = 1407;
    private static final int ORACLE_NUMBER_PRECISION = 1438;
    private static final int ORACLE_CHECK_CONSTRAINT = 2290;
    private static final int ORACLE_PARENT_KEY_NOT_FOUND = 2291;
    private static final int ORACLE_VALUE_TOO_LARGE = 12899;
    private static final String CONTENT_TYPE = "application/json; charset=UTF-8";
    private static final String INTERNAL_ERROR_BODY =
            JsonUtil.toJson(ApiResult.error(500, "伺服器錯誤"));
    private static final Logger LOG = LoggerFactory.getLogger(ApiHttpServer.class);
    private static final Logger ACCESS = LoggerFactory.getLogger("com.eitc.apiserver.access");
    private static final String FORWARDED_FOR = "X-Forwarded-For";

    private final ServerEventListener listener;
    private HttpServer server;
    private ExecutorService executor;
    private int port = -1;
    private List<String> categories = List.of();

    public ApiHttpServer(ServerEventListener listener) {
        if (listener == null) {
            throw new IllegalArgumentException("ServerEventListener must not be null");
        }
        this.listener = listener;
    }

    public synchronized void start(int requestedPort) throws IOException {
        validatePort(requestedPort);
        if (server != null) {
            throw new IllegalStateException("API Server is already running");
        }

        AppConfig config = AppConfig.load();
        LogConfigurator.apply(config.logSettings());
        for (String key : config.plaintextSecretKeys()) {
            LOG.warn("{} is stored as plain text in {}; open the GUI settings tab and save to encrypt it",
                    key, config.envPath());
        }

        Map<String, Route> routes;
        HttpServer newServer;
        RouteRegistry declared = RouteRegistry.declared();
        List<String> unserved = new ArrayList<>(declared.categories());
        unserved.removeAll(config.apiCategories());
        try {
            requireDeclared(config, declared.categories());
            routes = declared.build(config.apiCategories(), Databases.fromConfig(config));
            newServer = HttpServer.create(new InetSocketAddress(requestedPort), 0);
        } catch (IOException | RuntimeException exception) {
            LOG.error("API Server failed to start on port {}", requestedPort, exception);
            throw exception;
        }
        ExecutorService newExecutor = Executors.newFixedThreadPool(THREAD_POOL_SIZE);

        try {
            newServer.createContext("/api",
                    exchange -> processRequest(exchange, routes));
            newServer.setExecutor(newExecutor);
            newServer.start();

            server = newServer;
            executor = newExecutor;
            port = requestedPort;
            categories = config.apiCategories();
        } catch (RuntimeException exception) {
            newServer.stop(0);
            newExecutor.shutdownNow();
            throw exception;
        }

        LOG.info("API Server started on port {}, serving categories {} with {} route(s) {}; "
                + "not served (not in {}): {}; settings from {}",
                requestedPort, config.apiCategories(), routes.size(), routes.keySet(),
                AppConfig.API_CATEGORIES, unserved, config.envPath());
        if (requestedPort != config.serverPort()) {
            LOG.warn("Port {} differs from {}={} in {}", requestedPort, AppConfig.SERVER_PORT,
                    config.serverPort(), config.envPath());
        }
        notifyServerStarted(requestedPort, config.apiCategories());
    }

    public void stop() {
        HttpServer serverToStop;
        ExecutorService executorToStop;

        synchronized (this) {
            if (server == null) {
                return;
            }

            serverToStop = server;
            executorToStop = executor;
            server = null;
            executor = null;
            port = -1;
            categories = List.of();
        }

        serverToStop.stop(1);
        executorToStop.shutdown();

        try {
            if (!executorToStop.awaitTermination(2, TimeUnit.SECONDS)) {
                executorToStop.shutdownNow();
            }
        } catch (InterruptedException exception) {
            executorToStop.shutdownNow();
            Thread.currentThread().interrupt();
        }

        LOG.info("API Server stopped");
        notifyServerStopped();
    }

    public synchronized boolean isRunning() {
        return server != null;
    }

    public synchronized int getPort() {
        return port;
    }

    /** Categories being served while running ({@code API_CATEGORIES}); empty when stopped. */
    public synchronized List<String> getCategories() {
        return categories;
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

    private static void requireDeclared(AppConfig config, List<String> declared) {
        for (String category : config.apiCategories()) {
            if (!declared.contains(category)) {
                throw new IllegalStateException(config.envPath() + " 的 " + AppConfig.API_CATEGORIES
                        + " 列出的分類 " + category + " 在 Routes.java 中沒有任何路由（可用的分類："
                        + String.join(", ", declared) + "）");
            }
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

    private void processRequest(HttpExchange exchange, Map<String, Route> routes) {
        long startedAt = System.nanoTime();
        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        String uri = exchange.getRequestURI().toASCIIString();
        String requestBody = null;
        String responseBody = INTERNAL_ERROR_BODY;
        int statusCode = 500;
        String remoteAddress = String.valueOf(exchange.getRemoteAddress());
        String clientIp = forwardedClientIp(exchange.getRequestHeaders().get(FORWARDED_FOR));
        if (clientIp == null) {
            clientIp = exchange.getRemoteAddress() == null
                    ? remoteAddress
                    : exchange.getRemoteAddress().getAddress().getHostAddress();
        }
        MDC.put(LogKeys.CLIENT_IP, clientIp);

        try {
            Route route = routes.get(exchange.getRequestURI().getPath());
            ApiResult<?> result;

            if (route == null) {
                result = ApiResult.error(404, "API 不存在");
            } else if (!route.methods().contains(method)) {
                String allowed = String.join(", ", route.methods());
                exchange.getResponseHeaders().set("Allow", allowed);
                result = ApiResult.error(405, "不支援此 HTTP 方法，可用：" + allowed);
            } else {
                MDC.put(LogKeys.ROUTE, route.logKey());
                try {
                    ApiRequest request = ApiRequest.parse(exchange, route, method);
                    requestBody = request.bodyForLog();
                    result = route.handler().handle(request);
                    if (result == null) {
                        throw new IllegalStateException(
                                "Handler returned null for " + route.path());
                    }
                } catch (IllegalArgumentException exception) {
                    result = ApiResult.error(exception.getMessage() == null
                            ? "請求參數錯誤" : exception.getMessage());
                } catch (SQLException exception) {
                    result = constraintError(exception);
                    if (result == null) {
                        throw exception;
                    }
                }
            }

            String body = JsonUtil.toJson(result);
            statusCode = result.getHttpStatus();
            responseBody = body;
            send(exchange, statusCode, responseBody);
        } catch (Exception exception) {
            statusCode = 500;
            responseBody = INTERNAL_ERROR_BODY;
            LOG.error("Unhandled exception for {} {}", method, uri, exception);
            notifyServerError(exception);

            try {
                send(exchange, statusCode, responseBody);
            } catch (IOException | RuntimeException responseException) {
                // Headers may already be sent; nothing more can be written.
                notifyServerError(responseException);
            }
        } finally {
            long durationMillis = TimeUnit.NANOSECONDS.toMillis(
                    System.nanoTime() - startedAt);

            RequestLog requestLog = new RequestLog(
                    LocalDateTime.now(),
                    remoteAddress,
                    clientIp,
                    method,
                    uri,
                    truncate(requestBody),
                    statusCode,
                    truncate(responseBody),
                    durationMillis);
            ACCESS.info(requestLog.toLogLine());
            MDC.remove(LogKeys.ROUTE);
            MDC.remove(LogKeys.CLIENT_IP);
            notifyRequest(requestLog);
            exchange.close();
        }
    }

    private static void send(HttpExchange exchange, int statusCode, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", CONTENT_TYPE);
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    private static void validatePort(int requestedPort) {
        if (requestedPort < 1 || requestedPort > 65_535) {
            throw new IllegalArgumentException("Port must be between 1 and 65535");
        }
    }

    private static String truncate(String value) {
        if (value == null || value.length() <= MAX_LOG_BODY_CHARACTERS) {
            return value;
        }
        return value.substring(0, MAX_LOG_BODY_CHARACTERS) + "... [truncated]";
    }

    private void notifyServerStarted(int startedPort, List<String> startedCategories) {
        try {
            listener.onServerStarted(startedPort, startedCategories);
        } catch (RuntimeException listenerError) {
            listenerError.printStackTrace(System.err);
        }
    }

    private void notifyServerStopped() {
        try {
            listener.onServerStopped();
        } catch (RuntimeException listenerError) {
            listenerError.printStackTrace(System.err);
        }
    }

    private void notifyRequest(RequestLog requestLog) {
        try {
            listener.onRequest(requestLog);
        } catch (RuntimeException listenerError) {
            listenerError.printStackTrace(System.err);
        }
    }

    private void notifyServerError(Throwable error) {
        try {
            listener.onServerError(error);
        } catch (RuntimeException listenerError) {
            listenerError.printStackTrace(System.err);
        }
    }
}
