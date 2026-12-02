package com.eitc.apiserver.api.kuanmao;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.eitc.apiserver.core.db.ConnectionProvider;
import com.eitc.apiserver.core.db.DbDates;

/**
 * SQL for WPWB_KMVY（船舶航次）. Same shape as {@code kuanmao.ContainerRepository}.
 */
public final class VoyageRepository {

    private static final String COLUMNS =
            "KMVY_NO, KMVY_VESSEL, KMVY_PORT, KMVY_ETA_AT, KMVY_ETD_AT, KMVY_TEU,"
            + " KMVY_CREATED_AT, KMVY_UPDATED_AT";
    private static final String SELECT_ALL =
            "SELECT " + COLUMNS + " FROM WPWB_KMVY ORDER BY KMVY_NO";
    private static final String SELECT_ONE =
            "SELECT " + COLUMNS + " FROM WPWB_KMVY WHERE KMVY_NO = ?";
    private static final String INSERT =
            "INSERT INTO WPWB_KMVY (KMVY_NO, KMVY_VESSEL, KMVY_PORT, KMVY_ETA_AT, KMVY_ETD_AT, KMVY_TEU)"
            + " VALUES (?, ?, ?, ?, ?, ?)";
    private static final String UPDATE =
            "UPDATE WPWB_KMVY SET KMVY_VESSEL = ?, KMVY_PORT = ?, KMVY_ETA_AT = ?, KMVY_ETD_AT = ?, KMVY_TEU = ?, KMVY_UPDATED_AT = ?"
            + " WHERE KMVY_NO = ?";
    private static final String DELETE =
            "DELETE FROM WPWB_KMVY WHERE KMVY_NO = ?";

    private final ConnectionProvider connections;

    public VoyageRepository(ConnectionProvider connections) {
        this.connections = connections;
    }

    public List<Voyage> findAll() throws SQLException {
        List<Voyage> rows = new ArrayList<>();
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_ALL);
                ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                rows.add(toVoyage(resultSet));
            }
        }
        return rows;
    }

    public Optional<Voyage> find(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_ONE)) {
            statement.setString(1, no);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(toVoyage(resultSet)) : Optional.empty();
            }
        }
    }

    public void insert(Voyage voyage) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(INSERT)) {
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
    public int update(Voyage voyage) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(UPDATE)) {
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
    public int delete(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(DELETE)) {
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
