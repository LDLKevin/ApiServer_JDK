package com.eitc.apiserver.core;

import java.util.List;

/**
 * Writes server events to standard output for the CLI application.
 */
public final class ConsoleServerEventListener implements ServerEventListener {

    @Override
    public void onServerStarted(int port, List<String> categories) {
        System.out.println("API Server started: categories " + String.join(", ", categories)
                + " on port " + port);
    }

    @Override
    public void onServerStopped() {
        System.out.println("API Server stopped");
    }

    @Override
    public void onRequest(RequestLog requestLog) {
        System.out.println(requestLog.toDisplayString());
        System.out.println();
    }

    @Override
    public void onServerError(Throwable error) {
        System.err.println("Server error: " + error.getMessage());
        error.printStackTrace(System.err);
    }
}
