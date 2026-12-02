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
 * SQL for WPWB_KMDC（報單）. Same shape as {@code kuanmao.ContainerRepository}.
 */
public final class DeclarationRepository {

    private static final String COLUMNS =
            "KMDC_NO, KMDC_TYPE, KMDC_IMPORTER, KMDC_AMOUNT, KMDC_CURRENCY,"
            + " KMDC_DECL_DATE, KMDC_RELEASE_AT, KMDC_CREATED_AT, KMDC_UPDATED_AT";
    private static final String SELECT_ALL =
            "SELECT " + COLUMNS + " FROM WPWB_KMDC ORDER BY KMDC_NO";
    private static final String SELECT_ONE =
            "SELECT " + COLUMNS + " FROM WPWB_KMDC WHERE KMDC_NO = ?";
    private static final String INSERT =
            "INSERT INTO WPWB_KMDC (KMDC_NO, KMDC_TYPE, KMDC_IMPORTER, KMDC_AMOUNT, KMDC_CURRENCY, KMDC_DECL_DATE, KMDC_RELEASE_AT)"
            + " VALUES (?, ?, ?, ?, ?, ?, ?)";
    private static final String UPDATE =
            "UPDATE WPWB_KMDC SET KMDC_TYPE = ?, KMDC_IMPORTER = ?, KMDC_AMOUNT = ?, KMDC_CURRENCY = ?, KMDC_DECL_DATE = ?, KMDC_RELEASE_AT = ?, KMDC_UPDATED_AT = ?"
            + " WHERE KMDC_NO = ?";
    private static final String DELETE =
            "DELETE FROM WPWB_KMDC WHERE KMDC_NO = ?";

    private final ConnectionProvider connections;

    public DeclarationRepository(ConnectionProvider connections) {
        this.connections = connections;
    }

    public List<Declaration> findAll() throws SQLException {
        List<Declaration> rows = new ArrayList<>();
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_ALL);
                ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                rows.add(toDeclaration(resultSet));
            }
        }
        return rows;
    }

    public Optional<Declaration> find(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_ONE)) {
            statement.setString(1, no);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(toDeclaration(resultSet)) : Optional.empty();
            }
        }
    }

    public void insert(Declaration declaration) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(INSERT)) {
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
    public int update(Declaration declaration) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(UPDATE)) {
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
    public int delete(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(DELETE)) {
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
