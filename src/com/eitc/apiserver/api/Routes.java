package com.eitc.apiserver.api;

import com.eitc.apiserver.api.eitcweb.v1.CommunicationHandler;
import com.eitc.apiserver.api.eitcweb.v1.FinancialHandler;
import com.eitc.apiserver.api.kuanmao.v1.ContainerHandler;
import com.eitc.apiserver.api.kuanmao.v1.DeclarationHandler;
import com.eitc.apiserver.api.kuanmao.v1.InvoiceHandler;
import com.eitc.apiserver.api.kuanmao.v1.ManifestHandler;
import com.eitc.apiserver.api.kuanmao.v1.VoyageHandler;
import com.eitc.apiserver.api.weixingquan.v1.AlertHandler;
import com.eitc.apiserver.api.weixingquan.v1.DeviceHandler;
import com.eitc.apiserver.api.weixingquan.v1.LocationHandler;
import com.eitc.apiserver.core.RouteRegistry;

/**
 * The endpoint list. Adding an API means adding one {@code routes.add(...)} line here.
 *
 * <p>Paths are {@code /api/{category}/v{version}/{service}}; the category is the customer
 * category (one WAF entry). Each endpoint is one handler in {@code api.{category}.v{version}}
 * holding its response record, HTTP handling and SQL.
 *
 * <p>The lambda builds the handler. It only runs for categories listed in
 * {@code API_CATEGORIES}, so a process never touches the other categories' connections.
 */
public final class Routes {

    private Routes() {
    }

    public static void register(RouteRegistry routes) {
        // ---- kuanmao（關貿）----
        routes.add("/api/kuanmao/v1/container", db -> new ContainerHandler(db.getDefault()));
        routes.add("/api/kuanmao/v1/declaration", db -> new DeclarationHandler(db.getDefault()));
        routes.add("/api/kuanmao/v1/manifest", db -> new ManifestHandler(db.getDefault()));
        routes.add("/api/kuanmao/v1/voyage", db -> new VoyageHandler(db.getDefault()));
        routes.add("/api/kuanmao/v1/invoice", db -> new InvoiceHandler(db.getDefault()));
        routes.add("/api/kuanmao/v2/manifest", db -> new com.eitc.apiserver.api.kuanmao.v2.ManifestHandler(db.getDefault()));

        // ---- weixingquan（衛星犬）----
        routes.add("/api/weixingquan/v1/device", db -> new DeviceHandler(db.getDefault()));
        routes.add("/api/weixingquan/v1/location", db -> new LocationHandler(db.getDefault()));
        routes.add("/api/weixingquan/v1/alert", db -> new AlertHandler(db.getDefault()));

        // ---- eitcweb ----
        routes.add("/api/eitcweb/v1/communication", db -> new CommunicationHandler(db.getDefault()));
        routes.add("/api/eitcweb/v1/financial", db -> new FinancialHandler(db.getDefault()));
    }
}
