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
    public static final String SERVER_PORT = "SERVER_PORT";
    public static final int DEFAULT_PORT = 8080;
    public static final String DEFAULT_CONNECTION = "DEFAULT";

    public static final String LOG_DIR = "LOG_DIR";
    public static final String LOG_LEVEL = "LOG_LEVEL";
    public static final String LOG_MAX_FILE_SIZE = "LOG_MAX_FILE_SIZE";
    public static final String LOG_MAX_HISTORY_DAYS = "LOG_MAX_HISTORY_DAYS";
    public static final String LOG_TOTAL_SIZE_CAP = "LOG_TOTAL_SIZE_CAP";
    public static final List<String> LOG_LEVELS = List.of("TRACE", "DEBUG", "INFO", "WARN", "ERROR");

    public static final String AUTH_ENABLED = "AUTH_ENABLED";
    public static final String AUTH_TRUSTED_PROXIES = "AUTH_TRUSTED_PROXIES";
    public static final String AUTH_CONNECTION = "AUTH_CONNECTION";

    private static final Pattern IPV4 = Pattern.compile(
            "((25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])\\.){3}(25[0-5]|2[0-4][0-9]|1[0-9]{2}|[1-9]?[0-9])");
    private static final Pattern IPV6 = Pattern.compile("[0-9A-Fa-f:.]*:[0-9A-Fa-f:.]*");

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
    private final LogSettings logSettings;
    private final AuthSettings authSettings;

    private AppConfig(EnvFile env, Path configIniPath, List<ConnectionSettings> connections,
            int serverPort, LogSettings logSettings, AuthSettings authSettings) {
        this.env = env;
        this.configIniPath = configIniPath;
        this.connections = Collections.unmodifiableList(connections);
        this.serverPort = serverPort;
        this.logSettings = logSettings;
        this.authSettings = authSettings;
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
        int port = parsePort(env.get(SERVER_PORT), env);
        return new AppConfig(env, configIni, connections, port, readLogSettings(env),
                readAuthSettings(env, connections));
    }

    /**
     * {@code SERVER_PORT} from {@code .env} if it is readable and valid, otherwise
     * {@link #DEFAULT_PORT}. For pre-filling UI fields; never throws.
     */
    public static int readServerPortOrDefault() {
        try {
            return parsePort(EnvFile.load(defaultEnvPath()).get(SERVER_PORT), null);
        } catch (IOException | RuntimeException exception) {
            return DEFAULT_PORT;
        }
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

    public LogSettings logSettings() {
        return logSettings;
    }

    public AuthSettings authSettings() {
        return authSettings;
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
        String dirText = orDefault(env.get(LOG_DIR), "logs");
        Path dir;
        try {
            dir = Paths.get(System.getProperty("user.dir")).resolve(dirText).toAbsolutePath().normalize();
        } catch (InvalidPathException exception) {
            throw new IllegalStateException(env.path() + " 的 " + LOG_DIR + " 不是有效路徑：" + dirText,
                    exception);
        }

        String level = orDefault(env.get(LOG_LEVEL), "INFO").toUpperCase(Locale.ROOT);
        if (!LOG_LEVELS.contains(level)) {
            throw new IllegalStateException(env.path() + " 的 " + LOG_LEVEL + " 必須是 "
                    + String.join(" / ", LOG_LEVELS) + "：" + level);
        }

        String maxFileSize = fileSize(env, LOG_MAX_FILE_SIZE, "10MB");
        String totalSizeCap = fileSize(env, LOG_TOTAL_SIZE_CAP, "200MB");

        String daysText = orDefault(env.get(LOG_MAX_HISTORY_DAYS), "30");
        int days;
        try {
            days = Integer.parseInt(daysText);
        } catch (NumberFormatException exception) {
            days = -1;
        }
        if (days < 1) {
            throw new IllegalStateException(env.path() + " 的 " + LOG_MAX_HISTORY_DAYS
                    + " 必須是正整數：" + daysText);
        }
        return new LogSettings(dir, level, maxFileSize, days, totalSizeCap);
    }

    private static AuthSettings readAuthSettings(EnvFile env, List<ConnectionSettings> connections) {
        String enabledText = orDefault(env.get(AUTH_ENABLED), "true").toLowerCase(Locale.ROOT);
        if (!enabledText.equals("true") && !enabledText.equals("false")) {
            throw new IllegalStateException(env.path() + " 的 " + AUTH_ENABLED
                    + " 必須是 true 或 false：" + enabledText);
        }
        boolean enabled = enabledText.equals("true");

        List<String> proxies = new ArrayList<>();
        for (String part : orDefault(env.get(AUTH_TRUSTED_PROXIES), "").split(",")) {
            String ip = part.trim();
            if (ip.isEmpty()) {
                continue;
            }
            if (!isIpLiteral(ip)) {
                throw new IllegalStateException(env.path() + " 的 " + AUTH_TRUSTED_PROXIES
                        + " 只能填 IP（以逗號分隔），不支援主機名稱或網段：" + ip);
            }
            proxies.add(ip);
        }
        if (enabled && proxies.isEmpty()) {
            throw new IllegalStateException(env.path() + " 缺少設定 " + AUTH_TRUSTED_PROXIES
                    + "（WAF 的 IP）；僅限本機開發時可設 " + AUTH_ENABLED + "=false");
        }

        String connection = orDefault(env.get(AUTH_CONNECTION), DEFAULT_CONNECTION)
                .toUpperCase(Locale.ROOT);
        boolean known = connections.stream().anyMatch(c -> c.name().equals(connection));
        if (!known) {
            throw new IllegalStateException(env.path() + " 的 " + AUTH_CONNECTION
                    + " 指定的連線不存在：" + connection);
        }
        return new AuthSettings(enabled, proxies, connection);
    }

    /** IPv4 dotted quad or an IPv6 literal; never a host name (so no DNS lookup). */
    public static boolean isIpLiteral(String text) {
        return IPV4.matcher(text).matches() || IPV6.matcher(text).matches();
    }

    private static String fileSize(EnvFile env, String key, String defaultValue) {
        String value = orDefault(env.get(key), defaultValue);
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

    private static int parsePort(String value, EnvFile env) {
        if (value == null || value.isEmpty()) {
            return DEFAULT_PORT;
        }
        try {
            int port = Integer.parseInt(value);
            if (port >= 1 && port <= 65_535) {
                return port;
            }
        } catch (NumberFormatException ignored) {
            // fall through
        }
        throw new IllegalStateException((env == null ? "" : env.path() + " 的 ")
                + SERVER_PORT + " 必須是 1 到 65535 的數字：" + value);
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
