package com.eitc.apiserver.api.hr;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Response data of {@code /api/hr/department}. Template for nested JSON: one record per
 * JSON object, nested records for the parts that only this API uses.
 *
 * <ul>
 * <li>A {@code List<...>} component becomes a JSON array (one-to-many, from a child table).</li>
 * <li>A record component becomes a JSON object; it may come from the same row
 * ({@link Location}, {@link Contact}) or a join ({@link ManagerRef}).</li>
 * <li>Records are immutable, so the repository builds them bottom-up:
 * skills and certificates first, then employees, then departments.</li>
 * </ul>
 */
public record Department(
        String deptNo,
        String deptName,
        Location location,
        ManagerRef manager,
        int headcount,
        List<Employee> employees) {

    /** {@code floor} is {@code Integer} because FLOOR_NO may be NULL. */
    public record Location(String building, Integer floor) {
    }

    /** {@code null} when the department has no manager. */
    public record ManagerRef(String empNo, String name) {
    }

    public record Employee(
            String empNo,
            String name,
            String title,
            LocalDate hireDate,
            BigDecimal salary,
            String email,
            LocalDateTime lastLoginAt,
            Contact contact,
            List<Skill> skills,
            List<Certificate> certificates) {
    }

    public record Contact(String phone, String ext) {
    }

    /** {@code level} is 1–5. */
    public record Skill(String name, int level) {
    }

    /** {@code expiresOn} is {@code null} for a certificate that never expires. */
    public record Certificate(String name, LocalDate issuedOn, LocalDate expiresOn) {
    }
}
