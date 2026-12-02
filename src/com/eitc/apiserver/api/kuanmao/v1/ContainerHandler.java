package com.eitc.apiserver.api.kuanmao.v1;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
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
 * CRUD on 貨櫃 (WPWB_KMCT) at {@code /api/kuanmao/v1/container}. Template for single-table
 * handlers: one file holds the response record, the HTTP handling and the SQL.
 *
 * <ul>
 * <li>GET: list all.</li>
 * <li>POST form: insert. A duplicate {@code no} becomes 409 in the framework.</li>
 * <li>PUT form: replace every field of {@code no}; omitted optional fields become empty.</li>
 * <li>DELETE {@code ?no=}: delete.</li>
 * </ul>
 * Fields: {@code no, size, owner, status} required; {@code tareKg, mfgDate (yyyy-MM-dd)} optional.
 * Lengths and allowed values are checked by the table (→ 400).
 *
 * <p>SQL rules: {@link PreparedStatement} with the SQL as a text block in the method,
 * try-with-resources, one connection per operation; VARCHAR2 date columns go through
 * {@link DbDates}; {@code *_UPDATED_AT} is set on update, {@code *_CREATED_AT} by the DB default.
 */
public final class ContainerHandler implements ApiHandler {

    /**
     * One row of WPWB_KMCT. Component names become the JSON field names; dates are
     * {@code LocalDate} / {@code LocalDateTime}, written as ISO-8601.
     *
     * @param status    E = 空櫃, F = 重櫃
     * @param createdAt set by the DB; {@code null} in a record built from request parameters
     */
    public record Container(
            String no,
            String size,
            String owner,
            BigDecimal tareKg,
            String status,
            LocalDate mfgDate,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    private final ConnectionProvider connections;

    public ContainerHandler(ConnectionProvider connections) {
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
        Container container = fromParams(request);
        insertRow(container);
        return ApiResult.success("新增成功", find(container.no()).orElseThrow());
    }

    private ApiResult<?> put(ApiRequest request) throws SQLException {
        Container container = fromParams(request);
        if (updateRow(container) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("修改成功", find(container.no()).orElseThrow());
    }

    private ApiResult<?> delete(ApiRequest request) throws SQLException {
        if (deleteRow(request.requireText("no")) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("刪除成功", null);
    }

    private static Container fromParams(ApiRequest request) {
        return new Container(
                request.requireText("no"),
                request.requireText("size"),
                request.requireText("owner"),
                request.decimal("tareKg"),
                request.requireText("status"),
                request.date("mfgDate"),
                null,
                null);
    }

    // ---- SQL ----

    private List<Container> findAll() throws SQLException {
        List<Container> rows = new ArrayList<>();
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT KMCT_NO,
                               KMCT_SIZE,
                               KMCT_OWNER,
                               KMCT_TARE_KG,
                               KMCT_STATUS,
                               KMCT_MFG_DATE,
                               KMCT_CREATED_AT,
                               KMCT_UPDATED_AT
                          FROM WPWB_KMCT
                         ORDER BY KMCT_NO
                        """);
                ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                rows.add(toContainer(resultSet));
            }
        }
        return rows;
    }

    private Optional<Container> find(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT KMCT_NO,
                               KMCT_SIZE,
                               KMCT_OWNER,
                               KMCT_TARE_KG,
                               KMCT_STATUS,
                               KMCT_MFG_DATE,
                               KMCT_CREATED_AT,
                               KMCT_UPDATED_AT
                          FROM WPWB_KMCT
                         WHERE KMCT_NO = ?
                        """)) {
            statement.setString(1, no);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(toContainer(resultSet)) : Optional.empty();
            }
        }
    }

    /** A duplicate {@code no} becomes 409 in the framework. */
    private void insertRow(Container container) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        INSERT INTO WPWB_KMCT
                               (KMCT_NO,
                                KMCT_SIZE,
                                KMCT_OWNER,
                                KMCT_TARE_KG,
                                KMCT_STATUS,
                                KMCT_MFG_DATE)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """)) {
            statement.setString(1, container.no());
            statement.setString(2, container.size());
            statement.setString(3, container.owner());
            statement.setBigDecimal(4, container.tareKg());
            statement.setString(5, container.status());
            statement.setString(6, DbDates.toDb(container.mfgDate()));
            statement.executeUpdate();
        }
    }

    /** @return rows updated: 0 when {@code no} does not exist */
    private int updateRow(Container container) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        UPDATE WPWB_KMCT
                           SET KMCT_SIZE       = ?,
                               KMCT_OWNER      = ?,
                               KMCT_TARE_KG    = ?,
                               KMCT_STATUS     = ?,
                               KMCT_MFG_DATE   = ?,
                               KMCT_UPDATED_AT = ?
                         WHERE KMCT_NO = ?
                        """)) {
            statement.setString(1, container.size());
            statement.setString(2, container.owner());
            statement.setBigDecimal(3, container.tareKg());
            statement.setString(4, container.status());
            statement.setString(5, DbDates.toDb(container.mfgDate()));
            statement.setString(6, DbDates.now());
            statement.setString(7, container.no());
            return statement.executeUpdate();
        }
    }

    /** @return rows deleted: 0 when {@code no} does not exist */
    private int deleteRow(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        DELETE FROM WPWB_KMCT
                         WHERE KMCT_NO = ?
                        """)) {
            statement.setString(1, no);
            return statement.executeUpdate();
        }
    }

    private static Container toContainer(ResultSet resultSet) throws SQLException {
        return new Container(
                resultSet.getString("KMCT_NO"),
                resultSet.getString("KMCT_SIZE"),
                resultSet.getString("KMCT_OWNER"),
                resultSet.getBigDecimal("KMCT_TARE_KG"),
                resultSet.getString("KMCT_STATUS"),
                DbDates.date(resultSet, "KMCT_MFG_DATE"),
                DbDates.dateTime(resultSet, "KMCT_CREATED_AT"),
                DbDates.dateTime(resultSet, "KMCT_UPDATED_AT"));
    }
}
