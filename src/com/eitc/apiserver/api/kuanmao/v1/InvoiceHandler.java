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
 * CRUD on 發票 (WPWB_KMIV) at {@code /api/kuanmao/v1/invoice}. Same shape as
 * {@link ContainerHandler}: GET (all, or {@code ?no=}), POST, PUT (replace every field),
 * DELETE {@code ?no=}.
 *
 * <p>Required: no, buyer, amount, tax, invoiceDate (yyyy-MM-dd), status. Optional: buyerId.
 */
public final class InvoiceHandler implements ApiHandler {

    /**
     * One row of WPWB_KMIV（發票）.
     *
     * @param no 發票號碼
     * @param buyerId 買方統一編號；個人為 null
     * @param buyer 買方名稱
     * @param amount 未稅金額
     * @param tax 稅額
     * @param invoiceDate 開立日
     * @param status N=正常、V=作廢
     * @param createdAt set by the DB; {@code null} in a record built from request parameters
     */
    public record Invoice(
            String no,
            String buyerId,
            String buyer,
            BigDecimal amount,
            BigDecimal tax,
            LocalDate invoiceDate,
            String status,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    private final ConnectionProvider connections;

    public InvoiceHandler(ConnectionProvider connections) {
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
        Invoice invoice = fromParams(request);
        insertRow(invoice);
        return ApiResult.success("新增成功", find(invoice.no()).orElseThrow());
    }

    private ApiResult<?> put(ApiRequest request) throws SQLException {
        Invoice invoice = fromParams(request);
        if (updateRow(invoice) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("修改成功", find(invoice.no()).orElseThrow());
    }

    private ApiResult<?> delete(ApiRequest request) throws SQLException {
        if (deleteRow(request.requireText("no")) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("刪除成功", null);
    }

    private static Invoice fromParams(ApiRequest request) {
        return new Invoice(
                request.requireText("no"),
                request.text("buyerId"),
                request.requireText("buyer"),
                request.requireDecimal("amount"),
                request.requireDecimal("tax"),
                request.requireDate("invoiceDate"),
                request.requireText("status"),
                null,
                null);
    }

    // ---- SQL ----

    private List<Invoice> findAll() throws SQLException {
        List<Invoice> rows = new ArrayList<>();
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT KMIV_NO,
                               KMIV_BUYER_ID,
                               KMIV_BUYER,
                               KMIV_AMOUNT,
                               KMIV_TAX,
                               KMIV_DATE,
                               KMIV_STATUS,
                               KMIV_CREATED_AT,
                               KMIV_UPDATED_AT
                          FROM WPWB_KMIV
                         ORDER BY KMIV_NO
                        """);
                ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                rows.add(toInvoice(resultSet));
            }
        }
        return rows;
    }

    private Optional<Invoice> find(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT KMIV_NO,
                               KMIV_BUYER_ID,
                               KMIV_BUYER,
                               KMIV_AMOUNT,
                               KMIV_TAX,
                               KMIV_DATE,
                               KMIV_STATUS,
                               KMIV_CREATED_AT,
                               KMIV_UPDATED_AT
                          FROM WPWB_KMIV
                         WHERE KMIV_NO = ?
                        """)) {
            statement.setString(1, no);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(toInvoice(resultSet)) : Optional.empty();
            }
        }
    }

    private void insertRow(Invoice invoice) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        INSERT INTO WPWB_KMIV
                               (KMIV_NO,
                                KMIV_BUYER_ID,
                                KMIV_BUYER,
                                KMIV_AMOUNT,
                                KMIV_TAX,
                                KMIV_DATE,
                                KMIV_STATUS)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """)) {
            statement.setString(1, invoice.no());
            statement.setString(2, invoice.buyerId());
            statement.setString(3, invoice.buyer());
            statement.setBigDecimal(4, invoice.amount());
            statement.setBigDecimal(5, invoice.tax());
            statement.setString(6, DbDates.toDb(invoice.invoiceDate()));
            statement.setString(7, invoice.status());
            statement.executeUpdate();
        }
    }

    /** @return rows updated: 0 when {@code no} does not exist */
    private int updateRow(Invoice invoice) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        UPDATE WPWB_KMIV
                           SET KMIV_BUYER_ID   = ?,
                               KMIV_BUYER      = ?,
                               KMIV_AMOUNT     = ?,
                               KMIV_TAX        = ?,
                               KMIV_DATE       = ?,
                               KMIV_STATUS     = ?,
                               KMIV_UPDATED_AT = ?
                         WHERE KMIV_NO = ?
                        """)) {
            statement.setString(1, invoice.buyerId());
            statement.setString(2, invoice.buyer());
            statement.setBigDecimal(3, invoice.amount());
            statement.setBigDecimal(4, invoice.tax());
            statement.setString(5, DbDates.toDb(invoice.invoiceDate()));
            statement.setString(6, invoice.status());
            statement.setString(7, DbDates.now());
            statement.setString(8, invoice.no());
            return statement.executeUpdate();
        }
    }

    /** @return rows deleted: 0 when {@code no} does not exist */
    private int deleteRow(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        DELETE FROM WPWB_KMIV
                         WHERE KMIV_NO = ?
                        """)) {
            statement.setString(1, no);
            return statement.executeUpdate();
        }
    }

    private static Invoice toInvoice(ResultSet resultSet) throws SQLException {
        return new Invoice(
                resultSet.getString("KMIV_NO"),
                resultSet.getString("KMIV_BUYER_ID"),
                resultSet.getString("KMIV_BUYER"),
                resultSet.getBigDecimal("KMIV_AMOUNT"),
                resultSet.getBigDecimal("KMIV_TAX"),
                DbDates.date(resultSet, "KMIV_DATE"),
                resultSet.getString("KMIV_STATUS"),
                DbDates.dateTime(resultSet, "KMIV_CREATED_AT"),
                DbDates.dateTime(resultSet, "KMIV_UPDATED_AT"));
    }
}
