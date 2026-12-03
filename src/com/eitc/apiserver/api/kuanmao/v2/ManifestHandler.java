package com.eitc.apiserver.api.kuanmao.v2;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.eitc.apiserver.core.ApiHandler;
import com.eitc.apiserver.core.ApiRequest;
import com.eitc.apiserver.core.ApiResult;
import com.eitc.apiserver.core.db.ConnectionProvider;
import com.eitc.apiserver.core.db.DbDates;

/**
 * 艙單 at {@code /api/kuanmao/v2/manifest}. Same API and response as
 * {@code kuanmao.v1.ManifestHandler}; only the read differs.
 *
 * <ul>
 * <li>GET (no params): every manifest with its bills and items; {@code ?no=}: one.</li>
 * <li>POST / PUT form: the manifest level only (bills and items are maintained in SQL).</li>
 * <li>DELETE {@code ?no=}: the manifest and, by cascade, its bills and items.</li>
 * </ul>
 * Required: {@code no, vessel, voyage, port, arrivalDate (yyyy-MM-dd), status}.
 *
 * <p>Reading: one query, WPWB_KMMF LEFT JOIN WPWB_KMBL LEFT JOIN WPWB_KMIT, so each row is
 * one item with its bill and manifest columns repeated. Rows are assembled top-down: the
 * first row of a manifest creates it, the first row of a bill creates the bill and adds it
 * to the manifest, every row with an item adds the item to its bill. LEFT JOIN keeps
 * manifests without bills (bill columns are NULL) and bills without items.
 */
public final class ManifestHandler implements ApiHandler {

    /**
     * 艙單 with its 提單 and 貨物明細. Each list is never {@code null} (empty when there are no rows).
     *
     * @param status D = 草稿, S = 已申報
     * @param bills  提單; empty for a manifest without any
     */
    public record Manifest(
            String no,
            String vessel,
            String voyage,
            String port,
            LocalDate arrivalDate,
            String status,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            List<Bill> bills) {

        /** 提單 (WPWB_KMBL). */
        public record Bill(
                String no,
                String shipper,
                String consignee,
                BigDecimal weightKg,
                LocalDate issueDate,
                List<Item> items) {
        }

        /** 貨物明細 (WPWB_KMIT). */
        public record Item(
                int seq,
                String description,
                String hsCode,
                int qty,
                String unit,
                BigDecimal amount) {
        }
    }

    private final ConnectionProvider connections;

