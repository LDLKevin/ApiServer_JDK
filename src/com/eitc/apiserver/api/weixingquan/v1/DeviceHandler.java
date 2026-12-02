package com.eitc.apiserver.api.weixingquan.v1;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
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
 * CRUD on 裝置 (WPWB_WXDV) at {@code /api/weixingquan/v1/device}. Same shape as
 * {@code kuanmao.v1.ContainerHandler}: GET (all, or {@code ?id=}), POST, PUT (replace
 * every field), DELETE {@code ?id=}.
 *
 * <p>Required: id, name, owner, activatedDate (yyyy-MM-dd), status. Optional: battery.
 */
public final class DeviceHandler implements ApiHandler {

    /**
     * One row of WPWB_WXDV（裝置）.
     *
     * @param id 裝置序號（IMEI）
     * @param name 配戴的犬隻名稱
     * @param owner 飼主
     * @param battery 電量 0–100
     * @param activatedDate 啟用日
     * @param status A=使用中、D=停用
     * @param createdAt set by the DB; {@code null} in a record built from request parameters
     */
    public record Device(
            String id,
            String name,
            String owner,
            Integer battery,
            LocalDate activatedDate,
            String status,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    private final ConnectionProvider connections;

    public DeviceHandler(ConnectionProvider connections) {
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
        String id = request.text("id");
        if (id == null) {
            return ApiResult.success(findAll());
        }
        return ApiResult.found(find(id));
    }

    private ApiResult<?> post(ApiRequest request) throws SQLException {
        Device device = fromParams(request);
        insertRow(device);
        return ApiResult.success("新增成功", find(device.id()).orElseThrow());
    }

    private ApiResult<?> put(ApiRequest request) throws SQLException {
        Device device = fromParams(request);
        if (updateRow(device) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("修改成功", find(device.id()).orElseThrow());
    }

    private ApiResult<?> delete(ApiRequest request) throws SQLException {
        if (deleteRow(request.requireText("id")) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("刪除成功", null);
    }

    private static Device fromParams(ApiRequest request) {
        return new Device(
                request.requireText("id"),
                request.requireText("name"),
                request.requireText("owner"),
                request.integer("battery"),
                request.requireDate("activatedDate"),
                request.requireText("status"),
                null,
                null);
    }

    // ---- SQL ----

    private List<Device> findAll() throws SQLException {
        List<Device> rows = new ArrayList<>();
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT WXDV_ID,
                               WXDV_NAME,
                               WXDV_OWNER,
                               WXDV_BATTERY,
                               WXDV_ACTIVATED_DATE,
                               WXDV_STATUS,
                               WXDV_CREATED_AT,
                               WXDV_UPDATED_AT
                          FROM WPWB_WXDV
                         ORDER BY WXDV_ID
                        """);
                ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                rows.add(toDevice(resultSet));
            }
        }
        return rows;
    }

    private Optional<Device> find(String id) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT WXDV_ID,
                               WXDV_NAME,
                               WXDV_OWNER,
                               WXDV_BATTERY,
                               WXDV_ACTIVATED_DATE,
                               WXDV_STATUS,
                               WXDV_CREATED_AT,
                               WXDV_UPDATED_AT
                          FROM WPWB_WXDV
                         WHERE WXDV_ID = ?
                        """)) {
            statement.setString(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(toDevice(resultSet)) : Optional.empty();
            }
        }
    }

    private void insertRow(Device device) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        INSERT INTO WPWB_WXDV
                               (WXDV_ID,
                                WXDV_NAME,
                                WXDV_OWNER,
                                WXDV_BATTERY,
                                WXDV_ACTIVATED_DATE,
                                WXDV_STATUS)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """)) {
            statement.setString(1, device.id());
            statement.setString(2, device.name());
            statement.setString(3, device.owner());
            statement.setObject(4, device.battery(), Types.INTEGER);
            statement.setString(5, DbDates.toDb(device.activatedDate()));
            statement.setString(6, device.status());
            statement.executeUpdate();
        }
    }

    /** @return rows updated: 0 when {@code id} does not exist */
    private int updateRow(Device device) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        UPDATE WPWB_WXDV
                           SET WXDV_NAME           = ?,
                               WXDV_OWNER          = ?,
                               WXDV_BATTERY        = ?,
                               WXDV_ACTIVATED_DATE = ?,
                               WXDV_STATUS         = ?,
                               WXDV_UPDATED_AT     = ?
                         WHERE WXDV_ID = ?
                        """)) {
            statement.setString(1, device.name());
            statement.setString(2, device.owner());
            statement.setObject(3, device.battery(), Types.INTEGER);
            statement.setString(4, DbDates.toDb(device.activatedDate()));
            statement.setString(5, device.status());
            statement.setString(6, DbDates.now());
            statement.setString(7, device.id());
            return statement.executeUpdate();
        }
    }

    /** @return rows deleted: 0 when {@code id} does not exist */
    private int deleteRow(String id) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        DELETE FROM WPWB_WXDV
                         WHERE WXDV_ID = ?
                        """)) {
            statement.setString(1, id);
            return statement.executeUpdate();
        }
    }

    private static Device toDevice(ResultSet resultSet) throws SQLException {
        return new Device(
                resultSet.getString("WXDV_ID"),
                resultSet.getString("WXDV_NAME"),
                resultSet.getString("WXDV_OWNER"),
                intOrNull(resultSet.getBigDecimal("WXDV_BATTERY")),
                DbDates.date(resultSet, "WXDV_ACTIVATED_DATE"),
                resultSet.getString("WXDV_STATUS"),
                DbDates.dateTime(resultSet, "WXDV_CREATED_AT"),
                DbDates.dateTime(resultSet, "WXDV_UPDATED_AT"));
    }

    private static Integer intOrNull(BigDecimal value) {
        return value == null ? null : value.intValueExact();
    }
}
