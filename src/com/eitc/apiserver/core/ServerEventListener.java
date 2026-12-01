package com.eitc.apiserver.core;

/**
 * Receives server lifecycle, request and error events.
 */
public interface ServerEventListener {

    void onServerStarted(int port);

    void onServerStopped();

    void onRequest(RequestLog requestLog);

    void onServerError(Throwable error);
}
