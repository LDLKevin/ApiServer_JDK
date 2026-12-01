package com.eitc.apiserver.core.config;

import java.nio.file.Path;

/**
 * Validated {@code LOG_*} settings from {@code .env}.
 *
 * @param directory      absolute log root ({@code LOG_DIR}, relative to the working directory)
 * @param level          root level, e.g. {@code INFO}
 * @param maxFileSize    roll within a day past this size, e.g. {@code 10MB}
 * @param maxHistoryDays days of archives to keep
 * @param totalSizeCap   cap per log file family (each route and server.log), e.g. {@code 200MB}
 */
public record LogSettings(Path directory, String level, String maxFileSize,
        int maxHistoryDays, String totalSizeCap) {
}
