package com.eitc.apiserver.core.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * A {@code .env} file that can be read and edited without losing its layout.
 *
 * <p>Format: one {@code KEY=VALUE} per line; blank lines and lines starting with
 * {@code #} are comments. Keys and values are trimmed. No quoting, escaping or
 * variable expansion, so Windows paths are written as-is. Saving rewrites changed
 * values in place and keeps comments, order and unknown keys.
 */
public final class EnvFile {

    private final Path path;
    private final List<Line> lines;

    private EnvFile(Path path, List<Line> lines) {
        this.path = path;
        this.lines = lines;
    }

    /** Parses an existing file. Throws {@link java.nio.file.NoSuchFileException} when absent. */
    public static EnvFile load(Path path) throws IOException {
        String text = Files.readString(path, StandardCharsets.UTF_8);
        if (text.startsWith("﻿")) {
            text = text.substring(1);
        }

        List<Line> lines = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        String[] rawLines = text.split("\r?\n", -1);
        int count = rawLines.length;
        if (count > 0 && rawLines[count - 1].isEmpty()) {
            count--; // trailing newline
        }

        for (int index = 0; index < count; index++) {
            String raw = rawLines[index];
            String trimmed = raw.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                lines.add(new Line(raw, null, null));
                continue;
            }

            int equals = trimmed.indexOf('=');
            if (equals <= 0) {
                throw new IllegalStateException(path + " 第 " + (index + 1)
                        + " 行格式錯誤，應為 KEY=VALUE：" + trimmed);
            }
            String key = trimmed.substring(0, equals).trim();
            String value = trimmed.substring(equals + 1).trim();
            if (!seen.add(key)) {
                throw new IllegalStateException(path + " 第 " + (index + 1)
                        + " 行重複設定 " + key);
            }
            lines.add(new Line(raw, key, value));
        }
        return new EnvFile(path, lines);
    }

    /** A new, empty file at {@code path} (written only on {@link #save()}). */
    public static EnvFile empty(Path path) {
        return new EnvFile(path, new ArrayList<>());
    }

    public Path path() {
        return path;
    }

    /** The value, or {@code null} when the key is absent. */
    public String get(String key) {
        Line line = find(key);
        return line == null ? null : line.value;
    }

    /** Keys in file order. */
    public Set<String> keys() {
        Set<String> keys = new LinkedHashSet<>();
        for (Line line : lines) {
            if (line.key != null) {
                keys.add(line.key);
            }
        }
        return Collections.unmodifiableSet(keys);
    }

    /** Replaces the value in place, or appends {@code KEY=VALUE} when the key is new. */
    public void set(String key, String value) {
        Objects.requireNonNull(key, "key");
        String safeValue = value == null ? "" : value.trim();
        if (key.isBlank() || key.contains("=") || key.contains("#")
                || containsLineBreak(key) || containsLineBreak(safeValue)) {
            throw new IllegalArgumentException("Invalid .env entry: " + key);
        }

        Line existing = find(key);
        Line updated = new Line(key + "=" + safeValue, key, safeValue);
        if (existing == null) {
            lines.add(updated);
        } else if (!safeValue.equals(existing.value)) {
            lines.set(lines.indexOf(existing), updated);
        }
    }

    /** Appends a {@code # text} comment line. */
    public void addComment(String text) {
        if (containsLineBreak(text)) {
            throw new IllegalArgumentException("Comment must be a single line");
        }
        lines.add(new Line("# " + text, null, null));
    }

    /** Removes the key's line, if present. */
    public void remove(String key) {
        lines.removeIf(line -> key.equals(line.key));
    }

    /** Writes the file as UTF-8, via a temp file so a failed write never truncates it. */
    public void save() throws IOException {
        StringBuilder text = new StringBuilder();
        for (Line line : lines) {
            text.append(line.raw).append(System.lineSeparator());
        }

        Path absolute = path.toAbsolutePath();
        Path temp = absolute.resolveSibling(absolute.getFileName() + ".tmp");
        Files.writeString(temp, text, StandardCharsets.UTF_8);
        Files.move(temp, absolute, StandardCopyOption.REPLACE_EXISTING);
    }

    private Line find(String key) {
        for (Line line : lines) {
            if (key.equals(line.key)) {
                return line;
            }
        }
        return null;
    }

    private static boolean containsLineBreak(String value) {
        return value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0;
    }

    private static final class Line {
        final String raw;
        final String key;
        final String value;

        Line(String raw, String key, String value) {
            this.raw = raw;
            this.key = key;
            this.value = value;
        }
    }
}
