package com.eitc.apiserver.core.db;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Opens connections to one named database. Repositories receive one of these
 * from {@link Databases} and open a connection per operation:
 *
 * <pre>{@code
 * try (Connection connection = connections.openConnection();
 *         PreparedStatement statement = connection.prepareStatement(SQL)) {
 *     ...
 * }
 * }</pre>
 */
public interface ConnectionProvider {

    /** The connection name, e.g. {@code "DEFAULT"}. */
    String name();

    /** Opens a new connection; the caller must close it. */
    Connection openConnection() throws SQLException;
}
