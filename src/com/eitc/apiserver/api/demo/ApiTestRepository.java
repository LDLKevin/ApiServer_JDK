package com.eitc.apiserver.api.demo;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.eitc.apiserver.core.db.ConnectionProvider;

/**
 * SQL for WPS1.API_TEST. Template for new repositories: all SQL lives here,
 * always through {@link PreparedStatement}, with try-with-resources, and rows are
 * mapped to records ({@link ApiTest}) here, so handlers never see a {@link ResultSet}.
 */
public final class ApiTestRepository {

    private static final String SELECT_ALL =
            "SELECT NAME FROM WPS1.API_TEST ORDER BY NAME";
    private static final String SELECT_BY_NAME =
            "SELECT NAME FROM WPS1.API_TEST WHERE NAME = ?";
    private static final String INSERT =
            "INSERT INTO WPS1.API_TEST (NAME) VALUES (?)";
    private static final String UPDATE =
            "UPDATE WPS1.API_TEST SET NAME = ? WHERE NAME = ?";
    private static final String DELETE =
            "DELETE FROM WPS1.API_TEST WHERE NAME = ?";
    private static final String BYTE_LENGTH =
            "SELECT LENGTHB(?) FROM DUAL";

    private final ConnectionProvider connections;

    public ApiTestRepository(ConnectionProvider connections) {
        this.connections = connections;
    }

    public List<ApiTest> findAll() throws SQLException {
        List<ApiTest> rows = new ArrayList<>();

        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_ALL);
                ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                rows.add(toApiTest(resultSet));
            }
        }
        return rows;
    }

    public Optional<ApiTest> findByName(String name) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(SELECT_BY_NAME)) {
            statement.setString(1, name);

            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next()
                        ? Optional.of(toApiTest(resultSet))
                        : Optional.empty();
            }
        }
    }

    public void insert(String name) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(INSERT)) {
            statement.setString(1, name);
            statement.executeUpdate();
        }
    }

    public int update(String oldName, String newName) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(UPDATE)) {
            statement.setString(1, newName);
            statement.setString(2, oldName);
            return statement.executeUpdate();
        }
    }

    public int delete(String name) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(DELETE)) {
            statement.setString(1, name);
            return statement.executeUpdate();
        }
    }

    private static ApiTest toApiTest(ResultSet resultSet) throws SQLException {
        return new ApiTest(resultSet.getString("NAME"));
    }

    /** Length of {@code value} in bytes under the database character set. */
    public int byteLength(String value) throws SQLException {
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(BYTE_LENGTH)) {
            statement.setString(1, value);

            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return resultSet.getInt(1);
            }
        }
    }
}
