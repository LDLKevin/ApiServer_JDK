package com.eitc.apiserver.core;

import java.util.List;

/**
 * Receives server lifecycle, request and error events.
 */
public interface ServerEventListener {

    /** @param categories the categories this process serves ({@code API_CATEGORIES}) */
    void onServerStarted(int port, List<String> categories);

    void onServerStopped();

    void onRequest(RequestLog requestLog);

    void onServerError(Throwable error);
}
