package com.eitc.apiserver.api;

import com.eitc.apiserver.api.demo.ApiTestRepository;
import com.eitc.apiserver.api.demo.TestHandler;
import com.eitc.apiserver.api.hr.DepartmentHandler;
import com.eitc.apiserver.api.hr.DepartmentRepository;
import com.eitc.apiserver.core.RouteRegistry;
import com.eitc.apiserver.core.db.Databases;

/**
 * The endpoint list. Adding an API means adding one {@code routes.add(...)} line here.
 *
 * <p>Paths must be {@code /api/{category}/{service}} (lower-case letters and digits).
 * Put the handler and repository in package {@code com.eitc.apiserver.api.{category}}.
 * Called on every server start.
 */
public final class Routes {

    private Routes() {
    }

    public static void register(RouteRegistry routes, Databases databases) {
        routes.add("/api/demo/test",
                new TestHandler(new ApiTestRepository(databases.getDefault())));
        routes.add("/api/hr/department",
                new DepartmentHandler(new DepartmentRepository(databases.get("HR"))));
    }
}
