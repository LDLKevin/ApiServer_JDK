package com.eitc.apiserver.core;

import java.util.List;

/**
 * Forwards events to a {@link ServerEventListener}, so a failing listener (e.g. the GUI)
 * can never break a request or a start/stop: its exceptions are printed and dropped.
 */
final class SafeListener implements ServerEventListener {

    private final ServerEventListener delegate;

    SafeListener(ServerEventListener delegate) {
        if (delegate == null) {
            throw new IllegalArgumentException("ServerEventListener must not be null");
        }
        this.delegate = delegate;
    }

    @Override
    public void onServerStarted(int port, List<String> categories) {
        run(() -> delegate.onServerStarted(port, categories));
    }

    @Override
    public void onServerStopped() {
        run(delegate::onServerStopped);
    }

    @Override
    public void onRequest(RequestLog requestLog) {
        run(() -> delegate.onRequest(requestLog));
    }

    @Override
    public void onServerError(Throwable error) {
        run(() -> delegate.onServerError(error));
    }

    private static void run(Runnable event) {
        try {
            event.run();
        } catch (RuntimeException listenerError) {
            listenerError.printStackTrace(System.err);
        }
    }
}
