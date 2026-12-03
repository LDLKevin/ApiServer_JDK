package com.eitc.apiserver.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.eitc.apiserver.api.Routes;
import com.eitc.apiserver.core.config.AppConfig;
import com.eitc.apiserver.core.db.Databases;
import com.eitc.apiserver.core.logging.LogConfigurator;

/**
 * Everything a server start builds before it binds a port, in order: Logback from the
 * {@code LOG_*} settings → every {@code API_CATEGORIES} entry has routes in {@link Routes}
 * → connections resolved against Config.ini → handlers of the served categories → the
 * {@link RequestDispatcher}. Any misconfiguration throws {@link IllegalStateException} with
 * a Traditional Chinese message, so config errors surface here, never on a request.
 */
final class ServerAssembly {

    private static final Logger LOG = LoggerFactory.getLogger(ServerAssembly.class);

    private final AppConfig config;
    private final RequestDispatcher dispatcher;
    private final List<String> unservedCategories;

    private ServerAssembly(AppConfig config, RequestDispatcher dispatcher,
            List<String> unservedCategories) {
        this.config = config;
        this.dispatcher = dispatcher;
        this.unservedCategories = unservedCategories;
    }

    /**
     * Applies the log settings (a global side effect) and builds the routes of the served
     * categories. Reads Config.ini, but opens no database connection and no port.
     *
     * @param listener receives the dispatcher's request and error events; must not throw
     */
    static ServerAssembly assemble(AppConfig config, ServerEventListener listener) {
        LogConfigurator.apply(config.logSettings());
        for (String key : config.plaintextSecretKeys()) {
            LOG.warn("{} is stored as plain text in {}; open the GUI settings tab and save to encrypt it",
                    key, config.envPath());
        }

        RouteRegistry declared = RouteRegistry.declared();
        List<String> categories = declared.categories();
        for (String category : config.apiCategories()) {
            if (!categories.contains(category)) {
                throw new IllegalStateException(config.envPath() + " 的 " + AppConfig.API_CATEGORIES
                        + " 列出的分類 " + category + " 在 Routes.java 中沒有任何路由（可用的分類："
                        + String.join(", ", categories) + "）");
            }
        }
        List<String> unserved = new ArrayList<>(categories);
        unserved.removeAll(config.apiCategories());

        Map<String, Route> routes = declared.build(config.apiCategories(), Databases.fromConfig(config));
        return new ServerAssembly(config,
                new RequestDispatcher(routes, config.serverSettings(), listener),
                List.copyOf(unserved));
    }

    AppConfig config() {
        return config;
    }

    RequestDispatcher dispatcher() {
        return dispatcher;
    }

    /** Declared categories not in {@code API_CATEGORIES}: their routes are 404 here. */
    List<String> unservedCategories() {
        return unservedCategories;
    }
}
