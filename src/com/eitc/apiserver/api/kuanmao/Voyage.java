package com.eitc.apiserver.api.kuanmao;

import java.time.LocalDateTime;

/**
 * One row of WPWB_KMVY（船舶航次）.
 *
 * @param no 航次代碼
 * @param vessel 船名
 * @param port 港口代碼（UN/LOCODE）
 * @param etaAt 預計到港
 * @param etdAt 預計離港
 * @param teu 裝載量（TEU）
 * @param createdAt set by the DB; {@code null} in a record built from request parameters
 */
public record Voyage(
        String no,
        String vessel,
        String port,
        LocalDateTime etaAt,
        LocalDateTime etdAt,
        Integer teu,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
