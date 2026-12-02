package com.eitc.apiserver.api.weixingquan.v1;

import java.sql.SQLException;
import java.util.Optional;
import java.util.Set;

import com.eitc.apiserver.api.weixingquan.Device;
import com.eitc.apiserver.api.weixingquan.DeviceRepository;
import com.eitc.apiserver.core.ApiHandler;
import com.eitc.apiserver.core.ApiRequest;
import com.eitc.apiserver.core.ApiResult;

/**
 * CRUD on 裝置 at {@code /api/weixingquan/v1/device}. Same shape as
 * {@code kuanmao.v1.ContainerHandler}: GET (all, or {@code ?id=}), POST, PUT (replace
 * every field), DELETE {@code ?id=}.
 *
 * <p>Required: id, name, owner, activatedDate (yyyy-MM-dd), status. Optional: battery.
 */
public final class DeviceHandler implements ApiHandler {

    private static final String[] FIELDS = {"id", "name", "owner", "battery", "activatedDate", "status"};

    private final DeviceRepository repository;

    public DeviceHandler(DeviceRepository repository) {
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
        if (request.optionalParam("id").isPresent()) {
            request.ensureOnlyParams("id");
            Optional<Device> found = repository.find(request.requireText("id"));
            return found.isPresent() ? ApiResult.success(found.get()) : ApiResult.error(404, "查無資料");
        }
        request.ensureOnlyParams();
        return ApiResult.success(repository.findAll());
    }

    private ApiResult<?> post(ApiRequest request) throws SQLException {
        Device device = fromParams(request);
        repository.insert(device);
        return ApiResult.success("新增成功", repository.find(device.id()).orElseThrow());
    }

    private ApiResult<?> put(ApiRequest request) throws SQLException {
        Device device = fromParams(request);
        if (repository.update(device) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("修改成功", repository.find(device.id()).orElseThrow());
    }

    private ApiResult<?> delete(ApiRequest request) throws SQLException {
        request.ensureOnlyParams("id");
        if (repository.delete(request.requireText("id")) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("刪除成功", null);
    }

    private static Device fromParams(ApiRequest request) {
        request.ensureOnlyParams(FIELDS);
        return new Device(
                request.requireText("id"),
                request.requireText("name"),
                request.requireText("owner"),
                request.optionalInt("battery").orElse(null),
                request.requireDate("activatedDate"),
                request.requireText("status"),
                null,
                null);
    }
}
