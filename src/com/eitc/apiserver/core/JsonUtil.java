package com.eitc.apiserver.core;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

/**
 * The one Gson instance that turns an {@link ApiResult} into the response body.
 *
 * <ul>
 * <li>{@code null} is written, never omitted, so every response has the same fields.</li>
 * <li>{@code LocalDate} → {@code "2026-12-01"}, {@code LocalDateTime} →
 * {@code "2026-12-01T08:30:00"}, {@code LocalTime} → {@code "08:30:00"} (ISO-8601).</li>
 * <li>HTML characters are not escaped; the body is JSON, not HTML.</li>
 * </ul>
 */
final class JsonUtil {

    private static final Gson GSON = new GsonBuilder()
            .serializeNulls()
            .disableHtmlEscaping()
            .registerTypeAdapter(LocalDate.class,
                    new IsoAdapter<>(DateTimeFormatter.ISO_LOCAL_DATE, LocalDate::parse))
            .registerTypeAdapter(LocalDateTime.class,
                    new IsoAdapter<>(DateTimeFormatter.ISO_LOCAL_DATE_TIME, LocalDateTime::parse))
            .registerTypeAdapter(LocalTime.class,
                    new IsoAdapter<>(DateTimeFormatter.ISO_LOCAL_TIME, LocalTime::parse))
            .create();

    private JsonUtil() {
    }

    static String toJson(Object value) {
        return GSON.toJson(value);
    }

    private interface Parser<T> {
        T parse(CharSequence text);
    }

    private static final class IsoAdapter<T extends java.time.temporal.TemporalAccessor>
            extends TypeAdapter<T> {

        private final DateTimeFormatter formatter;
        private final Parser<T> parser;

        IsoAdapter(DateTimeFormatter formatter, Parser<T> parser) {
            this.formatter = formatter;
            this.parser = parser;
        }

        @Override
        public void write(JsonWriter out, T value) throws IOException {
            if (value == null) {
                out.nullValue();
            } else {
                out.value(formatter.format(value));
            }
        }

        @Override
        public T read(JsonReader in) throws IOException {
            if (in.peek() == JsonToken.NULL) {
                in.nextNull();
                return null;
            }
            return parser.parse(in.nextString());
        }
    }
}
