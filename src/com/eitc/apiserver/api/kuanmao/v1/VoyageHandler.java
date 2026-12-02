package com.eitc.apiserver.api.kuanmao.v1;

import java.sql.SQLException;
import java.util.Optional;
import java.util.Set;

import com.eitc.apiserver.api.kuanmao.Voyage;
import com.eitc.apiserver.api.kuanmao.VoyageRepository;
import com.eitc.apiserver.core.ApiHandler;
import com.eitc.apiserver.core.ApiRequest;
import com.eitc.apiserver.core.ApiResult;

/**
 * CRUD on 船舶航次 at {@code /api/kuanmao/v1/voyage}. Same shape as
 * {@code kuanmao.v1.ContainerHandler}: GET (all, or {@code ?no=}), POST, PUT (replace
 * every field), DELETE {@code ?no=}.
 *
 * <p>Required: no, vessel, port, etaAt (yyyy-MM-ddTHH:mm:ss). Optional: etdAt (yyyy-MM-ddTHH:mm:ss), teu.
 */
public final class VoyageHandler implements ApiHandler {

    private static final String[] FIELDS = {"no", "vessel", "port", "etaAt", "etdAt", "teu"};

    private final VoyageRepository repository;

    public VoyageHandler(VoyageRepository repository) {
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
            Optional<Voyage> found = repository.find(request.requireText("no"));
            return found.isPresent() ? ApiResult.success(found.get()) : ApiResult.error(404, "查無資料");
        }
        request.ensureOnlyParams();
        return ApiResult.success(repository.findAll());
    }

    private ApiResult<?> post(ApiRequest request) throws SQLException {
        Voyage voyage = fromParams(request);
        repository.insert(voyage);
        return ApiResult.success("新增成功", repository.find(voyage.no()).orElseThrow());
    }

    private ApiResult<?> put(ApiRequest request) throws SQLException {
        Voyage voyage = fromParams(request);
        if (repository.update(voyage) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("修改成功", repository.find(voyage.no()).orElseThrow());
    }

    private ApiResult<?> delete(ApiRequest request) throws SQLException {
        request.ensureOnlyParams("no");
        if (repository.delete(request.requireText("no")) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("刪除成功", null);
    }

    private static Voyage fromParams(ApiRequest request) {
        request.ensureOnlyParams(FIELDS);
        return new Voyage(
                request.requireText("no"),
                request.requireText("vessel"),
                request.requireText("port"),
                request.requireDateTime("etaAt"),
                request.optionalDateTime("etdAt").orElse(null),
                request.optionalInt("teu").orElse(null),
                null,
                null);
    }
}
