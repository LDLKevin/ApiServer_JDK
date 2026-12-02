package com.eitc.apiserver.api.kuanmao;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One row of WPWB_KMDC（報單）.
 *
 * @param no 報單號碼
 * @param type 報單類別，例：G1、G5
 * @param importer 進/出口人
 * @param amount 申報金額
 * @param currency 幣別，例：TWD
 * @param declDate 申報日
 * @param releaseAt 放行時間；未放行為 null
 * @param createdAt set by the DB; {@code null} in a record built from request parameters
 */
public record Declaration(
        String no,
        String type,
        String importer,
        BigDecimal amount,
        String currency,
        LocalDate declDate,
        LocalDateTime releaseAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
