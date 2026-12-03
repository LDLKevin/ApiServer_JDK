package com.eitc.apiserver.core;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.eitc.apiserver.core.config.AppConfig;
import com.eitc.apiserver.core.config.ServerSettings;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * The HTTP server core shared by the CLI and Swing front ends.
 *
 * <p>Each {@link #start(int)} reloads {@code .env} and has {@link ServerAssembly} build the
 * served routes (Logback, Config.ini, the categories in {@code API_CATEGORIES}), then binds
 * the port and serves them under {@code /api}. Routes of other categories do not exist for
 * this process (404).
 *
 * <p>Requests are handled by {@link RequestDispatcher} (routing, method check, parsing,
 * error mapping, request logging); this class is only the HTTP adapter around it.
 */
public final class ApiHttpServer {

    private static final Logger LOG = LoggerFactory.getLogger(ApiHttpServer.class);

    private final ServerEventListener listener;
    private HttpServer server;
    private ExecutorService executor;
    private int port = -1;
    private List<String> categories = List.of();

    public ApiHttpServer(ServerEventListener listener) {
        this.listener = new SafeListener(listener);
    }

    public synchronized void start(int requestedPort) throws IOException {
        validatePort(requestedPort);
        if (server != null) {
            throw new IllegalStateException("API Server is already running");
        }

        AppConfig config = AppConfig.load();
        ServerAssembly assembly;
        HttpServer newServer;
        try {
            assembly = ServerAssembly.assemble(config, listener);
            newServer = HttpServer.create(new InetSocketAddress(requestedPort), 0);
        } catch (IOException | RuntimeException exception) {
            LOG.error("API Server failed to start on port {}", requestedPort, exception);
            throw exception;
        }
        ServerSettings settings = config.serverSettings();
        ExecutorService newExecutor = Executors.newFixedThreadPool(settings.threadPoolSize());

        RequestDispatcher dispatcher = assembly.dispatcher();
        try {
            newServer.createContext("/api", exchange -> serve(exchange, dispatcher));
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

        List<String> paths = dispatcher.paths();
        LOG.info("API Server started on port {}, serving categories {} with {} route(s) {}; "
                + "not served (not in {}): {}; {} thread(s); body limits form {} / json {} / "
                + "multipart {} bytes; settings from {}",
                requestedPort, config.apiCategories(), paths.size(), paths,
                AppConfig.API_CATEGORIES, assembly.unservedCategories(), settings.threadPoolSize(),
                settings.maxFormBytes(), settings.maxJsonBytes(), settings.maxMultipartBytes(),
                config.envPath());
        if (requestedPort != config.serverPort()) {
            LOG.warn("Port {} differs from {}={} in {}", requestedPort, AppConfig.SERVER_PORT,
                    config.serverPort(), config.envPath());
        }
        listener.onServerStarted(requestedPort, config.apiCategories());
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
        listener.onServerStopped();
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

    /** The HTTP adapter: copies the exchange into an {@link IncomingRequest} and writes the reply. */
    private void serve(HttpExchange exchange, RequestDispatcher dispatcher) {
        try {
            InetSocketAddress peer = exchange.getRemoteAddress();
            String remoteAddress = String.valueOf(peer);
            String peerIp = peer == null || peer.getAddress() == null
                    ? remoteAddress
                    : peer.getAddress().getHostAddress();
            OutgoingResponse response = dispatcher.dispatch(new IncomingRequest(
                    exchange.getRequestMethod(), exchange.getRequestURI(),
                    exchange.getRequestHeaders(), exchange.getRequestBody(), remoteAddress, peerIp));

            byte[] bytes = response.body().getBytes(StandardCharsets.UTF_8);
            response.headers().forEach(exchange.getResponseHeaders()::set);
            exchange.sendResponseHeaders(response.status(), bytes.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        } catch (IOException | RuntimeException exception) {
            // Usually the client hung up; the access log already has the response.
            LOG.warn("Could not send the response for {} {}", exchange.getRequestMethod(),
                    exchange.getRequestURI(), exception);
            listener.onServerError(exception);
        } finally {
            exchange.close();
        }
    }

    private static void validatePort(int requestedPort) {
        if (requestedPort < 1 || requestedPort > 65_535) {
            throw new IllegalArgumentException("Port must be between 1 and 65535");
        }
    }
}
