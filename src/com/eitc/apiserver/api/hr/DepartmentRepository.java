package com.eitc.apiserver.api.hr;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.eitc.apiserver.api.hr.Department.Certificate;
import com.eitc.apiserver.api.hr.Department.Contact;
import com.eitc.apiserver.api.hr.Department.Employee;
import com.eitc.apiserver.api.hr.Department.Location;
import com.eitc.apiserver.api.hr.Department.ManagerRef;
import com.eitc.apiserver.api.hr.Department.Skill;
import com.eitc.apiserver.core.db.ConnectionProvider;

/**
 * Reads DEMO_DEPT / DEMO_EMP / DEMO_EMP_SKILL / DEMO_EMP_CERT into nested
 * {@link Department} records. Template for nested responses.
 *
 * <p>One query per table, all on one connection, each filtered by the same
 * {@code deptNo} (or none). Child rows are grouped by their parent key in a map, then
 * the records are built bottom-up. A single four-table JOIN is avoided on purpose:
 * skills × certificates would multiply rows and need de-duplication.
 */
public final class DepartmentRepository {

    /** Every query ends with this filter; bind {@code deptNo} twice ({@code null} = all). */
    private static final String DEPT_FILTER = " (? IS NULL OR %s = ?) ";

    private static final String SELECT_DEPARTMENTS =
            "SELECT d.DEPT_NO, d.DEPT_NAME, d.BUILDING, d.FLOOR_NO,"
            + " d.MANAGER_EMP_NO, m.EMP_NAME AS MANAGER_NAME"
            + " FROM DEMO_DEPT d"
            + " LEFT JOIN DEMO_EMP m ON m.EMP_NO = d.MANAGER_EMP_NO"
            + " WHERE" + String.format(DEPT_FILTER, "d.DEPT_NO")
            + " ORDER BY d.DEPT_NO";

    private static final String SELECT_EMPLOYEES =
            "SELECT e.EMP_NO, e.DEPT_NO, e.EMP_NAME, e.TITLE, e.HIRE_DATE, e.SALARY,"
            + " e.EMAIL, e.PHONE, e.EXT, e.LAST_LOGIN_AT"
            + " FROM DEMO_EMP e"
            + " WHERE" + String.format(DEPT_FILTER, "e.DEPT_NO")
            + " ORDER BY e.EMP_NO";

    private static final String SELECT_SKILLS =
            "SELECT s.EMP_NO, s.SKILL_NAME, s.SKILL_LEVEL"
            + " FROM DEMO_EMP_SKILL s"
            + " JOIN DEMO_EMP e ON e.EMP_NO = s.EMP_NO"
            + " WHERE" + String.format(DEPT_FILTER, "e.DEPT_NO")
            + " ORDER BY s.EMP_NO, s.SKILL_LEVEL DESC, s.SKILL_NAME";

    private static final String SELECT_CERTIFICATES =
            "SELECT c.EMP_NO, c.CERT_NAME, c.ISSUED_ON, c.EXPIRES_ON"
            + " FROM DEMO_EMP_CERT c"
            + " JOIN DEMO_EMP e ON e.EMP_NO = c.EMP_NO"
            + " WHERE" + String.format(DEPT_FILTER, "e.DEPT_NO")
            + " ORDER BY c.EMP_NO, c.ISSUED_ON";

    private final ConnectionProvider connections;

    public DepartmentRepository(ConnectionProvider connections) {
        this.connections = connections;
    }

    public List<Department> findAll() throws SQLException {
        return load(null);
    }

    public Optional<Department> findByDeptNo(String deptNo) throws SQLException {
        List<Department> departments = load(deptNo);
        return departments.isEmpty() ? Optional.empty() : Optional.of(departments.get(0));
    }

