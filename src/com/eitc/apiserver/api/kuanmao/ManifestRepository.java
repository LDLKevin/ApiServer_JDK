package com.eitc.apiserver.api.kuanmao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.eitc.apiserver.api.kuanmao.Manifest.Bill;
import com.eitc.apiserver.api.kuanmao.Manifest.Item;
import com.eitc.apiserver.core.db.ConnectionProvider;
import com.eitc.apiserver.core.db.DbDates;

/**
 * Reads WPWB_KMMF / WPWB_KMBL / WPWB_KMIT into nested {@link Manifest} records, and writes
 * the manifest level only. Template for nested responses.
 *
 * <p>Reading: one query per table on one connection, each filtered by the same manifest
 * number (or none). Child rows are grouped by their parent key, then records are built
 * bottom-up (items → bills → manifests). A three-table JOIN is avoided: it repeats parent
 * columns on every row and drops manifests without bills unless outer-joined.
 *
 * <p>Writing: insert/update touch WPWB_KMMF only; deleting a manifest removes its bills and
 * items through {@code ON DELETE CASCADE}.
 */
public final class ManifestRepository {

    /** Every query ends with this filter; bind the manifest number twice ({@code null} = all). */
    private static final String FILTER = " WHERE (? IS NULL OR %s = ?) ";

    private static final String SELECT_MANIFESTS =
            "SELECT KMMF_NO, KMMF_VESSEL, KMMF_VOYAGE, KMMF_PORT, KMMF_ARRIVAL_DATE, KMMF_STATUS,"
            + " KMMF_CREATED_AT, KMMF_UPDATED_AT FROM WPWB_KMMF"
            + String.format(FILTER, "KMMF_NO") + "ORDER BY KMMF_NO";
    private static final String SELECT_BILLS =
            "SELECT KMBL_MF_NO, KMBL_NO, KMBL_SHIPPER, KMBL_CONSIGNEE, KMBL_WEIGHT_KG,"
            + " KMBL_ISSUE_DATE FROM WPWB_KMBL"
            + String.format(FILTER, "KMBL_MF_NO") + "ORDER BY KMBL_MF_NO, KMBL_NO";
    private static final String SELECT_ITEMS =
            "SELECT KMIT_MF_NO, KMIT_BL_NO, KMIT_SEQ, KMIT_DESC, KMIT_HS_CODE, KMIT_QTY, KMIT_UNIT,"
            + " KMIT_AMOUNT FROM WPWB_KMIT"
            + String.format(FILTER, "KMIT_MF_NO") + "ORDER BY KMIT_MF_NO, KMIT_BL_NO, KMIT_SEQ";

    private static final String INSERT =
            "INSERT INTO WPWB_KMMF (KMMF_NO, KMMF_VESSEL, KMMF_VOYAGE, KMMF_PORT, KMMF_ARRIVAL_DATE,"
            + " KMMF_STATUS) VALUES (?, ?, ?, ?, ?, ?)";
    private static final String UPDATE =
            "UPDATE WPWB_KMMF SET KMMF_VESSEL = ?, KMMF_VOYAGE = ?, KMMF_PORT = ?,"
            + " KMMF_ARRIVAL_DATE = ?, KMMF_STATUS = ?, KMMF_UPDATED_AT = ? WHERE KMMF_NO = ?";
    private static final String DELETE =
            "DELETE FROM WPWB_KMMF WHERE KMMF_NO = ?";

    private final ConnectionProvider connections;

    public ManifestRepository(ConnectionProvider connections) {
        this.connections = connections;
    }

    public List<Manifest> findAll() throws SQLException {
        return load(null);
    }

    public Optional<Manifest> find(String no) throws SQLException {
        List<Manifest> manifests = load(no);
        return manifests.isEmpty() ? Optional.empty() : Optional.of(manifests.get(0));
    }

    /** Inserts the manifest level; {@code manifest.bills()} is ignored. */
    public void insert(Manifest manifest) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(INSERT)) {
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
    public int update(Manifest manifest) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(UPDATE)) {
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
    public int delete(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(DELETE)) {
            statement.setString(1, no);
            return statement.executeUpdate();
        }
    }

    /** @param no a manifest number, or {@code null} for all */
    private List<Manifest> load(String no) throws SQLException {
        try (Connection connection = connections.openConnection()) {
            // 1. items, grouped by "manifest|bill"
            Map<String, List<Item>> itemsByBill = new HashMap<>();
            try (PreparedStatement statement = filtered(connection, SELECT_ITEMS, no);
                    ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    String billKey = resultSet.getString("KMIT_MF_NO") + "|" + resultSet.getString("KMIT_BL_NO");
                    itemsByBill.computeIfAbsent(billKey, key -> new ArrayList<>()).add(new Item(
                            resultSet.getInt("KMIT_SEQ"),
                            resultSet.getString("KMIT_DESC"),
                            resultSet.getString("KMIT_HS_CODE"),
                            resultSet.getInt("KMIT_QTY"),
                            resultSet.getString("KMIT_UNIT"),
                            resultSet.getBigDecimal("KMIT_AMOUNT")));
                }
            }

            // 2. bills (with their items), grouped by manifest
            Map<String, List<Bill>> billsByManifest = new HashMap<>();
            try (PreparedStatement statement = filtered(connection, SELECT_BILLS, no);
                    ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    String manifestNo = resultSet.getString("KMBL_MF_NO");
                    String billNo = resultSet.getString("KMBL_NO");
                    billsByManifest.computeIfAbsent(manifestNo, key -> new ArrayList<>()).add(new Bill(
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
            try (PreparedStatement statement = filtered(connection, SELECT_MANIFESTS, no);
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

    private static PreparedStatement filtered(Connection connection, String sql, String no)
            throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        statement.setString(1, no);
        statement.setString(2, no);
        return statement;
    }
}
