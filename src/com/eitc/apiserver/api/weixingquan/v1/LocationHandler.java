package com.eitc.apiserver.api.weixingquan.v1;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Set;

import com.eitc.apiserver.api.weixingquan.Location;
import com.eitc.apiserver.api.weixingquan.LocationRepository;
import com.eitc.apiserver.core.ApiHandler;
import com.eitc.apiserver.core.ApiRequest;
import com.eitc.apiserver.core.ApiResult;

/**
 * CRUD on 定位紀錄 at {@code /api/weixingquan/v1/location}. Template for a composite key.
 *
 * <ul>
 * <li>GET (no params): all; {@code ?deviceId=}: that device's records (possibly empty);
 * {@code ?deviceId=&recordedAt=}: one record (404 when missing).</li>
 * <li>POST form: insert. An unknown {@code deviceId} → 400.</li>
 * <li>PUT form: replace {@code lat, lng, accuracyM} of the key.</li>
 * <li>DELETE {@code ?deviceId=&recordedAt=}.</li>
 * </ul>
 * Required: {@code deviceId, recordedAt (yyyy-MM-ddTHH:mm:ss), lat, lng}. Optional: {@code accuracyM}.
 */
public final class LocationHandler implements ApiHandler {

    private static final String[] FIELDS = {"deviceId", "recordedAt", "lat", "lng", "accuracyM"};

    private final LocationRepository repository;

    public LocationHandler(LocationRepository repository) {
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
        request.ensureOnlyParams("deviceId", "recordedAt");
        Optional<String> deviceId = request.optionalText("deviceId");
        Optional<LocalDateTime> recordedAt = request.optionalDateTime("recordedAt");

        if (recordedAt.isPresent()) {
            if (deviceId.isEmpty()) {
                throw new IllegalArgumentException("查詢 recordedAt 時必須同時提供 deviceId");
            }
            Optional<Location> found = repository.find(deviceId.get(), recordedAt.get());
            return found.isPresent() ? ApiResult.success(found.get()) : ApiResult.error(404, "查無資料");
        }
        if (deviceId.isPresent()) {
            return ApiResult.success(repository.findByDevice(deviceId.get()));
        }
        return ApiResult.success(repository.findAll());
    }

    private ApiResult<?> post(ApiRequest request) throws SQLException {
        Location location = fromParams(request);
        repository.insert(location);
        return ApiResult.success("新增成功",
                repository.find(location.deviceId(), location.recordedAt()).orElseThrow());
    }

    private ApiResult<?> put(ApiRequest request) throws SQLException {
        Location location = fromParams(request);
        if (repository.update(location) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("修改成功",
                repository.find(location.deviceId(), location.recordedAt()).orElseThrow());
    }

    private ApiResult<?> delete(ApiRequest request) throws SQLException {
        request.ensureOnlyParams("deviceId", "recordedAt");
        if (repository.delete(request.requireText("deviceId"),
                request.requireDateTime("recordedAt")) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("刪除成功", null);
    }

    private static Location fromParams(ApiRequest request) {
        request.ensureOnlyParams(FIELDS);
        return new Location(
                request.requireText("deviceId"),
                request.requireDateTime("recordedAt"),
                request.requireDecimal("lat"),
                request.requireDecimal("lng"),
                request.optionalDecimal("accuracyM").orElse(null),
                null,
                null);
    }
}
