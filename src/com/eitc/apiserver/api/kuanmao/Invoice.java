package com.eitc.apiserver.api.kuanmao;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One row of WPWB_KMIV（發票）.
 *
 * @param no 發票號碼
 * @param buyerId 買方統一編號；個人為 null
 * @param buyer 買方名稱
 * @param amount 未稅金額
 * @param tax 稅額
 * @param invoiceDate 開立日
 * @param status N=正常、V=作廢
 * @param createdAt set by the DB; {@code null} in a record built from request parameters
 */
public record Invoice(
        String no,
        String buyerId,
        String buyer,
        BigDecimal amount,
        BigDecimal tax,
        LocalDate invoiceDate,
        String status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
