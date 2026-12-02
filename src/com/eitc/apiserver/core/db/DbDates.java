package com.eitc.apiserver.core.db;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;

/**
 * Company tables store dates as {@code VARCHAR2}; this converts them for repositories.
 *
 * <ul>
 * <li>{@code *_DATE VARCHAR2(8)}: {@code YYYYMMDD} ↔ {@link LocalDate}</li>
 * <li>{@code *_AT VARCHAR2(19)}: {@code YYYY/MM/DD HH24:MI:SS} ↔ {@link LocalDateTime}</li>
 * </ul>
 *
 * Reading: {@code NULL} or blank becomes {@code null}. A malformed value throws
 * {@link IllegalStateException} naming the column and value, which the server turns into
 * a 500 and logs, so bad data is noticed instead of silently becoming {@code null}.
 */
public final class DbDates {

    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("uuuu/MM/dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);

    private DbDates() {
    }

    /** Reads a {@code YYYYMMDD} column. */
    public static LocalDate date(ResultSet resultSet, String column) throws SQLException {
        String text = text(resultSet, column);
        if (text == null) {
            return null;
        }
        try {
            return LocalDate.parse(text, DATE);
        } catch (DateTimeParseException exception) {
            throw malformed(column, text, "YYYYMMDD", exception);
        }
    }

    /** Reads a {@code YYYY/MM/DD HH24:MI:SS} column. */
    public static LocalDateTime dateTime(ResultSet resultSet, String column) throws SQLException {
        String text = text(resultSet, column);
        if (text == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(text, DATE_TIME);
        } catch (DateTimeParseException exception) {
            throw malformed(column, text, "YYYY/MM/DD HH24:MI:SS", exception);
        }
    }

    /** {@code YYYYMMDD}, or {@code null}; bind with {@code setString}. */
    public static String toDb(LocalDate date) {
        return date == null ? null : DATE.format(date);
    }

    /** {@code YYYY/MM/DD HH24:MI:SS} (fractions dropped), or {@code null}; bind with {@code setString}. */
    public static String toDb(LocalDateTime dateTime) {
        return dateTime == null ? null : DATE_TIME.format(dateTime.truncatedTo(ChronoUnit.SECONDS));
    }

    /** The current time as {@code YYYY/MM/DD HH24:MI:SS}, for {@code *_UPDATED_AT}. */
    public static String now() {
        return toDb(LocalDateTime.now());
    }

    private static String text(ResultSet resultSet, String column) throws SQLException {
        String value = resultSet.getString(column);
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    private static IllegalStateException malformed(String column, String value, String pattern,
            DateTimeParseException cause) {
        return new IllegalStateException("Malformed date in column " + column + ": '" + value
                + "' (expected " + pattern + ")", cause);
    }
}
