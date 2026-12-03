package com.eitc.apiserver.core;

import java.util.List;
import java.util.function.BiConsumer;

/**
 * Required-field checks for data a handler got from {@link ApiRequest#body(Class)}, where
 * Gson leaves a missing field {@code null} instead of failing. A failed check throws
 * {@link IllegalArgumentException} (→ 400 "缺少欄位：bills[0].no").
 *
 * <pre>{@code
 * Manifest manifest = request.body(Manifest.class);
 * Validate.require(manifest.no(), "no");
 * Validate.each(manifest.bills(), "bills", (bill, path) -> {
 *     Validate.require(bill.no(), path + ".no");
 *     Validate.each(bill.items(), path + ".items",
 *             (item, itemPath) -> Validate.require(item.qty(), itemPath + ".qty"));
 * });
 * }</pre>
 *
 * Lengths and allowed values stay with the table constraints, as for form parameters.
 */
public final class Validate {

    private Validate() {
    }

    /**
     * {@code value} itself; 400 "缺少欄位：{field}" when it is {@code null} or a blank string.
     * Use boxed types ({@code Integer}, not {@code int}) in body records, or a missing
     * number silently becomes 0.
     */
    public static <T> T require(T value, String field) {
        if (value == null || value instanceof String text && text.isBlank()) {
            throw new IllegalArgumentException("缺少欄位：" + field);
        }
        return value;
    }

    /** {@code list} itself; 400 when it is {@code null} or empty. */
    public static <T> List<T> requireNonEmpty(List<T> list, String field) {
        if (list == null || list.isEmpty()) {
            throw new IllegalArgumentException("缺少欄位：" + field + "（至少一筆）");
        }
        return list;
    }

    /**
     * Runs {@code check} on each element with its path, e.g. {@code "bills[0]"}. A
     * {@code null} list counts as empty; a {@code null} element fails as missing.
     */
    public static <T> void each(List<T> list, String field, BiConsumer<T, String> check) {
        if (list == null) {
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            String path = field + "[" + i + "]";
            check.accept(require(list.get(i), path), path);
        }
    }
}