    public ManifestHandler(ConnectionProvider connections) {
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
            return ApiResult.success(load(null));
        }
        return ApiResult.found(find(no));
    }

    private ApiResult<?> post(ApiRequest request) throws SQLException {
        Manifest manifest = fromParams(request);
        insertRow(manifest);
        return ApiResult.success("新增成功", find(manifest.no()).orElseThrow());
    }

    private ApiResult<?> put(ApiRequest request) throws SQLException {
        Manifest manifest = fromParams(request);
        if (updateRow(manifest) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("修改成功", find(manifest.no()).orElseThrow());
    }

    private ApiResult<?> delete(ApiRequest request) throws SQLException {
        if (deleteRow(request.requireText("no")) == 0) {
            return ApiResult.error(404, "查無資料");
        }
        return ApiResult.success("刪除成功", null);
    }

    private static Manifest fromParams(ApiRequest request) {
        return new Manifest(
                request.requireText("no"),
                request.requireText("vessel"),
                request.requireText("voyage"),
                request.requireText("port"),
                request.requireDate("arrivalDate"),
                request.requireText("status"),
                null,
                null,
                List.of());
    }

    // ---- SQL ----

    private Optional<Manifest> find(String no) throws SQLException {
        List<Manifest> manifests = load(no);
        return manifests.isEmpty() ? Optional.empty() : Optional.of(manifests.get(0));
    }

    /**
     * Binds the manifest number twice in {@code (? IS NULL OR KMMF_NO = ?)}.
     *
     * <p>The records are created with an empty {@link ArrayList} and filled afterwards, so
     * {@code bills()} and {@code items()} are mutable lists here.
     *
     * @param no a manifest number, or {@code null} for all
     */
    private List<Manifest> load(String no) throws SQLException {
        Map<String, Manifest> manifests = new LinkedHashMap<>();
        Map<String, Manifest.Bill> bills = new HashMap<>();   // key "manifest|bill"

        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT KMMF_NO,
                               KMMF_VESSEL,
                               KMMF_VOYAGE,
                               KMMF_PORT,
                               KMMF_ARRIVAL_DATE,
                               KMMF_STATUS,
                               KMMF_CREATED_AT,
                               KMMF_UPDATED_AT,
                               KMBL_NO,
                               KMBL_SHIPPER,
                               KMBL_CONSIGNEE,
                               KMBL_WEIGHT_KG,
                               KMBL_ISSUE_DATE,
                               KMIT_SEQ,
                               KMIT_DESC,
                               KMIT_HS_CODE,
                               KMIT_QTY,
                               KMIT_UNIT,
                               KMIT_AMOUNT
                          FROM WPWB_KMMF LEFT JOIN WPWB_KMBL
				                                ON KMBL_MF_NO = KMMF_NO
				                         LEFT JOIN WPWB_KMIT
				                                ON KMIT_MF_NO = KMBL_MF_NO
                           AND KMIT_BL_NO = KMBL_NO
                         WHERE (? IS NULL OR KMMF_NO = ?)
                         ORDER BY KMMF_NO, KMBL_NO, KMIT_SEQ
                        """)) {
            statement.setString(1, no);
            statement.setString(2, no);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    // manifest: created on its first row
                    String manifestNo = resultSet.getString("KMMF_NO");
                    Manifest manifest = manifests.get(manifestNo);
                    if (manifest == null) {
                        manifest = new Manifest(
                                manifestNo,
                                resultSet.getString("KMMF_VESSEL"),
                                resultSet.getString("KMMF_VOYAGE"),
                                resultSet.getString("KMMF_PORT"),
                                DbDates.date(resultSet, "KMMF_ARRIVAL_DATE"),
                                resultSet.getString("KMMF_STATUS"),
                                DbDates.dateTime(resultSet, "KMMF_CREATED_AT"),
                                DbDates.dateTime(resultSet, "KMMF_UPDATED_AT"),
                                new ArrayList<>());
                        manifests.put(manifestNo, manifest);
                    }

                    // bill: NULL when the manifest has none
                    String billNo = resultSet.getString("KMBL_NO");
                    if (billNo == null) {
                        continue;
                    }
                    String billKey = manifestNo + "|" + billNo;
                    Manifest.Bill bill = bills.get(billKey);
                    if (bill == null) {
                        bill = new Manifest.Bill(
                                billNo,
                                resultSet.getString("KMBL_SHIPPER"),
                                resultSet.getString("KMBL_CONSIGNEE"),
                                resultSet.getBigDecimal("KMBL_WEIGHT_KG"),
                                DbDates.date(resultSet, "KMBL_ISSUE_DATE"),
                                new ArrayList<>());
                        bills.put(billKey, bill);
                        manifest.bills().add(bill);
                    }

                    // item: NULL when the bill has none
                    int seq = resultSet.getInt("KMIT_SEQ");
                    if (resultSet.wasNull()) {
                        continue;
                    }
                    bill.items().add(new Manifest.Item(
                            seq,
                            resultSet.getString("KMIT_DESC"),
                            resultSet.getString("KMIT_HS_CODE"),
                            resultSet.getInt("KMIT_QTY"),
                            resultSet.getString("KMIT_UNIT"),
                            resultSet.getBigDecimal("KMIT_AMOUNT")));
                }
            }
        }
        return new ArrayList<>(manifests.values());
    }

    /** Inserts the manifest level; {@code manifest.bills()} is ignored. */
    private void insertRow(Manifest manifest) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        INSERT INTO WPWB_KMMF
                               (KMMF_NO,
                                KMMF_VESSEL,
                                KMMF_VOYAGE,
                                KMMF_PORT,
                                KMMF_ARRIVAL_DATE,
                                KMMF_STATUS)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """)) {
            statement.setString(1, manifest.no());
            statement.setString(2, manifest.vessel());
            statement.setString(3, manifest.voyage());
            statement.setString(4, manifest.port());
            statement.setString(5, DbDates.toDb(manifest.arrivalDate()));
            statement.setString(6, manifest.status());
            statement.executeUpdate();
        }
    }

    /** Updates the manifest level; bills and items are untouched. @return rows updated */
    private int updateRow(Manifest manifest) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        UPDATE WPWB_KMMF
                           SET KMMF_VESSEL       = ?,
                               KMMF_VOYAGE       = ?,
                               KMMF_PORT         = ?,
                               KMMF_ARRIVAL_DATE = ?,
                               KMMF_STATUS       = ?,
                               KMMF_UPDATED_AT   = ?
                         WHERE KMMF_NO = ?
                        """)) {
            statement.setString(1, manifest.vessel());
            statement.setString(2, manifest.voyage());
            statement.setString(3, manifest.port());
            statement.setString(4, DbDates.toDb(manifest.arrivalDate()));
            statement.setString(5, manifest.status());
            statement.setString(6, DbDates.now());
            statement.setString(7, manifest.no());
            return statement.executeUpdate();
        }
    }

    /** Deletes the manifest; its bills and items go with it (cascade). @return rows deleted */
    private int deleteRow(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        DELETE FROM WPWB_KMMF
                         WHERE KMMF_NO = ?
                        """)) {
            statement.setString(1, no);
            return statement.executeUpdate();
        }
    }
}
