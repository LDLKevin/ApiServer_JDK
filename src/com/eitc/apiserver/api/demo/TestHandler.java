package com.eitc.apiserver.api.demo;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.eitc.apiserver.core.ApiHandler;
import com.eitc.apiserver.core.ApiRequest;
import com.eitc.apiserver.core.ApiResult;
import com.eitc.apiserver.core.JsonUtil;

/**
 * CRUD on WPS1.API_TEST at {@code /api/demo/test}. Template for new handlers.
 *
 * <ul>
 * <li>GET (no params): list all; GET {@code ?name=}: one row.</li>
 * <li>POST form {@code name}: insert. A duplicate becomes 409 in the framework.</li>
 * <li>PUT form {@code oldName}, {@code newName}: rename.</li>
 * <li>DELETE {@code ?name=}: delete.</li>
 * </ul>
 */
public final class TestHandler implements ApiHandler {

    /** WPS1.API_TEST.NAME is VARCHAR2(10 BYTE). */
    private static final int NAME_MAX_BYTES = 10;

    private final ApiTestRepository repository;

    public TestHandler(ApiTestRepository repository) {
        this.repository = repository;
    }

    @Override
    public Set<String> methods() {
        return Set.of("GET", "POST", "PUT", "DELETE");
    }

    @Override
    public ApiResult handle(ApiRequest request) throws SQLException {
        switch (request.method()) {
            case "GET":
                return get(request);
            case "POST":
                return post(request);
            case "PUT":
                return put(request);
            case "DELETE":
                return delete(request);
            default:
                throw new IllegalStateException("Unsupported method: " + request.method());
        }
    }

    private ApiResult get(ApiRequest request) throws SQLException {
        if (request.optionalParam("name").isPresent()) {
            request.ensureOnlyParams("name");
            String name = validateName(request.requireParam("name"));
            Optional<String> found = repository.findByName(name);

            if (found.isEmpty()) {
                return ApiResult.notFound("Data Not Found");
            }
            return ApiResult.ok("{\"data\":{\"name\":" + JsonUtil.quote(found.get()) + "}}");
        }

        request.ensureOnlyParams();
        List<String> names = repository.findAll();
        StringBuilder body = new StringBuilder("{\"data\":[");

        for (int index = 0; index < names.size(); index++) {
            if (index > 0) {
                body.append(',');
            }
            body.append("{\"name\":").append(JsonUtil.quote(names.get(index))).append('}');
        }

        body.append("],\"count\":").append(names.size()).append('}');
        return ApiResult.ok(body.toString());
    }

    private ApiResult post(ApiRequest request) throws SQLException {
        request.ensureOnlyParams("name");
        String name = validateName(request.requireParam("name"));

        repository.insert(name);
        return ApiResult.created("{\"message\":\"Created\",\"data\":{\"name\":"
                + JsonUtil.quote(name) + "}}");
    }

    private ApiResult put(ApiRequest request) throws SQLException {
        request.ensureOnlyParams("oldName", "newName");
        String oldName = validateName(request.requireParam("oldName"));
        String newName = validateName(request.requireParam("newName"));

        if (repository.update(oldName, newName) == 0) {
            return ApiResult.notFound("Data Not Found");
        }
        return ApiResult.ok("{\"message\":\"Updated\",\"data\":{\"oldName\":"
                + JsonUtil.quote(oldName) + ",\"newName\":" + JsonUtil.quote(newName) + "}}");
    }

    private ApiResult delete(ApiRequest request) throws SQLException {
        request.ensureOnlyParams("name");
        String name = validateName(request.requireParam("name"));

        if (repository.delete(name) == 0) {
            return ApiResult.notFound("Data Not Found");
        }
        return ApiResult.ok("{\"message\":\"Deleted\",\"data\":{\"name\":"
                + JsonUtil.quote(name) + "}}");
    }

    /** Throws IllegalArgumentException (→ 400) for an empty or over-long name. */
    private String validateName(String name) throws SQLException {
        if (name.trim().isEmpty()) {
            throw new IllegalArgumentException("NAME must not be empty");
        }
        // Every character is at least one byte, so this avoids a DB round trip for
        // obviously long input; the DB then measures bytes in its own character set.
        if (name.length() > NAME_MAX_BYTES || repository.byteLength(name) > NAME_MAX_BYTES) {
            throw new IllegalArgumentException(
                    "NAME must not exceed " + NAME_MAX_BYTES + " bytes");
        }
        return name;
    }
}
