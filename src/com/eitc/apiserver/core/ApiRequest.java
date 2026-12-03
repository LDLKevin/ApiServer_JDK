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
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.apache.commons.fileupload2.core.AbstractFileUpload;
import org.apache.commons.fileupload2.core.DiskFileItem;
import org.apache.commons.fileupload2.core.DiskFileItemFactory;
import org.apache.commons.fileupload2.core.FileItemInput;
import org.apache.commons.fileupload2.core.FileItemInputIterator;
import org.apache.commons.fileupload2.core.FileUploadSizeException;
import org.apache.commons.fileupload2.core.RequestContext;
import org.apache.commons.io.FilenameUtils;

import com.eitc.apiserver.core.config.ServerSettings;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;

/**
 * A parsed request handed to an {@link ApiHandler}.
 *
 * <p>GET, DELETE and every other method read parameters from the URL query string.
 * POST, PUT and PATCH read the body, by Content-Type (ADR 0011):
 * <ul>
 * <li>{@code application/x-www-form-urlencoded}: every key=value is a parameter.</li>
 * <li>{@code application/json}: the body must be an object; its top-level strings, numbers
 * and booleans are parameters, and {@link #body(Class)} binds the whole body.</li>
 * <li>{@code multipart/form-data}: text parts are parameters, file parts are
 * {@link #file(String)} / {@link #files(String)}.</li>
 * </ul>
 * Any other Content-Type is 415; a body over its {@code REQUEST_MAX_*_SIZE} is 413.
 * Empty or duplicate parameter names are 400.
 */
public final class ApiRequest {

    private static final Set<String> BODY_METHODS = Set.of("POST", "PUT", "PATCH");
    private static final String FORM = "application/x-www-form-urlencoded";
    private static final String JSON = "application/json";
    private static final String MULTIPART = "multipart/form-data";
    private static final String MASKED = "<masked>";
    /** {@code yyyy-MM-ddTHH:mm:ss} exactly (ISO_LOCAL_DATE_TIME would also take fractions). */
    private static final DateTimeFormatter DATE_TIME_SECONDS =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss")
                    .withResolverStyle(java.time.format.ResolverStyle.STRICT);

    private final String method;
    private final Route route;
    private final Map<String, String> params;
    private final IncomingRequest incoming;
    private final String bodyForLog;
    /** The JSON body, or {@code null} when the request was not JSON. */
    private final JsonObject json;
    /** File parts by name, or {@code null} when the request was not multipart. */
    private final Map<String, List<UploadedFile>> files;

    private ApiRequest(IncomingRequest incoming, Route route, Map<String, String> params,
            String bodyForLog, JsonObject json, Map<String, List<UploadedFile>> files) {
        this.method = incoming.method();
        this.route = route;
        this.params = Collections.unmodifiableMap(params);
        this.incoming = incoming;
        this.bodyForLog = bodyForLog;
        this.json = json;
        this.files = files;
    }

