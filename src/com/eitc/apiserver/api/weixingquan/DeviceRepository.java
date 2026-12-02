package com.eitc.apiserver.api.weixingquan;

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
 * SQL for WPWB_WXDV（裝置）. Same shape as {@code kuanmao.ContainerRepository}.
 */
public final class DeviceRepository {

    private static final String COLUMNS =
            "WXDV_ID, WXDV_NAME, WXDV_OWNER, WXDV_BATTERY, WXDV_ACTIVATED_DATE,"
            + " WXDV_STATUS, WXDV_CREATED_AT, WXDV_UPDATED_AT";
    private static final String SELECT_ALL =
            "SELECT " + COLUMNS + " FROM WPWB_WXDV ORDER BY WXDV_ID";
    private static final String SELECT_ONE =
            "SELECT " + COLUMNS + " FROM WPWB_WXDV WHERE WXDV_ID = ?";
    private static final String INSERT =
            "INSERT INTO WPWB_WXDV (WXDV_ID, WXDV_NAME, WXDV_OWNER, WXDV_BATTERY, WXDV_ACTIVATED_DATE, WXDV_STATUS)"
            + " VALUES (?, ?, ?, ?, ?, ?)";
    private static final String UPDATE =
            "UPDATE WPWB_WXDV SET WXDV_NAME = ?, WXDV_OWNER = ?, WXDV_BATTERY = ?, WXDV_ACTIVATED_DATE = ?, WXDV_STATUS = ?, WXDV_UPDATED_AT = ?"
            + " WHERE WXDV_ID = ?";
    private static final String DELETE =
            "DELETE FROM WPWB_WXDV WHERE WXDV_ID = ?";

    private final ConnectionProvider connections;

    public DeviceRepository(ConnectionProvider connections) {
        this.connections = connections;
    }

    public List<Device> findAll() throws SQLException {
        List<Device> rows = new ArrayList<>();
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_ALL);
                ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                rows.add(toDevice(resultSet));
            }
        }
        return rows;
    }

    public Optional<Device> find(String id) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_ONE)) {
            statement.setString(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(toDevice(resultSet)) : Optional.empty();
            }
        }
    }

    public void insert(Device device) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(INSERT)) {
            statement.setString(1, device.id());
            statement.setString(2, device.name());
            statement.setString(3, device.owner());
            statement.setObject(4, device.battery(), Types.INTEGER);
            statement.setString(5, DbDates.toDb(device.activatedDate()));
            statement.setString(6, device.status());
            statement.executeUpdate();
        }
    }

    /** @return rows updated: 0 when {@code id} does not exist */
    public int update(Device device) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(UPDATE)) {
            statement.setString(1, device.name());
            statement.setString(2, device.owner());
            statement.setObject(3, device.battery(), Types.INTEGER);
            statement.setString(4, DbDates.toDb(device.activatedDate()));
            statement.setString(5, device.status());
            statement.setString(6, DbDates.now());
            statement.setString(7, device.id());
            return statement.executeUpdate();
        }
    }

    /** @return rows deleted: 0 when {@code id} does not exist */
    public int delete(String id) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(DELETE)) {
            statement.setString(1, id);
            return statement.executeUpdate();
        }
    }

    private static Device toDevice(ResultSet resultSet) throws SQLException {
        return new Device(
                resultSet.getString("WXDV_ID"),
                resultSet.getString("WXDV_NAME"),
                resultSet.getString("WXDV_OWNER"),
                intOrNull(resultSet.getBigDecimal("WXDV_BATTERY")),
                DbDates.date(resultSet, "WXDV_ACTIVATED_DATE"),
                resultSet.getString("WXDV_STATUS"),
                DbDates.dateTime(resultSet, "WXDV_CREATED_AT"),
                DbDates.dateTime(resultSet, "WXDV_UPDATED_AT"));
    }

    private static Integer intOrNull(BigDecimal value) {
        return value == null ? null : value.intValueExact();
    }
}
