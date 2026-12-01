package com.eitc.apiserver.core.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The DBA-maintained connection file (e.g. {@code \\eitc-exe1\pgm\JREPORT\Common\Config.ini}).
 *
 * <p>Each section names a database and holds {@code IP}, {@code PORT} and {@code SID}.
 * The section name is the lookup key and is not always equal to the SID.
 * Section and key names are matched case-insensitively.
 */
public final class ConfigIni {

    private final Path path;
    /** Upper-case section name → (upper-case key → value). */
    private final Map<String, Map<String, String>> sections;
    private final List<String> sectionNames;

    private ConfigIni(Path path, Map<String, Map<String, String>> sections,
            List<String> sectionNames) {
        this.path = path;
        this.sections = sections;
        this.sectionNames = Collections.unmodifiableList(sectionNames);
    }

    /** Reads the file; throws {@link IllegalStateException} with a readable message on failure. */
    public static ConfigIni load(Path path) {
        List<String> lines;
        try {
            // The file is plain ASCII in practice; ISO-8859-1 never fails on other bytes.
            lines = Files.readAllLines(path, StandardCharsets.ISO_8859_1);
        } catch (IOException | SecurityException exception) {
            throw new IllegalStateException("無法讀取 DB 設定檔 " + path
                    + "（請確認路徑正確且網路磁碟可存取）：" + exception, exception);
        }

        Map<String, Map<String, String>> sections = new HashMap<>();
        List<String> names = new ArrayList<>();
        Map<String, String> current = null;

        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith(";") || line.startsWith("#")) {
                continue;
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                String name = line.substring(1, line.length() - 1).trim();
                current = sections.computeIfAbsent(name.toUpperCase(Locale.ROOT), key -> {
                    names.add(name);
                    return new LinkedHashMap<>();
                });
                continue;
            }
            int equals = line.indexOf('=');
            if (current != null && equals > 0) {
                current.put(line.substring(0, equals).trim().toUpperCase(Locale.ROOT),
                        line.substring(equals + 1).trim());
            }
        }
        return new ConfigIni(path, sections, names);
    }

    public Path path() {
        return path;
    }

    /** Section names in file order. */
    public List<String> sectionNames() {
        return sectionNames;
    }

    /** Resolves a section; throws {@link IllegalStateException} when it or a field is missing. */
    public OracleEndpoint endpoint(String section) {
        Map<String, String> values = sections.get(section.toUpperCase(Locale.ROOT));
        if (values == null) {
            throw new IllegalStateException("DB 設定檔 " + path + " 中找不到段落 [" + section + "]");
        }

        String host = require(values, section, "IP");
        String portText = require(values, section, "PORT");
        String sid = require(values, section, "SID");
        int port;
        try {
            port = Integer.parseInt(portText);
        } catch (NumberFormatException exception) {
            throw new IllegalStateException("DB 設定檔 " + path + " 段落 [" + section
                    + "] 的 PORT 不是數字：" + portText, exception);
        }
        return new OracleEndpoint(host, port, sid);
    }

    private String require(Map<String, String> values, String section, String key) {
        String value = values.get(key);
        if (value == null || value.isEmpty()) {
            throw new IllegalStateException("DB 設定檔 " + path + " 段落 [" + section
                    + "] 缺少 " + key);
        }
        return value;
    }

    /** Host, port and SID of one Oracle database. */
    public record OracleEndpoint(String host, int port, String sid) {

        /** SID-style thin URL: {@code jdbc:oracle:thin:@host:port:SID}. */
        public String jdbcUrl() {
            return "jdbc:oracle:thin:@" + host + ":" + port + ":" + sid;
        }
    }
}
