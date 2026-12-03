package com.eitc.apiserver.api.eitcweb.v1;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.eitc.apiserver.core.ApiHandler;
import com.eitc.apiserver.core.ApiRequest;
import com.eitc.apiserver.core.ApiResult;
import com.eitc.apiserver.core.db.ConnectionProvider;

public final class FinancialHandler implements ApiHandler {

    public record File(
            String FILE_DESC,
            String FILE_NAME,
            String FILE_FOLDER_NAME) {
    }

    private final ConnectionProvider connections;

    public FinancialHandler(ConnectionProvider connections) {
        this.connections = connections;
    }

    @Override
    public Set<String> methods() {
        return Set.of("GET");
    }

    @Override
    public ApiResult<?> handle(ApiRequest request) throws SQLException {
        return ApiResult.success(findByYear(request.requireText("lang")));
    }

    // ---- SQL ----

    /** @return 年度（FILE_TITLE）→ 該年度的檔案，年度由新到舊 */
    private Map<String, List<File>> findByYear(String lang) throws SQLException {
        Map<String, List<File>> years = new LinkedHashMap<>();
        try (Connection connection = connections.openConnection();
                PreparedStatement statement = connection.prepareStatement(
                        """
                        SELECT A.FILE_TITLE,
                               A.FILE_DESC,
                               A.FILE_NAME,
                               B.TABL_VALUE
                          FROM WPWBFILE A
                          JOIN WPWBTABL B
                            ON B.TABL_TYPE = A.FILE_TYPE
                           AND B.TABL_KIND = A.FILE_KIND
                           AND B.TABL_CODE = A.FILE_CODE
                         WHERE A.FILE_GROUP    = 'WBM08'
                           AND A.FILE_TYPE     = '06'
                           AND A.FILE_KIND     = 'A05'
                           AND A.FILE_CODE     = '001'
                           AND A.FILE_LANGUAGE = ?
                         ORDER BY TO_NUMBER(A.FILE_TITLE) DESC, A.FILE_PRINT_SEQ
                        """)) {
            statement.setString(1, lang);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    years.computeIfAbsent(resultSet.getString("FILE_TITLE"), year -> new ArrayList<>())
                            .add(new File(
                                    resultSet.getString("FILE_DESC"),
                                    resultSet.getString("FILE_NAME"),
                                    resultSet.getString("TABL_VALUE")));
                }
            }
        }
        return years;
    }
}
