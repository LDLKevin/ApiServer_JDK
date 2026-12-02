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
 * SQL for WPWB_KMCT. Template for new repositories:
 * <ul>
 * <li>All SQL lives here, through {@link PreparedStatement}, with try-with-resources and
 * one connection per operation.</li>
 * <li>Rows become records here, so handlers never see a {@link ResultSet}.</li>
 * <li>VARCHAR2 date columns go through {@link DbDates}.</li>
 * <li>{@code *_UPDATED_AT} is set here on update; {@code *_CREATED_AT} by the DB default.</li>
 * </ul>
 */
public final class ContainerRepository {

    private static final String COLUMNS =
            "KMCT_NO, KMCT_SIZE, KMCT_OWNER, KMCT_TARE_KG, KMCT_STATUS, KMCT_MFG_DATE,"
            + " KMCT_CREATED_AT, KMCT_UPDATED_AT";
    private static final String INSERT =
            "INSERT INTO WPWB_KMCT (KMCT_NO, KMCT_SIZE, KMCT_OWNER, KMCT_TARE_KG, KMCT_STATUS,"
            + " KMCT_MFG_DATE) VALUES (?, ?, ?, ?, ?, ?)";
    private static final String UPDATE =
            "UPDATE WPWB_KMCT SET KMCT_SIZE = ?, KMCT_OWNER = ?, KMCT_TARE_KG = ?, KMCT_STATUS = ?,"
            + " KMCT_MFG_DATE = ?, KMCT_UPDATED_AT = ? WHERE KMCT_NO = ?";
    private static final String DELETE =
            "DELETE FROM WPWB_KMCT WHERE KMCT_NO = ?";

    private final ConnectionProvider connections;

    public ContainerRepository(ConnectionProvider connections) {
        this.connections = connections;
    }

    public List<Container> findAll() throws SQLException {
        List<Container> rows = new ArrayList<>();
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                		"""
                		SELECT KMCT_NO, 
						       KMCT_SIZE, 
							   KMCT_OWNER, 
							   KMCT_TARE_KG, 
							   KMCT_STATUS, 
							   KMCT_MFG_DATE,
							   KMCT_CREATED_AT, 
							   KMCT_UPDATED_AT
						  FROM WPWB_KMCT 
						ORDER BY KMCT_NO
                		""");
                ResultSet resultSet = statement.executeQuery()) {
        	
            while (resultSet.next()) {
                rows.add(toContainer(resultSet));
            }
        }
        return rows;
    }

    public Optional<Container> find(String no) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                		"""
                		SELECT KMCT_NO, 
						       KMCT_SIZE, 
							   KMCT_OWNER, 
							   KMCT_TARE_KG, 
							   KMCT_STATUS, 
							   KMCT_MFG_DATE,
							   KMCT_CREATED_AT, 
							   KMCT_UPDATED_AT
						  FROM WPWB_KMCT 
						 WHERE KMCT_NO = ?
                		""")) {
        	
            statement.setString(1, no);
            
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? Optional.of(toContainer(resultSet)) : Optional.empty();
            }
        }
    }

    /** A duplicate {@code no} becomes 409 in the framework. */
    public void insert(Container container) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(INSERT)) {
            statement.setString(1, container.no());
            statement.setString(2, container.size());
            statement.setString(3, container.owner());
            statement.setBigDecimal(4, container.tareKg());
            statement.setString(5, container.status());
            statement.setString(6, DbDates.toDb(container.mfgDate()));
            statement.executeUpdate();
        }
    }

    /** @return rows updated: 0 when {@code no} does not exist */
    public int update(Container container) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(UPDATE)) {
            statement.setString(1, container.size());
            statement.setString(2, container.owner());
            statement.setBigDecimal(3, container.tareKg());
            statement.setString(4, container.status());
            statement.setString(5, DbDates.toDb(container.mfgDate()));
            statement.setString(6, DbDates.now());
            statement.setString(7, container.no());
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

    private static Container toContainer(ResultSet resultSet) throws SQLException {
        return new Container(
                resultSet.getString("KMCT_NO"),
                resultSet.getString("KMCT_SIZE"),
                resultSet.getString("KMCT_OWNER"),
                resultSet.getBigDecimal("KMCT_TARE_KG"),
                resultSet.getString("KMCT_STATUS"),
                DbDates.date(resultSet, "KMCT_MFG_DATE"),
                DbDates.dateTime(resultSet, "KMCT_CREATED_AT"),
                DbDates.dateTime(resultSet, "KMCT_UPDATED_AT"));
    }
}
