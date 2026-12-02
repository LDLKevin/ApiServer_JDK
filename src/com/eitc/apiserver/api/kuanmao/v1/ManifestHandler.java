package com.eitc.apiserver.api.kuanmao.v1;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.eitc.apiserver.api.kuanmao.Manifest;
import com.eitc.apiserver.api.kuanmao.ManifestRepository;
import com.eitc.apiserver.core.ApiHandler;
import com.eitc.apiserver.core.ApiRequest;
import com.eitc.apiserver.core.ApiResult;

/**
 * 艙單 at {@code /api/kuanmao/v1/manifest}. Template for a nested response.
 *
 * <ul>
 * <li>GET (no params): every manifest with its bills and items; {@code ?no=}: one.</li>
 * <li>POST / PUT form: the manifest level only (bills and items are maintained in SQL).</li>
 * <li>DELETE {@code ?no=}: the manifest and, by cascade, its bills and items.</li>
 * </ul>
 * Required: {@code no, vessel, voyage, port, arrivalDate (yyyy-MM-dd), status}.
 */
public final class ManifestHandler implements ApiHandler {

    private static final String[] FIELDS = {"no", "vessel", "voyage", "port", "arrivalDate", "status"};

    private final ManifestRepository repository;

    public ManifestHandler(ManifestRepository repository) {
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
            Optional<Manifest> found = repository.find(request.requireText("no"));
            return found.isPresent() ? ApiResult.success(found.get()) : ApiResult.error(404, "查無資料");
        }
        request.ensureOnlyParams();
        return ApiResult.success(repository.findAll());
    }

    private ApiResult<?> post(ApiRequest request) throws SQLException {
        Manifest manifest = fromParams(request);
        repository.insert(manifest);
        return ApiResult.success("新增成功", repository.find(manifest.no()).orElseThrow());
    }

    private ApiResult<?> put(ApiRequest request) throws SQLException {
        Manifest manifest = fromParams(request);
        if (repository.update(manifest) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("修改成功", repository.find(manifest.no()).orElseThrow());
    }

    private ApiResult<?> delete(ApiRequest request) throws SQLException {
        request.ensureOnlyParams("no");
        if (repository.delete(request.requireText("no")) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("刪除成功", null);
    }

    private static Manifest fromParams(ApiRequest request) {
        request.ensureOnlyParams(FIELDS);
        return new Manifest(
                request.requireText("no"),
                request.requireText("vessel"),
                request.requireText("voyage"),
                request.requireText("port"),
                request.requireDate("arrivalDate"),
                request.requireText("status"),
                null,
                null,
                List.of());
    }
}
