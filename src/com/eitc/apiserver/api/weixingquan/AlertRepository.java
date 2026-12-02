package com.eitc.apiserver.api.weixingquan;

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
 * SQL for WPWB_WXAL（警報）. Same shape as {@code kuanmao.ContainerRepository}.
 */
public final class AlertRepository {

    private static final String COLUMNS =
            "WXAL_NO, WXAL_DEVICE_ID, WXAL_TYPE, WXAL_MESSAGE, WXAL_OCCURRED_AT,"
            + " WXAL_RESOLVED, WXAL_CREATED_AT, WXAL_UPDATED_AT";
    private static final String SELECT_ALL =
            "SELECT " + COLUMNS + " FROM WPWB_WXAL ORDER BY WXAL_NO";
    private static final String SELECT_ONE =
            "SELECT " + COLUMNS + " FROM WPWB_WXAL WHERE WXAL_NO = ?";
    private static final String INSERT =
            "INSERT INTO WPWB_WXAL (WXAL_NO, WXAL_DEVICE_ID, WXAL_TYPE, WXAL_MESSAGE, WXAL_OCCURRED_AT, WXAL_RESOLVED)"
            + " VALUES (?, ?, ?, ?, ?, ?)";
    private static final String UPDATE =
            "UPDATE WPWB_WXAL SET WXAL_DEVICE_ID = ?, WXAL_TYPE = ?, WXAL_MESSAGE = ?, WXAL_OCCURRED_AT = ?, WXAL_RESOLVED = ?, WXAL_UPDATED_AT = ?"
            + " WHERE WXAL_NO = ?";
    private static final String DELETE =
            "DELETE FROM WPWB_WXAL WHERE WXAL_NO = ?";

    private final ConnectionProvider connections;

    public AlertRepository(ConnectionProvider connections) {
        this.connections = connections;
    }

    public List<Alert> findAll() throws SQLException {
        List<Alert> rows = new ArrayList<>();
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_ALL);
                ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                rows.add(toAlert(resultSet));
            }
        }
        return rows;
    }

    public Optional<Alert> find(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_ONE)) {
            statement.setString(1, no);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(toAlert(resultSet)) : Optional.empty();
            }
        }
    }

    public void insert(Alert alert) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(INSERT)) {
            statement.setString(1, alert.no());
            statement.setString(2, alert.deviceId());
            statement.setString(3, alert.type());
            statement.setString(4, alert.message());
            statement.setString(5, DbDates.toDb(alert.occurredAt()));
            statement.setString(6, alert.resolved());
            statement.executeUpdate();
        }
    }

    /** @return rows updated: 0 when {@code no} does not exist */
    public int update(Alert alert) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(UPDATE)) {
            statement.setString(1, alert.deviceId());
            statement.setString(2, alert.type());
            statement.setString(3, alert.message());
            statement.setString(4, DbDates.toDb(alert.occurredAt()));
            statement.setString(5, alert.resolved());
            statement.setString(6, DbDates.now());
            statement.setString(7, alert.no());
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

    private static Alert toAlert(ResultSet resultSet) throws SQLException {
        return new Alert(
                resultSet.getString("WXAL_NO"),
                resultSet.getString("WXAL_DEVICE_ID"),
                resultSet.getString("WXAL_TYPE"),
                resultSet.getString("WXAL_MESSAGE"),
                DbDates.dateTime(resultSet, "WXAL_OCCURRED_AT"),
                resultSet.getString("WXAL_RESOLVED"),
                DbDates.dateTime(resultSet, "WXAL_CREATED_AT"),
                DbDates.dateTime(resultSet, "WXAL_UPDATED_AT"));
    }
}
