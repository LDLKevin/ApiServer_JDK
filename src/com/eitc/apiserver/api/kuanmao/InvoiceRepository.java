package com.eitc.apiserver.api.kuanmao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.eitc.apiserver.core.db.ConnectionProvider;
import com.eitc.apiserver.core.db.DbDates;

/**
 * SQL for WPWB_KMIV（發票）. Same shape as {@code kuanmao.ContainerRepository}.
 */
public final class InvoiceRepository {

    private static final String COLUMNS =
            "KMIV_NO, KMIV_BUYER_ID, KMIV_BUYER, KMIV_AMOUNT, KMIV_TAX, KMIV_DATE,"
            + " KMIV_STATUS, KMIV_CREATED_AT, KMIV_UPDATED_AT";
    private static final String SELECT_ALL =
            "SELECT " + COLUMNS + " FROM WPWB_KMIV ORDER BY KMIV_NO";
    private static final String SELECT_ONE =
            "SELECT " + COLUMNS + " FROM WPWB_KMIV WHERE KMIV_NO = ?";
    private static final String INSERT =
            "INSERT INTO WPWB_KMIV (KMIV_NO, KMIV_BUYER_ID, KMIV_BUYER, KMIV_AMOUNT, KMIV_TAX, KMIV_DATE, KMIV_STATUS)"
            + " VALUES (?, ?, ?, ?, ?, ?, ?)";
    private static final String UPDATE =
            "UPDATE WPWB_KMIV SET KMIV_BUYER_ID = ?, KMIV_BUYER = ?, KMIV_AMOUNT = ?, KMIV_TAX = ?, KMIV_DATE = ?, KMIV_STATUS = ?, KMIV_UPDATED_AT = ?"
            + " WHERE KMIV_NO = ?";
    private static final String DELETE =
            "DELETE FROM WPWB_KMIV WHERE KMIV_NO = ?";

    private final ConnectionProvider connections;

    public InvoiceRepository(ConnectionProvider connections) {
        this.connections = connections;
    }

    public List<Invoice> findAll() throws SQLException {
        List<Invoice> rows = new ArrayList<>();
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_ALL);
                ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                rows.add(toInvoice(resultSet));
            }
        }
        return rows;
    }

    public Optional<Invoice> find(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_ONE)) {
            statement.setString(1, no);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(toInvoice(resultSet)) : Optional.empty();
            }
        }
    }

    public void insert(Invoice invoice) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(INSERT)) {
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
    public int update(Invoice invoice) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(UPDATE)) {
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
    public int delete(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(DELETE)) {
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
