package com.eitc.apiserver.handlers;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.eitc.apiserver.ApiHandler;
import com.eitc.apiserver.ApiResult;
import com.eitc.apiserver.JsonUtil;
import com.eitc.apiserver.RequestParameters;
import com.eitc.apiserver.db.ApiTestRepository;
import com.eitc.apiserver.db.DatabaseConfig;
import com.eitc.apiserver.db.OracleConnectionFactory;
import com.sun.net.httpserver.HttpExchange;

/**
 * CRUD endpoint for WPS1.API_TEST.
 */
public final class TestHandler implements ApiHandler {

    private static final int ORACLE_UNIQUE_CONSTRAINT_ERROR = 1;
    private static final Set<String> METHODS = Collections.unmodifiableSet(
            new LinkedHashSet<>(Arrays.asList("GET", "POST", "PUT", "DELETE")));

    private final ApiTestRepository repository;

    public TestHandler() {
        this(new ApiTestRepository(new OracleConnectionFactory(
                DatabaseConfig.fromEnvironment())));
    }

    TestHandler(ApiTestRepository repository) {
        this.repository = repository;
    }

    @Override
    public Set<String> methods() {
        return METHODS;
    }

    @Override
    public ApiResult handle(HttpExchange exchange) throws Exception {
        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);

        try {
            switch (method) {
                case "GET":
                    return handleGet(exchange);
                case "POST":
                    return handlePost(exchange);
                case "PUT":
                    return handlePut(exchange);
                case "DELETE":
                    return handleDelete(exchange);
                default:
                    throw new IllegalStateException("Unsupported method reached handler");
            }
        } catch (IllegalArgumentException exception) {
            return error(400, exception.getMessage());
        } catch (SQLException exception) {
            if (exception.getErrorCode() == ORACLE_UNIQUE_CONSTRAINT_ERROR) {
                return error(409, "NAME already exists");
            }
            throw exception;
        }
    }

    private ApiResult handleGet(HttpExchange exchange) throws SQLException {
        Map<String, String> parameters = RequestParameters.fromQuery(exchange);

        if (parameters.containsKey("name")) {
            ensureOnlyParameters(parameters, "name");
            String name = validateName(parameters.get("name"));
            Optional<String> foundName = repository.findByName(name);

            if (!foundName.isPresent()) {
                return error(404, "Data Not Found");
            }

            return new ApiResult(200,
                    "{\"data\":{\"name\":" + JsonUtil.quote(foundName.get()) + "}}");
        }

        ensureOnlyParameters(parameters);
        List<String> names = repository.findAll();
        StringBuilder body = new StringBuilder("{\"data\":[");

        for (int index = 0; index < names.size(); index++) {
            if (index > 0) {
                body.append(',');
            }
            body.append("{\"name\":")
                    .append(JsonUtil.quote(names.get(index)))
                    .append('}');
        }

        body.append("],\"count\":").append(names.size()).append('}');
        return new ApiResult(200, body.toString());
    }

    private ApiResult handlePost(HttpExchange exchange) throws Exception {
        Map<String, String> parameters = RequestParameters.fromFormBody(exchange);
        ensureOnlyParameters(parameters, "name");
        String name = validateName(RequestParameters.require(parameters, "name"));

        repository.insert(name);
        return new ApiResult(201,
                "{\"message\":\"Created\",\"data\":{\"name\":"
                        + JsonUtil.quote(name) + "}}");
    }

    private ApiResult handlePut(HttpExchange exchange) throws Exception {
        Map<String, String> parameters = RequestParameters.fromFormBody(exchange);
        ensureOnlyParameters(parameters, "oldName", "newName");
        String oldName = validateName(RequestParameters.require(parameters, "oldName"));
        String newName = validateName(RequestParameters.require(parameters, "newName"));

        int updatedRows = repository.update(oldName, newName);
        if (updatedRows == 0) {
            return error(404, "Data Not Found");
        }

        return new ApiResult(200,
                "{\"message\":\"Updated\",\"data\":{\"oldName\":"
                        + JsonUtil.quote(oldName) + ",\"newName\":"
                        + JsonUtil.quote(newName) + "}}");
    }

    private ApiResult handleDelete(HttpExchange exchange) throws SQLException {
        Map<String, String> parameters = RequestParameters.fromQuery(exchange);
        ensureOnlyParameters(parameters, "name");
        String name = validateName(RequestParameters.require(parameters, "name"));

        int deletedRows = repository.delete(name);
        if (deletedRows == 0) {
            return error(404, "Data Not Found");
        }

        return new ApiResult(200,
                "{\"message\":\"Deleted\",\"data\":{\"name\":"
                        + JsonUtil.quote(name) + "}}");
    }

    private static String validateName(String name) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("NAME must not be empty");
        }
        if (name.length() > 10) {
            throw new IllegalArgumentException("NAME must not exceed 10 characters");
        }
        return name;
    }

    private static void ensureOnlyParameters(
            Map<String, String> parameters, String... allowedNames) {
        Set<String> allowed = new LinkedHashSet<>(Arrays.asList(allowedNames));
        for (String parameter : parameters.keySet()) {
            if (!allowed.contains(parameter)) {
                throw new IllegalArgumentException("Unknown parameter: " + parameter);
            }
        }
    }

    private static ApiResult error(int statusCode, String message) {
        return new ApiResult(statusCode,
                "{\"error\":" + JsonUtil.quote(message) + "}");
    }
}
