package com.eitc.apiserver.api.kuanmao;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One row of WPWB_KMCT (貨櫃). Template for response data: a {@code record} whose
 * component names become the JSON field names. Dates are {@code LocalDate} /
 * {@code LocalDateTime}, written as ISO-8601; the DB's VARCHAR2 formats stay in the repository.
 *
 * @param status    E = 空櫃, F = 重櫃
 * @param createdAt set by the DB; {@code null} in a record built from request parameters
 */
public record Container(
        String no,
        String size,
        String owner,
        BigDecimal tareKg,
        String status,
        LocalDate mfgDate,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