    /** {@code deptNo} {@code null} loads every department. */
    private List<Department> load(String deptNo) throws SQLException {
        try (Connection connection = connections.openConnection()) {
            // Bottom-up: leaves first, because a record cannot be changed after it is built.
            Map<String, List<Skill>> skillsByEmp = queryGrouped(
                    connection, SELECT_SKILLS, deptNo, "EMP_NO", DepartmentRepository::toSkill);
            Map<String, List<Certificate>> certificatesByEmp = queryGrouped(
                    connection, SELECT_CERTIFICATES, deptNo, "EMP_NO",
                    DepartmentRepository::toCertificate);
            Map<String, List<Employee>> employeesByDept = queryGrouped(
                    connection, SELECT_EMPLOYEES, deptNo, "DEPT_NO",
                    rs -> toEmployee(rs, skillsByEmp, certificatesByEmp));

            List<Department> departments = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(SELECT_DEPARTMENTS)) {
                bindDeptFilter(statement, deptNo);
                try (ResultSet rs = statement.executeQuery()) {
                    while (rs.next()) {
                        departments.add(toDepartment(rs, employeesByDept));
                    }
                }
            }
            return departments;
        }
    }

    private static Department toDepartment(
            ResultSet rs, Map<String, List<Employee>> employeesByDept) throws SQLException {
        String deptNo = rs.getString("DEPT_NO");
        List<Employee> employees = employeesByDept.getOrDefault(deptNo, List.of());

        String managerEmpNo = rs.getString("MANAGER_EMP_NO");
        ManagerRef manager = managerEmpNo == null
                ? null
                : new ManagerRef(managerEmpNo, rs.getString("MANAGER_NAME"));

        return new Department(
                deptNo,
                rs.getString("DEPT_NAME"),
                new Location(rs.getString("BUILDING"), rs.getObject("FLOOR_NO", Integer.class)),
                manager,
                employees.size(),
                employees);
    }

    private static Employee toEmployee(
            ResultSet rs,
            Map<String, List<Skill>> skillsByEmp,
            Map<String, List<Certificate>> certificatesByEmp) throws SQLException {
        String empNo = rs.getString("EMP_NO");
        return new Employee(
                empNo,
                rs.getString("EMP_NAME"),
                rs.getString("TITLE"),
                rs.getObject("HIRE_DATE", LocalDate.class),
                rs.getBigDecimal("SALARY"),
                rs.getString("EMAIL"),
                rs.getObject("LAST_LOGIN_AT", LocalDateTime.class),
                new Contact(rs.getString("PHONE"), rs.getString("EXT")),
                skillsByEmp.getOrDefault(empNo, List.of()),
                certificatesByEmp.getOrDefault(empNo, List.of()));
    }

    private static Skill toSkill(ResultSet rs) throws SQLException {
        return new Skill(rs.getString("SKILL_NAME"), rs.getInt("SKILL_LEVEL"));
    }

    private static Certificate toCertificate(ResultSet rs) throws SQLException {
        return new Certificate(
                rs.getString("CERT_NAME"),
                rs.getObject("ISSUED_ON", LocalDate.class),
                rs.getObject("EXPIRES_ON", LocalDate.class));
    }

    /** Runs {@code sql} and groups the mapped rows by {@code keyColumn}, keeping row order. */
    private static <T> Map<String, List<T>> queryGrouped(
            Connection connection, String sql, String deptNo, String keyColumn,
            RowMapper<T> mapper) throws SQLException {
        Map<String, List<T>> grouped = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bindDeptFilter(statement, deptNo);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    grouped.computeIfAbsent(rs.getString(keyColumn), key -> new ArrayList<>())
                            .add(mapper.map(rs));
                }
            }
        }
        return grouped;
    }

    private static void bindDeptFilter(PreparedStatement statement, String deptNo)
            throws SQLException {
        statement.setString(1, deptNo);
        statement.setString(2, deptNo);
    }

    @FunctionalInterface
    private interface RowMapper<T> {
        T map(ResultSet rs) throws SQLException;
    }
}