    static ApiRequest parse(IncomingRequest incoming, Route route, ServerSettings limits)
            throws IOException {
        if (!BODY_METHODS.contains(incoming.method())) {
            return new ApiRequest(incoming, route, parseEncoded(incoming.uri().getRawQuery()),
                    null, null, null);
        }

        String contentType = incoming.header("Content-Type");
        String mediaType = contentType == null ? ""
                : contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        switch (mediaType) {
            case FORM: {
                Map<String, String> params = parseEncoded(
                        readLimited(incoming, limits.maxFormBytes(), "REQUEST_MAX_FORM_SIZE"));
                return new ApiRequest(incoming, route, params, maskForLog(params), null, null);
            }
            case JSON: {
                JsonObject body = parseJsonObject(
                        readLimited(incoming, limits.maxJsonBytes(), "REQUEST_MAX_JSON_SIZE"));
                return new ApiRequest(incoming, route, flatten(body), maskForLog(body), body, null);
            }
            case MULTIPART:
                return parseMultipart(incoming, route, contentType, limits.maxMultipartBytes());
            default:
                throw new RequestRejectedException(415, "不支援的 Content-Type："
                        + (contentType == null ? "（未提供）" : contentType)
                        + "，可用：" + FORM + "、" + JSON + "、" + MULTIPART);
        }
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

    // ---- Parameters ----
    // xxx(name) returns null when the parameter is absent or blank; requireXxx(name) then
    // throws (→ 400 "缺少參數：name"). Text is trimmed. A malformed value is always 400.
    // Parameters the handler never reads are ignored.

    /** Trimmed text, or {@code null}. */
    public String text(String name) {
        String value = params.get(name);
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return value.trim();
    }

    /** Trimmed text; 400 when absent or blank. */
    public String requireText(String name) {
        return required(name, text(name));
    }

    /** ISO date {@code yyyy-MM-dd}, or {@code null}; 400 when malformed. */
    public LocalDate date(String name) {
        String text = text(name);
        return text == null ? null : parse(name, text, "yyyy-MM-dd",
                () -> LocalDate.parse(text, DateTimeFormatter.ISO_LOCAL_DATE));
    }

    /** ISO date {@code yyyy-MM-dd}; 400 when absent, blank or malformed. */
    public LocalDate requireDate(String name) {
        return required(name, date(name));
    }

    /** ISO date-time {@code yyyy-MM-ddTHH:mm:ss}, or {@code null}; 400 when malformed. */
    public LocalDateTime dateTime(String name) {
        String text = text(name);
        return text == null ? null : parse(name, text, "yyyy-MM-ddTHH:mm:ss",
                () -> LocalDateTime.parse(text, DATE_TIME_SECONDS));
    }

    /** ISO date-time {@code yyyy-MM-ddTHH:mm:ss}; 400 when absent, blank or malformed. */
    public LocalDateTime requireDateTime(String name) {
        return required(name, dateTime(name));
    }

    /** Decimal number, or {@code null}; 400 when not a number. */
    public BigDecimal decimal(String name) {
        String text = text(name);
        if (text == null) {
            return null;
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("數字格式錯誤：" + name, exception);
        }
    }

    /** Decimal number; 400 when absent, blank or not a number. */
    public BigDecimal requireDecimal(String name) {
        return required(name, decimal(name));
    }

    /** Integer, or {@code null}; 400 when not an integer. */
    public Integer integer(String name) {
        String text = text(name);
        if (text == null) {
            return null;
        }
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("整數格式錯誤：" + name, exception);
        }
    }

    /** Integer; 400 when absent, blank or not an integer. */
    public int requireInteger(String name) {
        return required(name, integer(name));
    }

    private static <T> T required(String name, T value) {
        if (value == null) {
            throw new IllegalArgumentException("缺少參數：" + name);
        }
        return value;
    }

    private static <T> T parse(String name, String text, String pattern,
            java.util.function.Supplier<T> parser) {
        try {
            return parser.get();
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("日期格式錯誤：" + name + "，應為 " + pattern, exception);
        }
    }

    /** First value of a request header, or {@code null}. */
    public String header(String name) {
        return incoming.header(name);
    }

    // ---- JSON body ----

    /**
     * The JSON body bound to {@code type} (usually a record, nested records and lists
     * allowed). Fields missing from the body are {@code null}: check required ones with
     * {@link Validate}. 400 when the request is not JSON or a value has the wrong type.
     */
    public <T> T body(Class<T> type) {
        if (json == null) {
            throw new IllegalArgumentException("此 API 的請求內容必須是 JSON（Content-Type: " + JSON + "）");
        }
        try {
            return JsonUtil.fromJson(json, type);
        } catch (JsonParseException | DateTimeParseException exception) {
            throw new IllegalArgumentException(
                    "JSON 欄位型別或格式錯誤（日期 yyyy-MM-dd、日期時間 yyyy-MM-ddTHH:mm:ss）", exception);
        }
    }

    // ---- Uploaded files (multipart/form-data) ----

    /** The one file sent as {@code name}, or {@code null}; 400 when several were sent. */
    public UploadedFile file(String name) {
        List<UploadedFile> sent = files(name);
        if (sent.size() > 1) {
            throw new IllegalArgumentException("檔案只能有一個：" + name);
        }
        return sent.isEmpty() ? null : sent.get(0);
    }

