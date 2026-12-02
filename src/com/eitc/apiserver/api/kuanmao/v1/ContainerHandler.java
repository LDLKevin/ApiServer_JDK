package com.eitc.apiserver.api.kuanmao.v1;

import java.sql.SQLException;
import java.util.Optional;
import java.util.Set;

import com.eitc.apiserver.api.kuanmao.Container;
import com.eitc.apiserver.api.kuanmao.ContainerRepository;
import com.eitc.apiserver.core.ApiHandler;
import com.eitc.apiserver.core.ApiRequest;
import com.eitc.apiserver.core.ApiResult;

/**
 * CRUD on 貨櫃 at {@code /api/kuanmao/v1/container}. Template for single-table handlers.
 *
 * <ul>
 * <li>GET (no params): list all; GET {@code ?no=}: one row (404 when missing).</li>
 * <li>POST form: insert. A duplicate {@code no} becomes 409 in the framework.</li>
 * <li>PUT form: replace every field of {@code no}; omitted optional fields become empty.</li>
 * <li>DELETE {@code ?no=}: delete.</li>
 * </ul>
 * Fields: {@code no, size, owner, status} required; {@code tareKg, mfgDate (yyyy-MM-dd)} optional.
 * Lengths and allowed values are checked by the table (→ 400).
 */
public final class ContainerHandler implements ApiHandler {

    private static final String[] FIELDS = {"no", "size", "owner", "tareKg", "status", "mfgDate"};

    private final ContainerRepository repository;

    public ContainerHandler(ContainerRepository repository) {
        this.repository = repository;
    }

    @Override
    public Set<String> methods() {
        return Set.of("GET", "POST", "PUT", "DELETE");
    }

    @Override
    public ApiResult<?> handle(ApiRequest request) throws SQLException {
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

    private ApiResult<?> get(ApiRequest request) throws SQLException {
        if (request.optionalParam("no").isPresent()) {
            request.ensureOnlyParams("no");
            Optional<Container> found = repository.find(request.requireText("no"));
            return found.isPresent() ? ApiResult.success(found.get()) : ApiResult.error(404, "查無資料");
        }
        request.ensureOnlyParams();
        return ApiResult.success(repository.findAll());
    }

    private ApiResult<?> post(ApiRequest request) throws SQLException {
        Container container = fromParams(request);
        repository.insert(container);
        return ApiResult.success("新增成功", repository.find(container.no()).orElseThrow());
    }

    private ApiResult<?> put(ApiRequest request) throws SQLException {
        Container container = fromParams(request);
        if (repository.update(container) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("修改成功", repository.find(container.no()).orElseThrow());
    }

    private ApiResult<?> delete(ApiRequest request) throws SQLException {
        request.ensureOnlyParams("no");
        if (repository.delete(request.requireText("no")) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("刪除成功", null);
    }

    private static Container fromParams(ApiRequest request) {
        request.ensureOnlyParams(FIELDS);
        return new Container(
                request.requireText("no"),
                request.requireText("size"),
                request.requireText("owner"),
                request.optionalDecimal("tareKg").orElse(null),
                request.requireText("status"),
                request.optionalDate("mfgDate").orElse(null),
                null,
                null);
    }
}
