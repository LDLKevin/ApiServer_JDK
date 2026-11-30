package com.eitc.apiserver.server;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.eitc.apiserver.ApiHandler;
import com.eitc.apiserver.ApiResponse;
import com.eitc.apiserver.ApiResult;
import com.eitc.apiserver.JsonUtil;
import com.eitc.apiserver.RequestParameters;
import com.eitc.apiserver.handlers.TestHandler;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Reusable HTTP server shared by the CLI and Swing applications.
 */
public final class ApiHttpServer {

    private static final int THREAD_POOL_SIZE = 10;
    private static final int MAX_LOG_BODY_CHARACTERS = 2_000;

    private final ServerEventListener listener;
    private HttpServer server;
    private ExecutorService executor;
    private int port = -1;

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

        Map<String, ApiHandler> routes = createRoutes();
        HttpServer newServer = HttpServer.create(new InetSocketAddress(requestedPort), 0);
        ExecutorService newExecutor = Executors.newFixedThreadPool(THREAD_POOL_SIZE);

        try {
            newServer.createContext("/api",
                    exchange -> processRequest(exchange, routes));
            newServer.setExecutor(newExecutor);
            newServer.start();

            server = newServer;
            executor = newExecutor;
            port = requestedPort;
        } catch (RuntimeException exception) {
            newServer.stop(0);
            newExecutor.shutdownNow();
            throw exception;
        }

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

        notifyServerStopped();
    }

    public synchronized boolean isRunning() {
        return server != null;
    }

    public synchronized int getPort() {
        return port;
    }

    private static Map<String, ApiHandler> createRoutes() {
        Map<String, ApiHandler> routes = new HashMap<>();
        routes.put("/api/關務1", new TestHandler());
        routes.put("/api/關務2", new TestHandler());
        routes.put("/api/關務3", new TestHandler());
        routes.put("/api/其他1", new TestHandler());
        routes.put("/api/其他2", new TestHandler());
        
        return Collections.unmodifiableMap(routes);
    }

    private void processRequest(HttpExchange exchange, Map<String, ApiHandler> routes) {
        RequestParameters.clearBodyForLog();
        long startedAt = System.nanoTime();
        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        String uri = exchange.getRequestURI().toASCIIString();
        String responseBody = "{\"error\":\"Internal Server Error\"}";
        int statusCode = 500;

        try {
            String path = exchange.getRequestURI().getPath();
            ApiHandler handler = routes.get(path);
            ApiResult result;

            if (handler == null) {
                result = new ApiResult(404, "{\"error\":\"API Not Found\"}");
            } else if (!handler.methods().contains(method)) {
                Set<String> allowedMethods = handler.methods();
                String allowedMethodList = String.join(", ", allowedMethods);
                exchange.getResponseHeaders().set("Allow", allowedMethodList);
                result = new ApiResult(405,
                        "{\"error\":\"Method Not Allowed\",\"allowed\":"
                                + JsonUtil.quote(allowedMethodList) + "}");
            } else {
                result = handler.handle(exchange);
            }

            statusCode = result.getStatusCode();
            responseBody = result.getBody();
            ApiResponse.send(exchange, statusCode, responseBody);
        } catch (Exception exception) {
            notifyServerError(exception);

            try {
                ApiResponse.sendInternalServerError(exchange);
            } catch (IOException responseException) {
                notifyServerError(responseException);
            }
        } finally {
            long durationMillis = TimeUnit.NANOSECONDS.toMillis(
                    System.nanoTime() - startedAt);
            String requestBody = RequestParameters.getBodyForLog();
            RequestParameters.clearBodyForLog();

            notifyRequest(new RequestLog(
                    LocalDateTime.now(),
                    String.valueOf(exchange.getRemoteAddress()),
                    method,
                    uri,
                    truncate(requestBody),
                    statusCode,
                    truncate(responseBody),
                    durationMillis));
            exchange.close();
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
