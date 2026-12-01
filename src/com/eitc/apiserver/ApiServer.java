package com.eitc.apiserver;

import com.eitc.apiserver.core.ApiHttpServer;
import com.eitc.apiserver.core.config.AppConfig;
import com.eitc.apiserver.core.ConsoleServerEventListener;

/**
 * Command-line entry point. The Swing application is an additional launcher.
 */
public final class ApiServer {

    private ApiServer() {
        // Application entry point; do not instantiate.
    }

    public static void main(String[] args) {
        int port;

        try {
            port = parsePort(args);
        } catch (IllegalArgumentException exception) {
            System.err.println(exception.getMessage());
            System.err.println("Usage: java com.eitc.apiserver.ApiServer [port]");
            return;
        } catch (IllegalStateException exception) {
            System.err.println("Unable to start API Server: " + exception.getMessage());
            return;
        }

        ApiHttpServer server = new ApiHttpServer(new ConsoleServerEventListener());
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop,
                "api-server-shutdown"));

        try {
            server.start(port);
        } catch (IllegalStateException exception) {
            // Configuration problems: the message already says what to fix.
            System.err.println("Unable to start API Server: " + exception.getMessage());
        } catch (Exception exception) {
            System.err.println("Unable to start API Server: " + exception.getMessage());
            exception.printStackTrace(System.err);
        }
    }

    private static int parsePort(String[] args) {
        if (args.length == 0) {
            return AppConfig.load().serverPort();
        }
        if (args.length != 1) {
            throw new IllegalArgumentException("Only one optional port argument is supported");
        }

        try {
            int port = Integer.parseInt(args[0]);
            if (port < 1 || port > 65_535) {
                throw new IllegalArgumentException("Port must be between 1 and 65535");
            }
            return port;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Port must be a number", exception);
        }
    }
}
