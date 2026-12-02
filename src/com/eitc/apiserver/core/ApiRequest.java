package com.eitc.apiserver.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;

/**
 * A parsed request handed to an {@link ApiHandler}.
 *
 * <p>Where parameters come from depends on the method:
 * <ul>
 * <li>POST, PUT, PATCH: the {@code application/x-www-form-urlencoded} body
 * (max 8 KiB). Any other Content-Type is rejected with 400.</li>
 * <li>Every other method: the URL query string.</li>
 * </ul>
 * Empty or duplicate parameter names are rejected with 400.
 */
public final class ApiRequest {

    private static final int MAX_FORM_SIZE_BYTES = 8 * 1024;
    private static final Set<String> BODY_METHODS = Set.of("POST", "PUT", "PATCH");
    private static final String FORM_CONTENT_TYPE = "application/x-www-form-urlencoded";
    /** {@code yyyy-MM-ddTHH:mm:ss} exactly (ISO_LOCAL_DATE_TIME would also take fractions). */
    private static final DateTimeFormatter DATE_TIME_SECONDS =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss")
                    .withResolverStyle(java.time.format.ResolverStyle.STRICT);

    private final String method;
    private final Route route;
    private final Map<String, String> params;
    private final Headers headers;
    private final String bodyForLog;

    private ApiRequest(String method, Route route, Map<String, String> params,
            Headers headers, String bodyForLog) {
        this.method = method;
        this.route = route;
        this.params = Collections.unmodifiableMap(params);
        this.headers = headers;
        this.bodyForLog = bodyForLog;
    }

    static ApiRequest parse(HttpExchange exchange, Route route, String method)
            throws IOException {
        Headers headers = exchange.getRequestHeaders();

        if (!BODY_METHODS.contains(method)) {
            return new ApiRequest(method, route,
                    parseEncoded(exchange.getRequestURI().getRawQuery()), headers, null);
        }

        String contentType = headers.getFirst("Content-Type");
        if (contentType == null
                || !contentType.toLowerCase(Locale.ROOT).startsWith(FORM_CONTENT_TYPE)) {
            throw new IllegalArgumentException("Content-Type 必須是 " + FORM_CONTENT_TYPE);
        }

        Map<String, String> params = parseEncoded(readLimited(exchange.getRequestBody()));
        return new ApiRequest(method, route, params, headers, maskForLog(params));
    }

    /** Upper-case HTTP method, e.g. {@code "GET"}. */
    public String method() {
        return method;
    }

    /** Request path, e.g. {@code "/api/kuanmao/v1/container"}. */
    public String path() {
        return route.path();
    }

    /** Customer category: first path segment after {@code /api/}, e.g. {@code "kuanmao"}. */
    public String category() {
        return route.category();
    }

    /** Version segment, e.g. {@code "v1"}. */
    public String version() {
        return route.version();
    }

    /** Last path segment, e.g. {@code "container"}. */
    public String service() {
        return route.service();
    }

    /** All parameters, in the order they were sent. */
    public Map<String, String> params() {
        return params;
    }

    /** Returns the parameter or throws (→ 400) when it is absent. May return an empty string. */
    public String requireParam(String name) {
        if (!params.containsKey(name)) {
            throw new IllegalArgumentException("缺少參數：" + name);
        }
        return params.get(name);
    }

    /** Returns the parameter if present. */
    public Optional<String> optionalParam(String name) {
        return Optional.ofNullable(params.get(name));
    }

    /** Trimmed parameter; throws (→ 400) when absent or blank. */
    public String requireText(String name) {
        return optionalText(name).orElseThrow(
                () -> new IllegalArgumentException("缺少參數：" + name));
    }

