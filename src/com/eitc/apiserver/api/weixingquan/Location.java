package com.eitc.apiserver.api.weixingquan;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One row of WPWB_WXLC（定位紀錄）. The key is {@code deviceId + recordedAt}.
 *
 * @param deviceId   裝置序號；必須是已存在的裝置
 * @param recordedAt 定位時間
 * @param lat        緯度
 * @param lng        經度
 * @param accuracyM  誤差半徑（公尺）
 * @param createdAt  set by the DB; {@code null} in a record built from request parameters
 */
public record Location(
        String deviceId,
        LocalDateTime recordedAt,
        BigDecimal lat,
        BigDecimal lng,
        BigDecimal accuracyM,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
