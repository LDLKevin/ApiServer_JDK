package com.eitc.apiserver.api.weixingquan.v1;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.eitc.apiserver.core.ApiHandler;
import com.eitc.apiserver.core.ApiRequest;
import com.eitc.apiserver.core.ApiResult;
import com.eitc.apiserver.core.db.ConnectionProvider;
import com.eitc.apiserver.core.db.DbDates;

/**
 * CRUD on 定位紀錄 (WPWB_WXLC) at {@code /api/weixingquan/v1/location}. Template for a
 * composite key: every statement binds {@code deviceId} and {@code recordedAt}; the time is
 * bound in the DB's VARCHAR2 format.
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

    /**
     * One row of WPWB_WXLC（定位紀錄）. The key is {@code deviceId + recordedAt}.
     *
     * @param deviceId   裝置序號；必須是已存在的裝置
     * @param recordedAt 定位時間
     * @param lat        緯度
     * @param lng        經度
     * @param accuracyM  誤差半徑（公尺）
     * @param createdAt  set by the DB; {@code null} in a record built from request parameters
     */
    public record Location(
            String deviceId,
            LocalDateTime recordedAt,
            BigDecimal lat,
            BigDecimal lng,
            BigDecimal accuracyM,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    private final ConnectionProvider connections;

    public LocationHandler(ConnectionProvider connections) {
        this.connections = connections;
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

    // ---- HTTP ----

    private ApiResult<?> get(ApiRequest request) throws SQLException {
        String deviceId = request.text("deviceId");
        LocalDateTime recordedAt = request.dateTime("recordedAt");

        if (recordedAt != null) {
            if (deviceId == null) {
                return ApiResult.error("查詢 recordedAt 時必須同時提供 deviceId");
            }
            return ApiResult.found(find(deviceId, recordedAt));
        }
        if (deviceId != null) {
            return ApiResult.success(findByDevice(deviceId));
        }
        return ApiResult.success(findAll());
    }

    private ApiResult<?> post(ApiRequest request) throws SQLException {
        Location location = fromParams(request);
        insertRow(location);
        return ApiResult.success("新增成功",
                find(location.deviceId(), location.recordedAt()).orElseThrow());
    }

    private ApiResult<?> put(ApiRequest request) throws SQLException {
        Location location = fromParams(request);
        if (updateRow(location) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("修改成功",
                find(location.deviceId(), location.recordedAt()).orElseThrow());
    }

    private ApiResult<?> delete(ApiRequest request) throws SQLException {
        if (deleteRow(request.requireText("deviceId"), request.requireDateTime("recordedAt")) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("刪除成功", null);
    }

    private static Location fromParams(ApiRequest request) {
        return new Location(
                request.requireText("deviceId"),
                request.requireDateTime("recordedAt"),
                request.requireDecimal("lat"),
                request.requireDecimal("lng"),
                request.decimal("accuracyM"),
                null,
                null);
    }

    // ---- SQL ----

    private List<Location> findAll() throws SQLException {
        List<Location> rows = new ArrayList<>();
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT WXLC_DEVICE_ID,
                               WXLC_RECORDED_AT,
                               WXLC_LAT,
                               WXLC_LNG,
                               WXLC_ACCURACY_M,
                               WXLC_CREATED_AT,
                               WXLC_UPDATED_AT
                          FROM WPWB_WXLC
                         ORDER BY WXLC_DEVICE_ID, WXLC_RECORDED_AT
                        """);
                ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                rows.add(toLocation(resultSet));
            }
        }
        return rows;
    }

    private List<Location> findByDevice(String deviceId) throws SQLException {
        List<Location> rows = new ArrayList<>();
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT WXLC_DEVICE_ID,
                               WXLC_RECORDED_AT,
                               WXLC_LAT,
                               WXLC_LNG,
                               WXLC_ACCURACY_M,
                               WXLC_CREATED_AT,
                               WXLC_UPDATED_AT
                          FROM WPWB_WXLC
                         WHERE WXLC_DEVICE_ID = ?
                         ORDER BY WXLC_DEVICE_ID, WXLC_RECORDED_AT
                        """)) {
            statement.setString(1, deviceId);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    rows.add(toLocation(resultSet));
                }
            }
        }
        return rows;
    }

    private Optional<Location> find(String deviceId, LocalDateTime recordedAt) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT WXLC_DEVICE_ID,
                               WXLC_RECORDED_AT,
                               WXLC_LAT,
                               WXLC_LNG,
                               WXLC_ACCURACY_M,
                               WXLC_CREATED_AT,
                               WXLC_UPDATED_AT
                          FROM WPWB_WXLC
                         WHERE WXLC_DEVICE_ID   = ?
                           AND WXLC_RECORDED_AT = ?
                        """)) {
            statement.setString(1, deviceId);
            statement.setString(2, DbDates.toDb(recordedAt));
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(toLocation(resultSet)) : Optional.empty();
            }
        }
    }

    /** An unknown {@code deviceId} violates the FK, which the framework turns into 400. */
    private void insertRow(Location location) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        INSERT INTO WPWB_WXLC
                               (WXLC_DEVICE_ID,
                                WXLC_RECORDED_AT,
                                WXLC_LAT,
                                WXLC_LNG,
                                WXLC_ACCURACY_M)
                        VALUES (?, ?, ?, ?, ?)
                        """)) {
            statement.setString(1, location.deviceId());
            statement.setString(2, DbDates.toDb(location.recordedAt()));
            statement.setBigDecimal(3, location.lat());
            statement.setBigDecimal(4, location.lng());
            statement.setBigDecimal(5, location.accuracyM());
            statement.executeUpdate();
        }
    }

    /** @return rows updated: 0 when the key does not exist */
    private int updateRow(Location location) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        UPDATE WPWB_WXLC
                           SET WXLC_LAT        = ?,
                               WXLC_LNG        = ?,
                               WXLC_ACCURACY_M = ?,
                               WXLC_UPDATED_AT = ?
                         WHERE WXLC_DEVICE_ID   = ?
                           AND WXLC_RECORDED_AT = ?
                        """)) {
            statement.setBigDecimal(1, location.lat());
            statement.setBigDecimal(2, location.lng());
            statement.setBigDecimal(3, location.accuracyM());
            statement.setString(4, DbDates.now());
            statement.setString(5, location.deviceId());
            statement.setString(6, DbDates.toDb(location.recordedAt()));
            return statement.executeUpdate();
        }
    }

    /** @return rows deleted: 0 when the key does not exist */
    private int deleteRow(String deviceId, LocalDateTime recordedAt) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        DELETE FROM WPWB_WXLC
                         WHERE WXLC_DEVICE_ID   = ?
                           AND WXLC_RECORDED_AT = ?
                        """)) {
            statement.setString(1, deviceId);
            statement.setString(2, DbDates.toDb(recordedAt));
            return statement.executeUpdate();
        }
    }

    private static Location toLocation(ResultSet resultSet) throws SQLException {
        return new Location(
                resultSet.getString("WXLC_DEVICE_ID"),
                DbDates.dateTime(resultSet, "WXLC_RECORDED_AT"),
                resultSet.getBigDecimal("WXLC_LAT"),
                resultSet.getBigDecimal("WXLC_LNG"),
                resultSet.getBigDecimal("WXLC_ACCURACY_M"),
                DbDates.dateTime(resultSet, "WXLC_CREATED_AT"),
                DbDates.dateTime(resultSet, "WXLC_UPDATED_AT"));
    }
}