    /** Trimmed parameter; empty when absent or blank. */
    public Optional<String> optionalText(String name) {
        String value = params.get(name);
        if (value == null || value.trim().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(value.trim());
    }

    /** ISO date {@code yyyy-MM-dd}; throws (→ 400) when absent, blank or malformed. */
    public LocalDate requireDate(String name) {
        return optionalDate(name).orElseThrow(
                () -> new IllegalArgumentException("缺少參數：" + name));
    }

    /** ISO date {@code yyyy-MM-dd}; empty when absent or blank, 400 when malformed. */
    public Optional<LocalDate> optionalDate(String name) {
        return optionalText(name).map(text -> parse(name, text, "yyyy-MM-dd",
                () -> LocalDate.parse(text, DateTimeFormatter.ISO_LOCAL_DATE)));
    }

    /** ISO date-time {@code yyyy-MM-ddTHH:mm:ss}; throws (→ 400) when absent, blank or malformed. */
    public LocalDateTime requireDateTime(String name) {
        return optionalDateTime(name).orElseThrow(
                () -> new IllegalArgumentException("缺少參數：" + name));
    }

    /** ISO date-time {@code yyyy-MM-ddTHH:mm:ss}; empty when absent or blank, 400 when malformed. */
    public Optional<LocalDateTime> optionalDateTime(String name) {
        return optionalText(name).map(text -> parse(name, text, "yyyy-MM-ddTHH:mm:ss",
                () -> LocalDateTime.parse(text, DATE_TIME_SECONDS)));
    }

    /** Decimal number; throws (→ 400) when absent, blank or not a number. */
    public BigDecimal requireDecimal(String name) {
        return optionalDecimal(name).orElseThrow(
                () -> new IllegalArgumentException("缺少參數：" + name));
    }

    /** Decimal number; empty when absent or blank, 400 when not a number. */
    public Optional<BigDecimal> optionalDecimal(String name) {
        return optionalText(name).map(text -> {
            try {
                return new BigDecimal(text);
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("數字格式錯誤：" + name, exception);
            }
        });
    }

    /** Integer; throws (→ 400) when absent, blank or not an integer. */
    public int requireInt(String name) {
        return optionalInt(name).orElseThrow(
                () -> new IllegalArgumentException("缺少參數：" + name));
    }

    /** Integer; empty when absent or blank, 400 when not an integer. */
    public Optional<Integer> optionalInt(String name) {
        return optionalText(name).map(text -> {
            try {
                return Integer.valueOf(text);
            } catch (NumberFormatException exception) {
                throw new IllegalArgumentException("整數格式錯誤：" + name, exception);
            }
        });
    }

    private static <T> T parse(String name, String text, String pattern,
            java.util.function.Supplier<T> parser) {
        try {
            return parser.get();
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("日期格式錯誤：" + name + "，應為 " + pattern, exception);
        }
    }

    /** Throws (→ 400) when any parameter other than {@code allowedNames} was sent. */
    public void ensureOnlyParams(String... allowedNames) {
        Set<String> allowed = new LinkedHashSet<>(Arrays.asList(allowedNames));
        for (String name : params.keySet()) {
            if (!allowed.contains(name)) {
                throw new IllegalArgumentException("不支援的參數：" + name);
            }
        }
    }

    /** First value of a request header, or {@code null}. */
    public String header(String name) {
        return headers.getFirst(name);
    }

    /** Form body with sensitive values masked, or {@code null} when there was no body. */
    String bodyForLog() {
        return bodyForLog;
    }

    private static Map<String, String> parseEncoded(String encoded) {
        Map<String, String> params = new LinkedHashMap<>();
        if (encoded == null || encoded.isEmpty()) {
            return params;
        }

        for (String pair : encoded.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }

            String[] keyAndValue = pair.split("=", 2);
            String key = decode(keyAndValue[0]);
            String value = keyAndValue.length == 2 ? decode(keyAndValue[1]) : "";

            if (key.isEmpty()) {
                throw new IllegalArgumentException("參數名稱不可為空");
            }
            if (params.containsKey(key)) {
                throw new IllegalArgumentException("參數重複：" + key);
            }
            params.put(key, value);
        }
        return params;
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("參數的 URL 編碼不正確", exception);
        }
    }

    private static String maskForLog(Map<String, String> params) {
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (text.length() > 0) {
                text.append('&');
            }
            String key = entry.getKey();
            String lowerKey = key.toLowerCase(Locale.ROOT);
            boolean sensitive = lowerKey.contains("password")
                    || lowerKey.contains("token")
                    || lowerKey.contains("secret");
            text.append(key).append('=').append(sensitive ? "<masked>" : entry.getValue());
        }
        return text.toString();
    }

    private static String readLimited(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        int totalBytes = 0;
        int bytesRead;

        while ((bytesRead = input.read(buffer)) != -1) {
            totalBytes += bytesRead;
            if (totalBytes > MAX_FORM_SIZE_BYTES) {
                throw new IllegalArgumentException("請求內容過大");
            }
            output.write(buffer, 0, bytesRead);
        }
        return output.toString(StandardCharsets.UTF_8);
    }
}
