package com.eitc.apiserver.api.weixingquan.v1;

import java.sql.SQLException;
import java.util.Optional;
import java.util.Set;

import com.eitc.apiserver.api.weixingquan.Alert;
import com.eitc.apiserver.api.weixingquan.AlertRepository;
import com.eitc.apiserver.core.ApiHandler;
import com.eitc.apiserver.core.ApiRequest;
import com.eitc.apiserver.core.ApiResult;

/**
 * CRUD on 警報 at {@code /api/weixingquan/v1/alert}. Same shape as
 * {@code kuanmao.v1.ContainerHandler}: GET (all, or {@code ?no=}), POST, PUT (replace
 * every field), DELETE {@code ?no=}.
 *
 * <p>Required: no, deviceId, type, occurredAt (yyyy-MM-ddTHH:mm:ss), resolved. Optional: message.
 */
public final class AlertHandler implements ApiHandler {

    private static final String[] FIELDS = {"no", "deviceId", "type", "message", "occurredAt", "resolved"};

    private final AlertRepository repository;

    public AlertHandler(AlertRepository repository) {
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
            Optional<Alert> found = repository.find(request.requireText("no"));
            return found.isPresent() ? ApiResult.success(found.get()) : ApiResult.error(404, "查無資料");
        }
        request.ensureOnlyParams();
        return ApiResult.success(repository.findAll());
    }

    private ApiResult<?> post(ApiRequest request) throws SQLException {
        Alert alert = fromParams(request);
        repository.insert(alert);
        return ApiResult.success("新增成功", repository.find(alert.no()).orElseThrow());
    }

    private ApiResult<?> put(ApiRequest request) throws SQLException {
        Alert alert = fromParams(request);
        if (repository.update(alert) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("修改成功", repository.find(alert.no()).orElseThrow());
    }

    private ApiResult<?> delete(ApiRequest request) throws SQLException {
        request.ensureOnlyParams("no");
        if (repository.delete(request.requireText("no")) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("刪除成功", null);
    }

    private static Alert fromParams(ApiRequest request) {
        request.ensureOnlyParams(FIELDS);
        return new Alert(
                request.requireText("no"),
                request.requireText("deviceId"),
                request.requireText("type"),
                request.optionalText("message").orElse(null),
                request.requireDateTime("occurredAt"),
                request.requireText("resolved"),
                null,
                null);
    }
}
