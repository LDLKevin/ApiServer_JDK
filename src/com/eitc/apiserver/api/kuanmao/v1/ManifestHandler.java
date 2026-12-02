package com.eitc.apiserver.api.kuanmao.v1;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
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
 * 艙單 at {@code /api/kuanmao/v1/manifest}. Template for a nested response:
 * WPWB_KMMF → WPWB_KMBL → WPWB_KMIT become {@link Manifest} → {@link Manifest.Bill} →
 * {@link Manifest.Item}.
 *
 * <ul>
 * <li>GET (no params): every manifest with its bills and items; {@code ?no=}: one.</li>
 * <li>POST / PUT form: the manifest level only (bills and items are maintained in SQL).</li>
 * <li>DELETE {@code ?no=}: the manifest and, by cascade, its bills and items.</li>
 * </ul>
 * Required: {@code no, vessel, voyage, port, arrivalDate (yyyy-MM-dd), status}.
 *
 * <p>Reading: one query per table on one connection, each filtered by the same manifest
 * number (or none). Child rows are grouped by their parent key, then records are built
 * bottom-up (items → bills → manifests). A three-table JOIN is avoided: it repeats parent
 * columns on every row and drops manifests without bills unless outer-joined.
 */
public final class ManifestHandler implements ApiHandler {

    /**
     * 艙單 with its 提單 and 貨物明細. Each list is never {@code null} (empty when there are no rows).
     *
     * <pre>{@code
     * {
     *   "no": "MF2026120001", "vessel": "長範輪 EVER ACE", ..., "arrivalDate": "2026-12-05",
     *   "bills": [
     *     { "no": "EGLV140000001", "shipper": "...", "weightKg": 12500.5, "issueDate": "2026-11-20",
     *       "items": [ { "seq": 1, "description": "液晶顯示器", "qty": 500, ... } ] }
     *   ]
     * }
     * }</pre>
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
     * Every query binds the manifest number twice in {@code (? IS NULL OR ... = ?)}.
     *
     * @param no a manifest number, or {@code null} for all
     */
    private List<Manifest> load(String no) throws SQLException {
        try (Connection connection = connections.openConnection()) {
            // 1. items, grouped by "manifest|bill"
            Map<String, List<Manifest.Item>> itemsByBill = new HashMap<>();
            try (PreparedStatement statement = filtered(connection,
                    """
                    SELECT KMIT_MF_NO,
                           KMIT_BL_NO,
                           KMIT_SEQ,
                           KMIT_DESC,
                           KMIT_HS_CODE,
                           KMIT_QTY,
                           KMIT_UNIT,
                           KMIT_AMOUNT
                      FROM WPWB_KMIT
                     WHERE (? IS NULL OR KMIT_MF_NO = ?)
                     ORDER BY KMIT_MF_NO, KMIT_BL_NO, KMIT_SEQ
                    """, no);
                    ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    String billKey = resultSet.getString("KMIT_MF_NO") + "|" + resultSet.getString("KMIT_BL_NO");
                    itemsByBill.computeIfAbsent(billKey, key -> new ArrayList<>()).add(new Manifest.Item(
                            resultSet.getInt("KMIT_SEQ"),
                            resultSet.getString("KMIT_DESC"),
                            resultSet.getString("KMIT_HS_CODE"),
                            resultSet.getInt("KMIT_QTY"),
                            resultSet.getString("KMIT_UNIT"),
                            resultSet.getBigDecimal("KMIT_AMOUNT")));
                }
            }

            // 2. bills (with their items), grouped by manifest
            Map<String, List<Manifest.Bill>> billsByManifest = new HashMap<>();
            try (PreparedStatement statement = filtered(connection,
                    """
                    SELECT KMBL_MF_NO,
                           KMBL_NO,
                           KMBL_SHIPPER,
                           KMBL_CONSIGNEE,
                           KMBL_WEIGHT_KG,
                           KMBL_ISSUE_DATE
                      FROM WPWB_KMBL
                     WHERE (? IS NULL OR KMBL_MF_NO = ?)
                     ORDER BY KMBL_MF_NO, KMBL_NO
                    """, no);
                    ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    String manifestNo = resultSet.getString("KMBL_MF_NO");
                    String billNo = resultSet.getString("KMBL_NO");
                    billsByManifest.computeIfAbsent(manifestNo, key -> new ArrayList<>()).add(new Manifest.Bill(
                            billNo,
                            resultSet.getString("KMBL_SHIPPER"),
                            resultSet.getString("KMBL_CONSIGNEE"),
                            resultSet.getBigDecimal("KMBL_WEIGHT_KG"),
                            DbDates.date(resultSet, "KMBL_ISSUE_DATE"),
                            List.copyOf(itemsByBill.getOrDefault(manifestNo + "|" + billNo, List.of()))));
                }
            }

            // 3. manifests (with their bills)
            List<Manifest> manifests = new ArrayList<>();
            try (PreparedStatement statement = filtered(connection,
                    """
                    SELECT KMMF_NO,
                           KMMF_VESSEL,
                           KMMF_VOYAGE,
                           KMMF_PORT,
                           KMMF_ARRIVAL_DATE,
                           KMMF_STATUS,
                           KMMF_CREATED_AT,
                           KMMF_UPDATED_AT
                      FROM WPWB_KMMF
                     WHERE (? IS NULL OR KMMF_NO = ?)
                     ORDER BY KMMF_NO
                    """, no);
                    ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    String manifestNo = resultSet.getString("KMMF_NO");
                    manifests.add(new Manifest(
                            manifestNo,
                            resultSet.getString("KMMF_VESSEL"),
                            resultSet.getString("KMMF_VOYAGE"),
                            resultSet.getString("KMMF_PORT"),
                            DbDates.date(resultSet, "KMMF_ARRIVAL_DATE"),
                            resultSet.getString("KMMF_STATUS"),
                            DbDates.dateTime(resultSet, "KMMF_CREATED_AT"),
                            DbDates.dateTime(resultSet, "KMMF_UPDATED_AT"),
                            List.copyOf(billsByManifest.getOrDefault(manifestNo, List.of()))));
                }
            }
            return manifests;
        }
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

    private static PreparedStatement filtered(Connection connection, String sql, String no)
            throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        statement.setString(1, no);
        statement.setString(2, no);
        return statement;
    }
}
