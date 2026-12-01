package com.eitc.apiserver.core;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import com.eitc.apiserver.api.Routes;
import com.eitc.apiserver.core.auth.ClientAuthorizer;
import com.eitc.apiserver.core.config.AppConfig;
import com.eitc.apiserver.core.config.AuthSettings;
import com.eitc.apiserver.core.db.Databases;
import com.eitc.apiserver.core.logging.LogConfigurator;
import com.eitc.apiserver.core.logging.LogKeys;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * The HTTP server core shared by the CLI and Swing front ends.
 *
 * <p>Each {@link #start(int)} reloads {@code .env}, reconfigures Logback, reads Config.ini,
 * builds the database connections and the routes declared in {@link Routes}, then serves
 * them under {@code /api}. It owns routing, the method check, parameter parsing, error
 * mapping and request logging, so handlers only hold endpoint logic.
 *
 * <p>While a handler runs, MDC {@link LogKeys#ROUTE} is set, so anything logged through
 * SLF4J lands in that route's log file.
 */
public final class ApiHttpServer {

    private static final int THREAD_POOL_SIZE = 10;
    private static final int MAX_LOG_BODY_CHARACTERS = 2_000;
    private static final int ORACLE_UNIQUE_CONSTRAINT_ERROR = 1;
    private static final String CONTENT_TYPE = "application/json; charset=UTF-8";
    private static final String INTERNAL_ERROR_BODY =
            JsonUtil.toJson(ApiResult.error(500, "伺服器錯誤"));
    private static final Logger LOG = LoggerFactory.getLogger(ApiHttpServer.class);
    private static final Logger ACCESS = LoggerFactory.getLogger("com.eitc.apiserver.access");

    private final ServerEventListener listener;
    private HttpServer server;
    private ExecutorService executor;
    private int port = -1;
    private boolean authEnabled;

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

        AuthSettings auth = config.authSettings();
        if (!auth.enabled()) {
            LOG.warn("{}=false: client authorization is OFF. Only acceptable on a developer machine",
                    AppConfig.AUTH_ENABLED);
        }

        Map<String, Route> routes;
        ClientAuthorizer authorizer;
        HttpServer newServer;
        try {
            Databases databases = Databases.fromConfig(config);
            routes = createRoutes(databases);
            authorizer = auth.enabled()
                    ? new ClientAuthorizer(auth, databases.get(auth.connectionName()))
                    : null;
            newServer = HttpServer.create(new InetSocketAddress(requestedPort), 0);
        } catch (IOException | RuntimeException exception) {
            LOG.error("API Server failed to start on port {}", requestedPort, exception);
            throw exception;
        }
        ExecutorService newExecutor = Executors.newFixedThreadPool(THREAD_POOL_SIZE);

        try {
            newServer.createContext("/api",
                    exchange -> processRequest(exchange, routes, authorizer));
            newServer.setExecutor(newExecutor);
            newServer.start();

            server = newServer;
            executor = newExecutor;
            port = requestedPort;
            authEnabled = auth.enabled();
        } catch (RuntimeException exception) {
            newServer.stop(0);
            newExecutor.shutdownNow();
            throw exception;
        }

        LOG.info("API Server started on port {} with {} route(s) {}; settings from {}",
                requestedPort, routes.size(), routes.keySet(), config.envPath());
        notifyServerStarted(requestedPort);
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

    /** Whether the running server checks client authorization ({@code AUTH_ENABLED}). */
    public synchronized boolean isAuthEnabled() {
        return server != null && authEnabled;
    }

    private static Map<String, Route> createRoutes(Databases databases) {
        RouteRegistry registry = new RouteRegistry();
        Routes.register(registry, databases);
        return registry.toMap();
    }

    /**
     * Order of checks: trusted proxy + client IP (401) → route exists (404) →
     * client allowed (403) → method allowed (405) → handler. {@code authorizer} is
     * {@code null} when {@code AUTH_ENABLED=false}.
     */
    private void processRequest(HttpExchange exchange, Map<String, Route> routes,
            ClientAuthorizer authorizer) {
        long startedAt = System.nanoTime();
        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        String uri = exchange.getRequestURI().toASCIIString();
        String requestBody = null;
        String responseBody = INTERNAL_ERROR_BODY;
        int statusCode = 500;
        InetAddress remote = exchange.getRemoteAddress().getAddress();
        String forwardedIp = ClientAuthorizer.clientIp(
                exchange.getRequestHeaders().get(ClientAuthorizer.FORWARDED_FOR));
        String clientIp = forwardedIp != null ? forwardedIp
                : remote == null ? "?" : remote.getHostAddress();
        MDC.put(LogKeys.CLIENT_IP, clientIp);

        try {
            Route route = routes.get(exchange.getRequestURI().getPath());
            ApiResult<?> result;

            if (authorizer != null && (!authorizer.isTrustedProxy(remote) || forwardedIp == null)) {
                result = ApiResult.error(401, "未授權");
            } else if (route == null) {
                result = ApiResult.error(404, "API 不存在");
            } else {
                MDC.put(LogKeys.ROUTE, route.category() + "/" + route.service());
                if (authorizer != null && !authorizer.isAllowed(forwardedIp, route.path())) {
                    result = ApiResult.error(403, "無權限存取此 API");
                } else if (!route.methods().contains(method)) {
                    String allowed = String.join(", ", route.methods());
                    exchange.getResponseHeaders().set("Allow", allowed);
                    result = ApiResult.error(405, "不支援此 HTTP 方法，可用：" + allowed);
                } else {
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
                        if (exception.getErrorCode() != ORACLE_UNIQUE_CONSTRAINT_ERROR) {
                            throw exception;
                        }
                        result = ApiResult.error(409, "資料已存在");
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
                    String.valueOf(exchange.getRemoteAddress()),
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

    private void notifyServerStarted(int startedPort) {
        try {
            listener.onServerStarted(startedPort);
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
