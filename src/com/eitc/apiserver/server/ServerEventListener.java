package com.eitc.apiserver.server;

/**
 * Receives server lifecycle, request and error events.
 */
public interface ServerEventListener {

    void onServerStarted(int port);

    void onServerStopped();

    void onRequest(RequestLog requestLog);

    void onServerError(Throwable error);
}
