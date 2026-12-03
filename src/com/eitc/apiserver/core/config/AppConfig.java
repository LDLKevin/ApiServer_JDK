package com.eitc.apiserver.core.config;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Validated settings from the {@code .env} file in the working directory.
 * Loaded on every server start, so edits take effect on the next start.
 *
 * <p>Secrets ({@code *_PASSWORD}) may be {@code ENC(...)} (see {@link SecretCipher});
 * they are decrypted here, so the rest of the program only sees plain text.
 */
public final class AppConfig {

    public static final String ENV_FILE_NAME = ".env";
    public static final String CONFIG_INI_PATH = "DB_CONFIG_INI_PATH";
    /** Pre-filled for a new {@code .env} by the GUI; the key itself is required. */
    public static final String SUGGESTED_CONFIG_INI_PATH = "\\\\eitc-exe1\\pgm\\JREPORT\\Common\\Config.ini";
    public static final String SERVER_PORT = "SERVER_PORT";
    public static final String DEFAULT_CONNECTION = "DEFAULT";
    public static final String API_CATEGORIES = "API_CATEGORIES";

    public static final String LOG_DIR = "LOG_DIR";
    public static final String LOG_LEVEL = "LOG_LEVEL";
    public static final String LOG_MAX_FILE_SIZE = "LOG_MAX_FILE_SIZE";
    public static final String LOG_MAX_HISTORY_DAYS = "LOG_MAX_HISTORY_DAYS";
    public static final String LOG_TOTAL_SIZE_CAP = "LOG_TOTAL_SIZE_CAP";
    public static final List<String> LOG_LEVELS = List.of("TRACE", "DEBUG", "INFO", "WARN", "ERROR");

    public static final String SERVER_THREAD_POOL_SIZE = "SERVER_THREAD_POOL_SIZE";
    public static final String REQUEST_MAX_FORM_SIZE = "REQUEST_MAX_FORM_SIZE";
    public static final String REQUEST_MAX_JSON_SIZE = "REQUEST_MAX_JSON_SIZE";
    public static final String REQUEST_MAX_MULTIPART_SIZE = "REQUEST_MAX_MULTIPART_SIZE";

    /**
     * Defaults of the optional keys: the one place they are written. Parsing falls back to
     * them, and the GUI pre-fills its fields and hints from them.
     */
    private static final Map<String, String> DEFAULTS = Map.of(
            SERVER_PORT, "8080",
            SERVER_THREAD_POOL_SIZE, "10",
            REQUEST_MAX_FORM_SIZE, "64KB",
            REQUEST_MAX_JSON_SIZE, "256KB",
            REQUEST_MAX_MULTIPART_SIZE, "10MB",
            LOG_DIR, "logs",
            LOG_LEVEL, "INFO",
            LOG_MAX_FILE_SIZE, "10MB",
            LOG_MAX_HISTORY_DAYS, "30",
            LOG_TOTAL_SIZE_CAP, "200MB");

    /** Allowed values of the integer keys; parsing rejects anything outside, the GUI's spinners stop at them. */
    private static final Map<String, IntRange> INT_RANGES = Map.of(
            SERVER_PORT, new IntRange(1, 65_535),
            SERVER_THREAD_POOL_SIZE, new IntRange(1, 1000),
            LOG_MAX_HISTORY_DAYS, new IntRange(1, 3650));

    /** Request bodies are held in memory as one array, so a limit stays well below 2 GB. */
    private static final long MAX_BODY_BYTES = 1024L * 1024 * 1024;

    private static final Pattern CATEGORY = Pattern.compile("[a-z0-9]+");
    private static final Pattern FILE_SIZE = Pattern.compile("[0-9]+ ?(KB|MB|GB)", Pattern.CASE_INSENSITIVE);

    /** Valid connection-key shape: {@code DB_<NAME>_<FIELD>} with NAME upper-case letters/digits. */
    private static final Pattern CONNECTION_KEY =
            Pattern.compile("DB_([A-Z0-9]+)_(SECTION|USERNAME|PASSWORD)");
    /** Anything that looks like a connection key, used to catch malformed names. */
    private static final Pattern CONNECTION_KEY_LIKE =
            Pattern.compile("DB_(.+)_(SECTION|USERNAME|PASSWORD)", Pattern.CASE_INSENSITIVE);

