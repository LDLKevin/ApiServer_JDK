package com.eitc.apiserver.api.weixingquan;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One row of WPWB_WXDV（裝置）.
 *
 * @param id 裝置序號（IMEI）
 * @param name 配戴的犬隻名稱
 * @param owner 飼主
 * @param battery 電量 0–100
 * @param activatedDate 啟用日
 * @param status A=使用中、D=停用
 * @param createdAt set by the DB; {@code null} in a record built from request parameters
 */
public record Device(
        String id,
        String name,
        String owner,
        Integer battery,
        LocalDate activatedDate,
        String status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
