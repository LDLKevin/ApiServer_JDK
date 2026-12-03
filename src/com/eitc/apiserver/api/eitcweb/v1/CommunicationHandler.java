package com.eitc.apiserver.api.eitcweb.v1;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.eitc.apiserver.core.ApiHandler;
import com.eitc.apiserver.core.ApiRequest;
import com.eitc.apiserver.core.ApiResult;
import com.eitc.apiserver.core.db.ConnectionProvider;

public final class CommunicationHandler implements ApiHandler {


    public record Communication(
            List<File> AUDIT_ARRAY,
            List<File> DIRECTOR_ARRAY) {

        public record File(
                String FILE_DESC,
                String FILE_NAME,
                String FILE_FOLDER_NAME) {
        }
    }

    private final ConnectionProvider connections;

    public CommunicationHandler(ConnectionProvider connections) {
        this.connections = connections;
    }

    @Override
    public Set<String> methods() {
        return Set.of("GET");
    }

    @Override
    public ApiResult<?> handle(ApiRequest request) throws SQLException {
        String lang = request.requireText("lang");
        return ApiResult.success(new Communication(
                findFiles("002", lang),
                findFiles("003", lang)));
    }

    // ---- SQL ----
    private List<Communication.File> findFiles(String code, String lang) throws SQLException {
        List<Communication.File> rows = new ArrayList<>();
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT A.FILE_DESC,
                               A.FILE_NAME,
                               B.TABL_VALUE
                          FROM WPWBFILE A
                          JOIN WPWBTABL B
                            ON B.TABL_TYPE = A.FILE_TYPE
                           AND B.TABL_KIND = A.FILE_KIND
                           AND B.TABL_CODE = A.FILE_CODE
                         WHERE A.FILE_GROUP    = 'WBM07'
                           AND A.FILE_TYPE     = '06'
                           AND A.FILE_KIND     = 'A02'
                           AND A.FILE_CODE     = ?
                           AND A.FILE_LANGUAGE = ?
                         ORDER BY A.FILE_SQNO DESC
                        """)) {
            statement.setString(1, code);
            statement.setString(2, lang);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    rows.add(new Communication.File(
                            resultSet.getString("FILE_DESC"),
                            resultSet.getString("FILE_NAME"),
                            resultSet.getString("TABL_VALUE")));
                }
            }
        }
        return rows;
    }
}
