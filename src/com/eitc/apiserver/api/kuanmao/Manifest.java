package com.eitc.apiserver.api.kuanmao;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 艙單 with its 提單 and 貨物明細: three nested levels from WPWB_KMMF → WPWB_KMBL → WPWB_KMIT.
 * Template for nested responses: one top-level record, child records nested inside it,
 * each list never {@code null} (empty when there are no rows).
 *
 * <pre>{@code
 * {
 *   "no": "MF2026120001", "vessel": "長範輪 EVER ACE", ..., "arrivalDate": "2026-12-05",
 *   "bills": [
 *     { "no": "EGLV140000001", "shipper": "...", "weightKg": 12500.5, "issueDate": "2026-11-20",
 *       "items": [ { "seq": 1, "description": "液晶顯示器", "qty": 500, ... } ] }
 *   ]
 * }
 * }</pre>
 *
 * @param status D = 草稿, S = 已申報
 * @param bills  提單; empty for a manifest without any
 */
public record Manifest(
        String no,
        String vessel,
        String voyage,
        String port,
        LocalDate arrivalDate,
        String status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        List<Bill> bills) {

    /** 提單 (WPWB_KMBL). */
    public record Bill(
            String no,
            String shipper,
            String consignee,
            BigDecimal weightKg,
            LocalDate issueDate,
            List<Item> items) {
    }

    /** 貨物明細 (WPWB_KMIT). */
    public record Item(
            int seq,
            String description,
            String hsCode,
            int qty,
            String unit,
            BigDecimal amount) {
    }
}