    private final EnvFile env;
    private final Path configIniPath;
    private final List<ConnectionSettings> connections;
    private final int serverPort;
    private final List<String> apiCategories;
    private final LogSettings logSettings;
    private final ServerSettings serverSettings;

    private AppConfig(EnvFile env, Path configIniPath, List<ConnectionSettings> connections,
            int serverPort, List<String> apiCategories, LogSettings logSettings,
            ServerSettings serverSettings) {
        this.env = env;
        this.configIniPath = configIniPath;
        this.connections = Collections.unmodifiableList(connections);
        this.serverPort = serverPort;
        this.apiCategories = Collections.unmodifiableList(apiCategories);
        this.logSettings = logSettings;
        this.serverSettings = serverSettings;
    }

    /** {@code .env} in the working directory. */
    public static Path defaultEnvPath() {
        return Paths.get(System.getProperty("user.dir")).resolve(ENV_FILE_NAME).toAbsolutePath();
    }

    /** Loads and validates {@link #defaultEnvPath()}. */
    public static AppConfig load() {
        return load(defaultEnvPath());
    }

    /** Loads and validates {@code envPath}; throws {@link IllegalStateException} with a readable message. */
    public static AppConfig load(Path envPath) {
        EnvFile env;
        try {
            env = EnvFile.load(envPath);
        } catch (NoSuchFileException exception) {
            throw new IllegalStateException("找不到設定檔 " + envPath
                    + "，請複製 .env.example 為 .env 並填寫", exception);
        } catch (IOException exception) {
            throw new IllegalStateException("無法讀取設定檔 " + envPath + "：" + exception, exception);
        }
        return from(env);
    }

    /** Validates an already-parsed file. */
    public static AppConfig from(EnvFile env) {
        Path configIni = resolveConfigIniPath(env, require(env, CONFIG_INI_PATH));
        List<ConnectionSettings> connections = readConnections(env);
        int port = readInt(env, SERVER_PORT);
        List<String> categories = parseCategories(env);
        return new AppConfig(env, configIni, connections, port, categories, readLogSettings(env),
                readServerSettings(env));
    }

    // ---- defaults and ranges (for the GUI) ----

    /** Inclusive range of an integer key. */
    public record IntRange(int min, int max) {

        boolean contains(int value) {
            return value >= min && value <= max;
        }
    }

    /** Default text of an optional key, e.g. {@code "10MB"} for {@link #LOG_MAX_FILE_SIZE}. */
    public static String defaultValue(String key) {
        String value = DEFAULTS.get(key);
        if (value == null) {
            throw new IllegalArgumentException("No default for " + key);
        }
        return value;
    }

    /** The key's value, or its default when absent or blank; not validated. */
    public static String valueOrDefault(EnvFile env, String key) {
        return orDefault(env.get(key), defaultValue(key));
    }

    /** Allowed range of an integer key ({@link #SERVER_PORT}, {@link #SERVER_THREAD_POOL_SIZE}, {@link #LOG_MAX_HISTORY_DAYS}). */
    public static IntRange intRange(String key) {
        IntRange range = INT_RANGES.get(key);
        if (range == null) {
            throw new IllegalArgumentException("Not an integer setting: " + key);
        }
        return range;
    }

    /** An integer key's value when valid, otherwise its default; never throws. */
    public static int intOrDefault(EnvFile env, String key) {
        try {
            int value = Integer.parseInt(valueOrDefault(env, key).trim());
            if (intRange(key).contains(value)) {
                return value;
            }
        } catch (NumberFormatException ignored) {
            // fall through to the default
        }
        return Integer.parseInt(defaultValue(key));
    }

    public Path envPath() {
        return env.path();
    }

    /** The raw file, for settings read by other parts of the framework. */
    public EnvFile env() {
        return env;
    }

    public Path configIniPath() {
        return configIniPath;
    }

    /** All named connections; always contains {@value #DEFAULT_CONNECTION}. */
    public List<ConnectionSettings> connections() {
        return connections;
    }

    public int serverPort() {
        return serverPort;
    }

    /**
     * Categories this process serves ({@code API_CATEGORIES}), in file order. Never empty.
     * Whether each one has routes is checked at server start, not here.
     */
    public List<String> apiCategories() {
        return apiCategories;
    }

