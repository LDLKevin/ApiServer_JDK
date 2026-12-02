package com.eitc.apiserver.api.kuanmao.v1;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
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
 * CRUD on 船舶航次 (WPWB_KMVY) at {@code /api/kuanmao/v1/voyage}. Same shape as
 * {@link ContainerHandler}: GET (all, or {@code ?no=}), POST, PUT (replace every field),
 * DELETE {@code ?no=}.
 *
 * <p>Required: no, vessel, port, etaAt (yyyy-MM-ddTHH:mm:ss). Optional: etdAt (yyyy-MM-ddTHH:mm:ss), teu.
 */
public final class VoyageHandler implements ApiHandler {

    /**
     * One row of WPWB_KMVY（船舶航次）.
     *
     * @param no 航次代碼
     * @param vessel 船名
     * @param port 港口代碼（UN/LOCODE）
     * @param etaAt 預計到港
     * @param etdAt 預計離港
     * @param teu 裝載量（TEU）
     * @param createdAt set by the DB; {@code null} in a record built from request parameters
     */
    public record Voyage(
            String no,
            String vessel,
            String port,
            LocalDateTime etaAt,
            LocalDateTime etdAt,
            Integer teu,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    private final ConnectionProvider connections;

    public VoyageHandler(ConnectionProvider connections) {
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
        Voyage voyage = fromParams(request);
        insertRow(voyage);
        return ApiResult.success("新增成功", find(voyage.no()).orElseThrow());
    }

    private ApiResult<?> put(ApiRequest request) throws SQLException {
        Voyage voyage = fromParams(request);
        if (updateRow(voyage) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("修改成功", find(voyage.no()).orElseThrow());
    }

    private ApiResult<?> delete(ApiRequest request) throws SQLException {
        if (deleteRow(request.requireText("no")) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("刪除成功", null);
    }

    private static Voyage fromParams(ApiRequest request) {
        return new Voyage(
                request.requireText("no"),
                request.requireText("vessel"),
                request.requireText("port"),
                request.requireDateTime("etaAt"),
                request.dateTime("etdAt"),
                request.integer("teu"),
                null,
                null);
    }

    // ---- SQL ----

    private List<Voyage> findAll() throws SQLException {
        List<Voyage> rows = new ArrayList<>();
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT KMVY_NO,
                               KMVY_VESSEL,
                               KMVY_PORT,
                               KMVY_ETA_AT,
                               KMVY_ETD_AT,
                               KMVY_TEU,
                               KMVY_CREATED_AT,
                               KMVY_UPDATED_AT
                          FROM WPWB_KMVY
                         ORDER BY KMVY_NO
                        """);
                ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                rows.add(toVoyage(resultSet));
            }
        }
        return rows;
    }

    private Optional<Voyage> find(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT KMVY_NO,
                               KMVY_VESSEL,
                               KMVY_PORT,
                               KMVY_ETA_AT,
                               KMVY_ETD_AT,
                               KMVY_TEU,
                               KMVY_CREATED_AT,
                               KMVY_UPDATED_AT
                          FROM WPWB_KMVY
                         WHERE KMVY_NO = ?
                        """)) {
            statement.setString(1, no);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(toVoyage(resultSet)) : Optional.empty();
            }
        }
    }

    private void insertRow(Voyage voyage) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        INSERT INTO WPWB_KMVY
                               (KMVY_NO,
                                KMVY_VESSEL,
                                KMVY_PORT,
                                KMVY_ETA_AT,
                                KMVY_ETD_AT,
                                KMVY_TEU)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """)) {
            statement.setString(1, voyage.no());
            statement.setString(2, voyage.vessel());
            statement.setString(3, voyage.port());
            statement.setString(4, DbDates.toDb(voyage.etaAt()));
            statement.setString(5, DbDates.toDb(voyage.etdAt()));
            statement.setObject(6, voyage.teu(), Types.INTEGER);
            statement.executeUpdate();
        }
    }

    /** @return rows updated: 0 when {@code no} does not exist */
    private int updateRow(Voyage voyage) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        UPDATE WPWB_KMVY
                           SET KMVY_VESSEL     = ?,
                               KMVY_PORT       = ?,
                               KMVY_ETA_AT     = ?,
                               KMVY_ETD_AT     = ?,
                               KMVY_TEU        = ?,
                               KMVY_UPDATED_AT = ?
                         WHERE KMVY_NO = ?
                        """)) {
            statement.setString(1, voyage.vessel());
            statement.setString(2, voyage.port());
            statement.setString(3, DbDates.toDb(voyage.etaAt()));
            statement.setString(4, DbDates.toDb(voyage.etdAt()));
            statement.setObject(5, voyage.teu(), Types.INTEGER);
            statement.setString(6, DbDates.now());
            statement.setString(7, voyage.no());
            return statement.executeUpdate();
        }
    }

    /** @return rows deleted: 0 when {@code no} does not exist */
    private int deleteRow(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        DELETE FROM WPWB_KMVY
                         WHERE KMVY_NO = ?
                        """)) {
            statement.setString(1, no);
            return statement.executeUpdate();
        }
    }

    private static Voyage toVoyage(ResultSet resultSet) throws SQLException {
        return new Voyage(
                resultSet.getString("KMVY_NO"),
                resultSet.getString("KMVY_VESSEL"),
                resultSet.getString("KMVY_PORT"),
                DbDates.dateTime(resultSet, "KMVY_ETA_AT"),
                DbDates.dateTime(resultSet, "KMVY_ETD_AT"),
                intOrNull(resultSet.getBigDecimal("KMVY_TEU")),
                DbDates.dateTime(resultSet, "KMVY_CREATED_AT"),
                DbDates.dateTime(resultSet, "KMVY_UPDATED_AT"));
    }

    private static Integer intOrNull(BigDecimal value) {
        return value == null ? null : value.intValueExact();
    }
}
