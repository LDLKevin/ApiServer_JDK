package com.eitc.apiserver.api;

import com.eitc.apiserver.api.kuanmao.ContainerRepository;
import com.eitc.apiserver.api.kuanmao.DeclarationRepository;
import com.eitc.apiserver.api.kuanmao.InvoiceRepository;
import com.eitc.apiserver.api.kuanmao.ManifestRepository;
import com.eitc.apiserver.api.kuanmao.VoyageRepository;
import com.eitc.apiserver.api.kuanmao.v1.ContainerHandler;
import com.eitc.apiserver.api.kuanmao.v1.DeclarationHandler;
import com.eitc.apiserver.api.kuanmao.v1.InvoiceHandler;
import com.eitc.apiserver.api.kuanmao.v1.ManifestHandler;
import com.eitc.apiserver.api.kuanmao.v1.VoyageHandler;
import com.eitc.apiserver.api.weixingquan.AlertRepository;
import com.eitc.apiserver.api.weixingquan.DeviceRepository;
import com.eitc.apiserver.api.weixingquan.LocationRepository;
import com.eitc.apiserver.api.weixingquan.v1.AlertHandler;
import com.eitc.apiserver.api.weixingquan.v1.DeviceHandler;
import com.eitc.apiserver.api.weixingquan.v1.LocationHandler;
import com.eitc.apiserver.core.RouteRegistry;

/**
 * The endpoint list. Adding an API means adding one {@code routes.add(...)} line here.
 *
 * <p>Paths are {@code /api/{category}/v{version}/{service}}; the category is the customer
 * category (one WAF entry). Handlers go in {@code api.{category}.v{version}}, records and
 * repositories in {@code api.{category}}.
 *
 * <p>The lambda builds the handler. It only runs for categories listed in
 * {@code API_CATEGORIES}, so a process never touches the other categories' connections.
 */
public final class Routes {

    private Routes() {
    }

    public static void register(RouteRegistry routes) {
        // ---- kuanmao（關貿）----
        routes.add("/api/kuanmao/v1/container",
                db -> new ContainerHandler(new ContainerRepository(db.getDefault())));
        routes.add("/api/kuanmao/v1/declaration",
                db -> new DeclarationHandler(new DeclarationRepository(db.getDefault())));
        routes.add("/api/kuanmao/v1/manifest",
                db -> new ManifestHandler(new ManifestRepository(db.getDefault())));
        routes.add("/api/kuanmao/v1/voyage",
                db -> new VoyageHandler(new VoyageRepository(db.getDefault())));
        routes.add("/api/kuanmao/v1/invoice",
                db -> new InvoiceHandler(new InvoiceRepository(db.getDefault())));

        // ---- weixingquan（衛星犬）----
        routes.add("/api/weixingquan/v1/device",
                db -> new DeviceHandler(new DeviceRepository(db.getDefault())));
        routes.add("/api/weixingquan/v1/location",
                db -> new LocationHandler(new LocationRepository(db.getDefault())));
        routes.add("/api/weixingquan/v1/alert",
                db -> new AlertHandler(new AlertRepository(db.getDefault())));
    }
}