    public LogSettings logSettings() {
        return logSettings;
    }

    public ServerSettings serverSettings() {
        return serverSettings;
    }

    /** {@code API_CATEGORIES} split on commas, trimmed, blanks dropped; no validation. For the GUI. */
    public static List<String> splitCategories(String value) {
        List<String> categories = new ArrayList<>();
        if (value == null) {
            return categories;
        }
        for (String part : value.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                categories.add(trimmed);
            }
        }
        return categories;
    }

    private static List<String> parseCategories(EnvFile env) {
        List<String> categories = splitCategories(env.get(API_CATEGORIES));
        if (categories.isEmpty()) {
            throw new IllegalStateException(env.path() + " 缺少設定 " + API_CATEGORIES
                    + "：請列出本程序要開放的分類（逗號分隔，例如 kuanmao）");
        }
        List<String> seen = new ArrayList<>();
        for (String category : categories) {
            if (!CATEGORY.matcher(category).matches()) {
                throw new IllegalStateException(env.path() + " 的 " + API_CATEGORIES
                        + " 只能用小寫英文與數字：" + category);
            }
            if (seen.contains(category)) {
                throw new IllegalStateException(env.path() + " 的 " + API_CATEGORIES
                        + " 重複列出分類：" + category);
            }
            seen.add(category);
        }
        return seen;
    }

    /** Secret keys ({@code *_PASSWORD}) still stored as plain text; logged as a warning on start. */
    public List<String> plaintextSecretKeys() {
        return plaintextSecretKeys(env);
    }

    /** Secret keys in {@code env} whose value is non-empty plain text. */
    public static List<String> plaintextSecretKeys(EnvFile env) {
        List<String> keys = new ArrayList<>();
        for (String key : env.keys()) {
            String value = env.get(key);
            if (SecretCipher.isSecretKey(key) && !value.isEmpty() && !SecretCipher.isEncrypted(value)) {
                keys.add(key);
            }
        }
        return keys;
    }

    private static LogSettings readLogSettings(EnvFile env) {
        String dirText = valueOrDefault(env, LOG_DIR);
        Path dir;
        try {
            dir = Paths.get(System.getProperty("user.dir")).resolve(dirText).toAbsolutePath().normalize();
        } catch (InvalidPathException exception) {
            throw new IllegalStateException(env.path() + " 的 " + LOG_DIR + " 不是有效路徑：" + dirText,
                    exception);
        }

        String level = valueOrDefault(env, LOG_LEVEL).toUpperCase(Locale.ROOT);
        if (!LOG_LEVELS.contains(level)) {
            throw new IllegalStateException(env.path() + " 的 " + LOG_LEVEL + " 必須是 "
                    + String.join(" / ", LOG_LEVELS) + "：" + level);
        }

        return new LogSettings(dir, level, fileSize(env, LOG_MAX_FILE_SIZE),
                readInt(env, LOG_MAX_HISTORY_DAYS), fileSize(env, LOG_TOTAL_SIZE_CAP));
    }

    private static ServerSettings readServerSettings(EnvFile env) {
        return new ServerSettings(readInt(env, SERVER_THREAD_POOL_SIZE),
                bodyLimit(env, REQUEST_MAX_FORM_SIZE),
                bodyLimit(env, REQUEST_MAX_JSON_SIZE),
                bodyLimit(env, REQUEST_MAX_MULTIPART_SIZE));
    }

    /** An integer key within {@link #intRange}, or its default when absent or blank. */
    private static int readInt(EnvFile env, String key) {
        String text = valueOrDefault(env, key).trim();
        IntRange range = intRange(key);
        try {
            int value = Integer.parseInt(text);
            if (range.contains(value)) {
                return value;
            }
        } catch (NumberFormatException ignored) {
            // fall through
        }
        throw new IllegalStateException(env.path() + " 的 " + key + " 必須是 " + range.min()
                + " 到 " + range.max() + " 的整數：" + text);
    }

    /** A {@code KB / MB / GB} size in bytes, at most 1 GB. */
    private static int bodyLimit(EnvFile env, String key) {
        String text = fileSize(env, key);
        long bytes = toBytes(text);
        if (bytes < 1 || bytes > MAX_BODY_BYTES) {
            throw new IllegalStateException(env.path() + " 的 " + key + " 必須介於 1KB 到 1GB：" + text);
        }
        return (int) bytes;
    }

    /** {@code "64KB"} → 65536; the text has already matched {@link #FILE_SIZE}. */
    private static long toBytes(String size) {
        String text = size.replace(" ", "").toUpperCase(Locale.ROOT);
        long number;
        try {
            number = Long.parseLong(text.substring(0, text.length() - 2));
        } catch (NumberFormatException exception) {
            return -1;
        }
        if (number > MAX_BODY_BYTES) {
            return -1; // also keeps the multiplication below from overflowing
        }
        switch (text.substring(text.length() - 2)) {
            case "KB":
                return number * 1024;
            case "MB":
                return number * 1024 * 1024;
            default:
                return number * 1024 * 1024 * 1024;
        }
    }

    private static String fileSize(EnvFile env, String key) {
        String value = valueOrDefault(env, key);
        if (!FILE_SIZE.matcher(value).matches()) {
            throw new IllegalStateException(env.path() + " 的 " + key
                    + " 格式錯誤，應為數字加 KB / MB / GB（例如 10MB）：" + value);
        }
        return value;
    }

    private static String orDefault(String value, String defaultValue) {
        return value == null || value.isEmpty() ? defaultValue : value;
    }

    /** Connection names found in well-formed {@code DB_<NAME>_*} keys, in file order. */
    public static List<String> connectionNames(EnvFile env) {
        List<String> names = new ArrayList<>();
        for (String key : env.keys()) {
            Matcher valid = CONNECTION_KEY.matcher(key);
            if (valid.matches() && !names.contains(valid.group(1))) {
                names.add(valid.group(1));
            }
        }
        return names;
    }

    /** Whether {@code name} is a valid connection name (upper-case letters and digits). */
    public static boolean isValidConnectionName(String name) {
        return name != null && name.matches("[A-Z0-9]+");
    }

    private static List<ConnectionSettings> readConnections(EnvFile env) {
        List<String> names = connectionNames(env);
        for (String key : env.keys()) {
            if (!CONNECTION_KEY.matcher(key).matches()
                    && CONNECTION_KEY_LIKE.matcher(key).matches()) {
                throw new IllegalStateException(env.path() + " 的 " + key
                        + " 格式錯誤：應為 DB_<連線名稱>_SECTION/USERNAME/PASSWORD，連線名稱只能用大寫英文與數字");
            }
        }

        if (!names.contains(DEFAULT_CONNECTION)) {
            throw new IllegalStateException(env.path() + " 缺少 " + DEFAULT_CONNECTION
                    + " 連線（DB_DEFAULT_SECTION / DB_DEFAULT_USERNAME / DB_DEFAULT_PASSWORD）");
        }

        List<ConnectionSettings> connections = new ArrayList<>();
        for (String name : names) {
            String prefix = "DB_" + name + "_";
            connections.add(new ConnectionSettings(name,
                    require(env, prefix + "SECTION"),
                    require(env, prefix + "USERNAME"),
                    requireSecret(env, prefix + "PASSWORD")));
        }
        return connections;
    }

    private static Path resolveConfigIniPath(EnvFile env, String value) {
        try {
            Path path = Paths.get(value);
            if (!path.isAbsolute()) {
                Path base = env.path().toAbsolutePath().getParent();
                path = base == null ? path : base.resolve(path);
            }
            return path;
        } catch (InvalidPathException exception) {
            throw new IllegalStateException(env.path() + " 的 " + CONFIG_INI_PATH
                    + " 不是有效路徑：" + value, exception);
        }
    }

    /** Like {@link #require} but decrypts {@code ENC(...)}. */
    private static String requireSecret(EnvFile env, String key) {
        String value = require(env, key);
        try {
            return SecretCipher.reveal(value);
        } catch (IllegalStateException exception) {
            throw new IllegalStateException(env.path() + " 的 " + key + " " + exception.getMessage()
                    + "，請在 GUI「設定」分頁重新輸入密碼後存檔", exception);
        }
    }

    private static String require(EnvFile env, String key) {
        String value = env.get(key);
        if (value == null || value.isEmpty()) {
            throw new IllegalStateException(env.path() + " 缺少設定 " + key);
        }
        return value;
    }
}
