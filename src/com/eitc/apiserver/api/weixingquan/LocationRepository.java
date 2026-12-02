package com.eitc.apiserver.api.weixingquan;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.eitc.apiserver.core.db.ConnectionProvider;
import com.eitc.apiserver.core.db.DbDates;

/**
 * SQL for WPWB_WXLC（定位紀錄）. Template for a composite key: every statement binds
 * {@code deviceId} and {@code recordedAt}; the time is bound in the DB's VARCHAR2 format.
 */
public final class LocationRepository {

    private static final String COLUMNS =
            "WXLC_DEVICE_ID, WXLC_RECORDED_AT, WXLC_LAT, WXLC_LNG, WXLC_ACCURACY_M,"
            + " WXLC_CREATED_AT, WXLC_UPDATED_AT";
    private static final String ORDER = " ORDER BY WXLC_DEVICE_ID, WXLC_RECORDED_AT";
    private static final String SELECT_ALL =
            "SELECT " + COLUMNS + " FROM WPWB_WXLC" + ORDER;
    private static final String SELECT_BY_DEVICE =
            "SELECT " + COLUMNS + " FROM WPWB_WXLC WHERE WXLC_DEVICE_ID = ?" + ORDER;
    private static final String SELECT_ONE =
            "SELECT " + COLUMNS + " FROM WPWB_WXLC WHERE WXLC_DEVICE_ID = ? AND WXLC_RECORDED_AT = ?";
    private static final String INSERT =
            "INSERT INTO WPWB_WXLC (WXLC_DEVICE_ID, WXLC_RECORDED_AT, WXLC_LAT, WXLC_LNG,"
            + " WXLC_ACCURACY_M) VALUES (?, ?, ?, ?, ?)";
    private static final String UPDATE =
            "UPDATE WPWB_WXLC SET WXLC_LAT = ?, WXLC_LNG = ?, WXLC_ACCURACY_M = ?, WXLC_UPDATED_AT = ?"
            + " WHERE WXLC_DEVICE_ID = ? AND WXLC_RECORDED_AT = ?";
    private static final String DELETE =
            "DELETE FROM WPWB_WXLC WHERE WXLC_DEVICE_ID = ? AND WXLC_RECORDED_AT = ?";

    private final ConnectionProvider connections;

    public LocationRepository(ConnectionProvider connections) {
        this.connections = connections;
    }

    public List<Location> findAll() throws SQLException {
        return query(SELECT_ALL, null);
    }

    public List<Location> findByDevice(String deviceId) throws SQLException {
        return query(SELECT_BY_DEVICE, deviceId);
    }

    public Optional<Location> find(String deviceId, LocalDateTime recordedAt) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_ONE)) {
            statement.setString(1, deviceId);
            statement.setString(2, DbDates.toDb(recordedAt));
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(toLocation(resultSet)) : Optional.empty();
            }
        }
    }

    /** An unknown {@code deviceId} violates the FK, which the framework turns into 400. */
    public void insert(Location location) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(INSERT)) {
            statement.setString(1, location.deviceId());
            statement.setString(2, DbDates.toDb(location.recordedAt()));
            statement.setBigDecimal(3, location.lat());
            statement.setBigDecimal(4, location.lng());
            statement.setBigDecimal(5, location.accuracyM());
            statement.executeUpdate();
        }
    }

    /** @return rows updated: 0 when the key does not exist */
    public int update(Location location) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(UPDATE)) {
            statement.setBigDecimal(1, location.lat());
            statement.setBigDecimal(2, location.lng());
            statement.setBigDecimal(3, location.accuracyM());
            statement.setString(4, DbDates.now());
            statement.setString(5, location.deviceId());
            statement.setString(6, DbDates.toDb(location.recordedAt()));
            return statement.executeUpdate();
        }
    }

    /** @return rows deleted: 0 when the key does not exist */
    public int delete(String deviceId, LocalDateTime recordedAt) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(DELETE)) {
            statement.setString(1, deviceId);
            statement.setString(2, DbDates.toDb(recordedAt));
            return statement.executeUpdate();
        }
    }

    private List<Location> query(String sql, String deviceId) throws SQLException {
        List<Location> rows = new ArrayList<>();
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            if (deviceId != null) {
                statement.setString(1, deviceId);
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    rows.add(toLocation(resultSet));
                }
            }
        }
        return rows;
    }

    private static Location toLocation(ResultSet resultSet) throws SQLException {
        return new Location(
                resultSet.getString("WXLC_DEVICE_ID"),
                DbDates.dateTime(resultSet, "WXLC_RECORDED_AT"),
                resultSet.getBigDecimal("WXLC_LAT"),
                resultSet.getBigDecimal("WXLC_LNG"),
                resultSet.getBigDecimal("WXLC_ACCURACY_M"),
                DbDates.dateTime(resultSet, "WXLC_CREATED_AT"),
                DbDates.dateTime(resultSet, "WXLC_UPDATED_AT"));
    }
}
