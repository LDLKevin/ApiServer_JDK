package com.eitc.apiserver.core;

import com.eitc.apiserver.core.db.Databases;

/**
 * Builds a route's handler. Called once per server start, and only when the route's
 * category is listed in {@code API_CATEGORIES}, so a process never builds handlers (or
 * needs connections) for categories it does not serve.
 *
 * <pre>{@code
 * routes.add("/api/kuanmao/v1/container",
 *         db -> new ContainerHandler(new ContainerRepository(db.getDefault())));
 * }</pre>
 */
@FunctionalInterface
public interface HandlerFactory {

    ApiHandler create(Databases databases);
}