    /** Like {@link #file(String)}; 400 when absent or the request is not multipart. */
    public UploadedFile requireFile(String name) {
        if (files == null) {
            throw new IllegalArgumentException("上傳檔案必須用 " + MULTIPART);
        }
        UploadedFile file = file(name);
        if (file == null) {
            throw new IllegalArgumentException("缺少檔案：" + name);
        }
        return file;
    }

    /** Every file sent as {@code name}, in order; empty when none (or not multipart). */
    public List<UploadedFile> files(String name) {
        if (files == null) {
            return List.of();
        }
        return files.getOrDefault(name, List.of());
    }

    /** The body for the request log, sensitive values masked; {@code null} without a body. */
    String bodyForLog() {
        return bodyForLog;
    }

    // ---- parsing ----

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
            putParam(params, key, value);
        }
        return params;
    }

    private static void putParam(Map<String, String> params, String key, String value) {
        if (key == null || key.isEmpty()) {
            throw new IllegalArgumentException("參數名稱不可為空");
        }
        if (params.containsKey(key)) {
            throw new IllegalArgumentException("參數重複：" + key);
        }
        params.put(key, value);
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("參數的 URL 編碼不正確", exception);
        }
    }

    private static JsonObject parseJsonObject(String text) {
        JsonElement parsed;
        try {
            parsed = JsonUtil.parse(text);
        } catch (JsonParseException exception) {
            throw new IllegalArgumentException("JSON 格式錯誤", exception);
        }
        if (parsed == null || !parsed.isJsonObject()) {
            throw new IllegalArgumentException("JSON 請求內容必須是物件（{...}）");
        }
        return parsed.getAsJsonObject();
    }

    /** Top-level strings, numbers and booleans as parameters; null, objects and arrays are skipped. */
    private static Map<String, String> flatten(JsonObject body) {
        Map<String, String> params = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : body.entrySet()) {
            JsonElement value = entry.getValue();
            if (!value.isJsonPrimitive()) {
                if (entry.getKey().isEmpty()) {
                    throw new IllegalArgumentException("參數名稱不可為空");
                }
                continue;
            }
            JsonPrimitive primitive = value.getAsJsonPrimitive();
            putParam(params, entry.getKey(), primitive.isNumber()
                    ? primitive.getAsBigDecimal().toPlainString()
                    : primitive.getAsString());
        }
        return params;
    }

    private static ApiRequest parseMultipart(IncomingRequest incoming, Route route,
            String contentType, int maxBytes) throws IOException {
        Map<String, String> params = new LinkedHashMap<>();
        Map<String, List<UploadedFile>> files = new LinkedHashMap<>();
        MultipartParser parser = new MultipartParser();
        parser.setMaxSize(maxBytes);
        parser.setHeaderCharset(StandardCharsets.UTF_8);

        try {
            FileItemInputIterator parts = parser.getItemIterator(new BodyContext(incoming, contentType));
            while (parts.hasNext()) {
                FileItemInput part = parts.next();
                String name = part.getFieldName();
                byte[] content;
                try (InputStream input = part.getInputStream()) {
                    content = input.readAllBytes();
                }
                if (part.isFormField()) {
                    putParam(params, name, new String(content, StandardCharsets.UTF_8));
                    continue;
                }
                String fileName = FilenameUtils.getName(part.getName());
                if (fileName == null || fileName.isEmpty()) {
                    continue; // a file input left empty in a browser form
                }
                if (name == null || name.isEmpty()) {
                    throw new IllegalArgumentException("檔案欄位名稱不可為空");
                }
                files.computeIfAbsent(name, key -> new ArrayList<>())
                        .add(new UploadedFile(fileName, part.getContentType(), content));
            }
        } catch (FileUploadSizeException exception) {
            throw tooLarge("REQUEST_MAX_MULTIPART_SIZE");
        } catch (IOException exception) {
            // FileUploadException and malformed streams; also a client that hung up mid-body
            throw new IllegalArgumentException("multipart/form-data 格式錯誤", exception);
        }

        files.replaceAll((name, list) -> List.copyOf(list));
        return new ApiRequest(incoming, route, params, multipartForLog(params, files), null,
                Collections.unmodifiableMap(files));
    }

    /** Reads the body as UTF-8, failing fast with 413 past {@code maxBytes}. */
    private static String readLimited(IncomingRequest incoming, int maxBytes, String settingKey)
            throws IOException {
        String length = incoming.header("Content-Length");
        if (length != null) {
            try {
                if (Long.parseLong(length.trim()) > maxBytes) {
                    throw tooLarge(settingKey);
                }
            } catch (NumberFormatException ignored) {
                // read and count instead
            }
        }

        InputStream input = incoming.body();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        long totalBytes = 0;
        int bytesRead;
        while ((bytesRead = input.read(buffer)) != -1) {
            totalBytes += bytesRead;
            if (totalBytes > maxBytes) {
                throw tooLarge(settingKey);
            }
            output.write(buffer, 0, bytesRead);
        }
        return output.toString(StandardCharsets.UTF_8);
    }

    private static RequestRejectedException tooLarge(String settingKey) {
        return new RequestRejectedException(413, "請求內容過大（上限由 " + settingKey + " 設定）");
    }

    // ---- request log ----

    private static boolean isSensitive(String key) {
        String lowerKey = key.toLowerCase(Locale.ROOT);
        return lowerKey.contains("password") || lowerKey.contains("token") || lowerKey.contains("secret");
    }

    private static String maskForLog(Map<String, String> params) {
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (text.length() > 0) {
                text.append('&');
            }
            String key = entry.getKey();
            text.append(key).append('=').append(isSensitive(key) ? MASKED : entry.getValue());
        }
        return text.toString();
    }

    private static String maskForLog(JsonObject body) {
        return JsonUtil.toJson(masked(body));
    }

    /** A copy with the value of every sensitive key, at any depth, replaced. */
    private static JsonElement masked(JsonElement element) {
        if (element.isJsonObject()) {
            JsonObject copy = new JsonObject();
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
                copy.add(entry.getKey(), isSensitive(entry.getKey())
                        ? new JsonPrimitive(MASKED) : masked(entry.getValue()));
            }
            return copy;
        }
        if (element.isJsonArray()) {
            com.google.gson.JsonArray copy = new com.google.gson.JsonArray();
            element.getAsJsonArray().forEach(item -> copy.add(masked(item)));
            return copy;
        }
        return element;
    }

    private static String multipartForLog(Map<String, String> params,
            Map<String, List<UploadedFile>> files) {
        StringBuilder text = new StringBuilder(maskForLog(params));
        for (Map.Entry<String, List<UploadedFile>> entry : files.entrySet()) {
            for (UploadedFile file : entry.getValue()) {
                if (text.length() > 0) {
                    text.append('&');
                }
                text.append(entry.getKey()).append('=').append(file);
            }
        }
        return text.toString();
    }

    // ---- Commons FileUpload adapters ----

    /** Only the streaming {@code getItemIterator(RequestContext)} is used; nothing touches disk. */
    private static final class MultipartParser
            extends AbstractFileUpload<Void, DiskFileItem, DiskFileItemFactory> {

        @Override
        public FileItemInputIterator getItemIterator(Void request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Map<String, List<DiskFileItem>> parseParameterMap(Void request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<DiskFileItem> parseRequest(Void request) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class BodyContext implements RequestContext {

        private final IncomingRequest incoming;
        private final String contentType;

        BodyContext(IncomingRequest incoming, String contentType) {
            this.incoming = incoming;
            this.contentType = contentType;
        }

        @Override
        public String getCharacterEncoding() {
            return StandardCharsets.UTF_8.name();
        }

        @Override
        public long getContentLength() {
            String length = incoming.header("Content-Length");
            try {
                return length == null ? -1 : Long.parseLong(length.trim());
            } catch (NumberFormatException exception) {
                return -1;
            }
        }

        @Override
        public String getContentType() {
            return contentType;
        }

        @Override
        public InputStream getInputStream() {
            return incoming.body();
        }

        @Override
        public boolean isMultipartRelated() {
            return false;
        }
    }
}
