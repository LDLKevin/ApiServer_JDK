package com.eitc.apiserver.api.kuanmao.v1;

import java.sql.SQLException;
import java.util.Optional;
import java.util.Set;

import com.eitc.apiserver.api.kuanmao.Declaration;
import com.eitc.apiserver.api.kuanmao.DeclarationRepository;
import com.eitc.apiserver.core.ApiHandler;
import com.eitc.apiserver.core.ApiRequest;
import com.eitc.apiserver.core.ApiResult;

/**
 * CRUD on 報單 at {@code /api/kuanmao/v1/declaration}. Same shape as
 * {@code kuanmao.v1.ContainerHandler}: GET (all, or {@code ?no=}), POST, PUT (replace
 * every field), DELETE {@code ?no=}.
 *
 * <p>Required: no, type, importer, amount, currency, declDate (yyyy-MM-dd). Optional: releaseAt (yyyy-MM-ddTHH:mm:ss).
 */
public final class DeclarationHandler implements ApiHandler {

    private static final String[] FIELDS = {"no", "type", "importer", "amount", "currency", "declDate", "releaseAt"};

    private final DeclarationRepository repository;

    public DeclarationHandler(DeclarationRepository repository) {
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
            Optional<Declaration> found = repository.find(request.requireText("no"));
            return found.isPresent() ? ApiResult.success(found.get()) : ApiResult.error(404, "查無資料");
        }
        request.ensureOnlyParams();
        return ApiResult.success(repository.findAll());
    }

    private ApiResult<?> post(ApiRequest request) throws SQLException {
        Declaration declaration = fromParams(request);
        repository.insert(declaration);
        return ApiResult.success("新增成功", repository.find(declaration.no()).orElseThrow());
    }

    private ApiResult<?> put(ApiRequest request) throws SQLException {
        Declaration declaration = fromParams(request);
        if (repository.update(declaration) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("修改成功", repository.find(declaration.no()).orElseThrow());
    }

    private ApiResult<?> delete(ApiRequest request) throws SQLException {
        request.ensureOnlyParams("no");
        if (repository.delete(request.requireText("no")) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("刪除成功", null);
    }

    private static Declaration fromParams(ApiRequest request) {
        request.ensureOnlyParams(FIELDS);
        return new Declaration(
                request.requireText("no"),
                request.requireText("type"),
                request.requireText("importer"),
                request.requireDecimal("amount"),
                request.requireText("currency"),
                request.requireDate("declDate"),
                request.optionalDateTime("releaseAt").orElse(null),
                null,
                null);
    }
}
