package com.eitc.apiserver.api.hr;

import java.sql.SQLException;
import java.util.Optional;
import java.util.Set;

import com.eitc.apiserver.core.ApiHandler;
import com.eitc.apiserver.core.ApiRequest;
import com.eitc.apiserver.core.ApiResult;

/**
 * Departments with their employees, skills and certificates at {@code /api/hr/department}.
 *
 * <ul>
 * <li>GET (no params): every department, {@code data} is an array.</li>
 * <li>GET {@code ?deptNo=D01}: one department, {@code data} is an object; 404 if unknown.</li>
 * </ul>
 */
public final class DepartmentHandler implements ApiHandler {

    private final DepartmentRepository repository;

    public DepartmentHandler(DepartmentRepository repository) {
        this.repository = repository;
    }

    @Override
    public Set<String> methods() {
        return Set.of("GET");
    }

    @Override
    public ApiResult<?> handle(ApiRequest request) throws SQLException {
        if (request.optionalParam("deptNo").isEmpty()) {
            request.ensureOnlyParams();
            return ApiResult.success(repository.findAll());
        }

        request.ensureOnlyParams("deptNo");
        String deptNo = request.requireParam("deptNo").trim();
        if (deptNo.isEmpty()) {
            throw new IllegalArgumentException("deptNo 不可為空");
        }

        Optional<Department> department = repository.findByDeptNo(deptNo);
        if (department.isEmpty()) {
            return ApiResult.error(404, "查無此部門");
        }
        return ApiResult.success(department.get());
    }
}
