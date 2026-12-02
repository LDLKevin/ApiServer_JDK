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
 * CRUD on 報單 (WPWB_KMDC) at {@code /api/kuanmao/v1/declaration}. Same shape as
 * {@link ContainerHandler}: GET (all, or {@code ?no=}), POST, PUT (replace every field),
 * DELETE {@code ?no=}.
 *
 * <p>Required: no, type, importer, amount, currency, declDate (yyyy-MM-dd). Optional: releaseAt (yyyy-MM-ddTHH:mm:ss).
 */
public final class DeclarationHandler implements ApiHandler {

    /**
     * One row of WPWB_KMDC（報單）.
     *
     * @param no 報單號碼
     * @param type 報單類別，例：G1、G5
     * @param importer 進/出口人
     * @param amount 申報金額
     * @param currency 幣別，例：TWD
     * @param declDate 申報日
     * @param releaseAt 放行時間；未放行為 null
     * @param createdAt set by the DB; {@code null} in a record built from request parameters
     */
    public record Declaration(
            String no,
            String type,
            String importer,
            BigDecimal amount,
            String currency,
            LocalDate declDate,
            LocalDateTime releaseAt,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    private final ConnectionProvider connections;

    public DeclarationHandler(ConnectionProvider connections) {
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
        Declaration declaration = fromParams(request);
        insertRow(declaration);
        return ApiResult.success("新增成功", find(declaration.no()).orElseThrow());
    }

    private ApiResult<?> put(ApiRequest request) throws SQLException {
        Declaration declaration = fromParams(request);
        if (updateRow(declaration) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("修改成功", find(declaration.no()).orElseThrow());
    }

    private ApiResult<?> delete(ApiRequest request) throws SQLException {
        if (deleteRow(request.requireText("no")) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("刪除成功", null);
    }

    private static Declaration fromParams(ApiRequest request) {
        return new Declaration(
                request.requireText("no"),
                request.requireText("type"),
                request.requireText("importer"),
                request.requireDecimal("amount"),
                request.requireText("currency"),
                request.requireDate("declDate"),
                request.dateTime("releaseAt"),
                null,
                null);
    }

    // ---- SQL ----

    private List<Declaration> findAll() throws SQLException {
        List<Declaration> rows = new ArrayList<>();
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT KMDC_NO,
                               KMDC_TYPE,
                               KMDC_IMPORTER,
                               KMDC_AMOUNT,
                               KMDC_CURRENCY,
                               KMDC_DECL_DATE,
                               KMDC_RELEASE_AT,
                               KMDC_CREATED_AT,
                               KMDC_UPDATED_AT
                          FROM WPWB_KMDC
                         ORDER BY KMDC_NO
                        """);
                ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                rows.add(toDeclaration(resultSet));
            }
        }
        return rows;
    }

    private Optional<Declaration> find(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT KMDC_NO,
                               KMDC_TYPE,
                               KMDC_IMPORTER,
                               KMDC_AMOUNT,
                               KMDC_CURRENCY,
                               KMDC_DECL_DATE,
                               KMDC_RELEASE_AT,
                               KMDC_CREATED_AT,
                               KMDC_UPDATED_AT
                          FROM WPWB_KMDC
                         WHERE KMDC_NO = ?
                        """)) {
            statement.setString(1, no);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(toDeclaration(resultSet)) : Optional.empty();
            }
        }
    }

    private void insertRow(Declaration declaration) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        INSERT INTO WPWB_KMDC
                               (KMDC_NO,
                                KMDC_TYPE,
                                KMDC_IMPORTER,
                                KMDC_AMOUNT,
                                KMDC_CURRENCY,
                                KMDC_DECL_DATE,
                                KMDC_RELEASE_AT)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """)) {
            statement.setString(1, declaration.no());
            statement.setString(2, declaration.type());
            statement.setString(3, declaration.importer());
            statement.setBigDecimal(4, declaration.amount());
            statement.setString(5, declaration.currency());
            statement.setString(6, DbDates.toDb(declaration.declDate()));
            statement.setString(7, DbDates.toDb(declaration.releaseAt()));
            statement.executeUpdate();
        }
    }

    /** @return rows updated: 0 when {@code no} does not exist */
    private int updateRow(Declaration declaration) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        UPDATE WPWB_KMDC
                           SET KMDC_TYPE       = ?,
                               KMDC_IMPORTER   = ?,
                               KMDC_AMOUNT     = ?,
                               KMDC_CURRENCY   = ?,
                               KMDC_DECL_DATE  = ?,
                               KMDC_RELEASE_AT = ?,
                               KMDC_UPDATED_AT = ?
                         WHERE KMDC_NO = ?
                        """)) {
            statement.setString(1, declaration.type());
            statement.setString(2, declaration.importer());
            statement.setBigDecimal(3, declaration.amount());
            statement.setString(4, declaration.currency());
            statement.setString(5, DbDates.toDb(declaration.declDate()));
            statement.setString(6, DbDates.toDb(declaration.releaseAt()));
            statement.setString(7, DbDates.now());
            statement.setString(8, declaration.no());
            return statement.executeUpdate();
        }
    }

    /** @return rows deleted: 0 when {@code no} does not exist */
    private int deleteRow(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        DELETE FROM WPWB_KMDC
                         WHERE KMDC_NO = ?
                        """)) {
            statement.setString(1, no);
            return statement.executeUpdate();
        }
    }

    private static Declaration toDeclaration(ResultSet resultSet) throws SQLException {
        return new Declaration(
                resultSet.getString("KMDC_NO"),
                resultSet.getString("KMDC_TYPE"),
                resultSet.getString("KMDC_IMPORTER"),
                resultSet.getBigDecimal("KMDC_AMOUNT"),
                resultSet.getString("KMDC_CURRENCY"),
                DbDates.date(resultSet, "KMDC_DECL_DATE"),
                DbDates.dateTime(resultSet, "KMDC_RELEASE_AT"),
                DbDates.dateTime(resultSet, "KMDC_CREATED_AT"),
                DbDates.dateTime(resultSet, "KMDC_UPDATED_AT"));
    }
}
