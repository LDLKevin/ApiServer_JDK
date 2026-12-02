package com.eitc.apiserver.api.weixingquan.v1;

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
 * CRUD on 警報 (WPWB_WXAL) at {@code /api/weixingquan/v1/alert}. Same shape as
 * {@code kuanmao.v1.ContainerHandler}: GET (all, or {@code ?no=}), POST, PUT (replace
 * every field), DELETE {@code ?no=}.
 *
 * <p>Required: no, deviceId, type, occurredAt (yyyy-MM-ddTHH:mm:ss), resolved. Optional: message.
 */
public final class AlertHandler implements ApiHandler {

    /**
     * One row of WPWB_WXAL（警報）.
     *
     * @param no 警報編號
     * @param deviceId 裝置序號；必須是已存在的裝置
     * @param type LOWBAT / GEOFENCE / SOS
     * @param message 說明
     * @param occurredAt 發生時間
     * @param resolved Y=已處理、N=未處理
     * @param createdAt set by the DB; {@code null} in a record built from request parameters
     */
    public record Alert(
            String no,
            String deviceId,
            String type,
            String message,
            LocalDateTime occurredAt,
            String resolved,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    private final ConnectionProvider connections;

    public AlertHandler(ConnectionProvider connections) {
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
        String no = request.text("no");
        if (no == null) {
            return ApiResult.success(findAll());
        }
        return ApiResult.found(find(no));
    }

    private ApiResult<?> post(ApiRequest request) throws SQLException {
        Alert alert = fromParams(request);
        insertRow(alert);
        return ApiResult.success("新增成功", find(alert.no()).orElseThrow());
    }

    private ApiResult<?> put(ApiRequest request) throws SQLException {
        Alert alert = fromParams(request);
        if (updateRow(alert) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("修改成功", find(alert.no()).orElseThrow());
    }

    private ApiResult<?> delete(ApiRequest request) throws SQLException {
        if (deleteRow(request.requireText("no")) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("刪除成功", null);
    }

    private static Alert fromParams(ApiRequest request) {
        return new Alert(
                request.requireText("no"),
                request.requireText("deviceId"),
                request.requireText("type"),
                request.text("message"),
                request.requireDateTime("occurredAt"),
                request.requireText("resolved"),
                null,
                null);
    }

    // ---- SQL ----

    private List<Alert> findAll() throws SQLException {
        List<Alert> rows = new ArrayList<>();
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT WXAL_NO,
                               WXAL_DEVICE_ID,
                               WXAL_TYPE,
                               WXAL_MESSAGE,
                               WXAL_OCCURRED_AT,
                               WXAL_RESOLVED,
                               WXAL_CREATED_AT,
                               WXAL_UPDATED_AT
                          FROM WPWB_WXAL
                         ORDER BY WXAL_NO
                        """);
                ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                rows.add(toAlert(resultSet));
            }
        }
        return rows;
    }

    private Optional<Alert> find(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT WXAL_NO,
                               WXAL_DEVICE_ID,
                               WXAL_TYPE,
                               WXAL_MESSAGE,
                               WXAL_OCCURRED_AT,
                               WXAL_RESOLVED,
                               WXAL_CREATED_AT,
                               WXAL_UPDATED_AT
                          FROM WPWB_WXAL
                         WHERE WXAL_NO = ?
                        """)) {
            statement.setString(1, no);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(toAlert(resultSet)) : Optional.empty();
            }
        }
    }

    private void insertRow(Alert alert) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        INSERT INTO WPWB_WXAL
                               (WXAL_NO,
                                WXAL_DEVICE_ID,
                                WXAL_TYPE,
                                WXAL_MESSAGE,
                                WXAL_OCCURRED_AT,
                                WXAL_RESOLVED)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """)) {
            statement.setString(1, alert.no());
            statement.setString(2, alert.deviceId());
            statement.setString(3, alert.type());
            statement.setString(4, alert.message());
            statement.setString(5, DbDates.toDb(alert.occurredAt()));
            statement.setString(6, alert.resolved());
            statement.executeUpdate();
        }
    }

    /** @return rows updated: 0 when {@code no} does not exist */
    private int updateRow(Alert alert) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        UPDATE WPWB_WXAL
                           SET WXAL_DEVICE_ID   = ?,
                               WXAL_TYPE        = ?,
                               WXAL_MESSAGE     = ?,
                               WXAL_OCCURRED_AT = ?,
                               WXAL_RESOLVED    = ?,
                               WXAL_UPDATED_AT  = ?
                         WHERE WXAL_NO = ?
                        """)) {
            statement.setString(1, alert.deviceId());
            statement.setString(2, alert.type());
            statement.setString(3, alert.message());
            statement.setString(4, DbDates.toDb(alert.occurredAt()));
            statement.setString(5, alert.resolved());
            statement.setString(6, DbDates.now());
            statement.setString(7, alert.no());
            return statement.executeUpdate();
        }
    }

    /** @return rows deleted: 0 when {@code no} does not exist */
    private int deleteRow(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        DELETE FROM WPWB_WXAL
                         WHERE WXAL_NO = ?
                        """)) {
            statement.setString(1, no);
            return statement.executeUpdate();
        }
    }

    private static Alert toAlert(ResultSet resultSet) throws SQLException {
        return new Alert(
                resultSet.getString("WXAL_NO"),
                resultSet.getString("WXAL_DEVICE_ID"),
                resultSet.getString("WXAL_TYPE"),
                resultSet.getString("WXAL_MESSAGE"),
                DbDates.dateTime(resultSet, "WXAL_OCCURRED_AT"),
                resultSet.getString("WXAL_RESOLVED"),
                DbDates.dateTime(resultSet, "WXAL_CREATED_AT"),
                DbDates.dateTime(resultSet, "WXAL_UPDATED_AT"));
    }
}
