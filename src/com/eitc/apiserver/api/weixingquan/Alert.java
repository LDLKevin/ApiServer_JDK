package com.eitc.apiserver.api.weixingquan;

import java.time.LocalDateTime;

/**
 * One row of WPWB_WXAL（警報）.
 *
 * @param no 警報編號
 * @param deviceId 裝置序號；必須是已存在的裝置
 * @param type LOWBAT / GEOFENCE / SOS
 * @param message 說明
 * @param occurredAt 發生時間
 * @param resolved Y=已處理、N=未處理
 * @param createdAt set by the DB; {@code null} in a record built from request parameters
 */
public record Alert(
        String no,
        String deviceId,
        String type,
        String message,
        LocalDateTime occurredAt,
        String resolved,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
