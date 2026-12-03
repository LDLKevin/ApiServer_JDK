package com.eitc.apiserver.gui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.function.BooleanSupplier;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.DefaultCellEditor;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

import com.eitc.apiserver.core.RouteRegistry;
import com.eitc.apiserver.core.config.AppConfig;
import com.eitc.apiserver.core.config.ConfigIni;
import com.eitc.apiserver.core.config.ConnectionSettings;
import com.eitc.apiserver.core.config.EnvFile;
import com.eitc.apiserver.core.config.SecretCipher;
import com.eitc.apiserver.core.db.Databases;

/**
 * "設定" tab: a form over {@code .env}. Saving updates values in place and keeps
 * comments and unknown keys; the server picks changes up on its next start.
 *
 * <p>Passwords are shown decrypted (masked) and saved as {@code ENC(...)}. An unchanged
 * password keeps its existing ciphertext, so saving does not rewrite it every time.
 *
 * <p>{@code API_CATEGORIES} is a set of check boxes, one per category in {@code Routes.java},
 * so only categories that exist can be saved.
 */
final class SettingsPanel extends JPanel {

    private static final long serialVersionUID = 1L;
    private static final String[] COLUMNS = {"連線名稱", "Config.ini 段落", "帳號", "密碼"};
    private static final int COL_NAME = 0;
    private static final int COL_SECTION = 1;
    private static final int COL_USERNAME = 2;
    private static final int COL_PASSWORD = 3;

    private final transient BooleanSupplier serverRunning;
    private final Path envPath = AppConfig.defaultEnvPath();

    private final JLabel envPathLabel = new JLabel();
    private final JLabel envStatusLabel = new JLabel();
    private final JLabel secretStatusLabel = new JLabel();
    /** Category → its check box, one per category declared in Routes.java. */
    private final Map<String, JCheckBox> categoryBoxes = new LinkedHashMap<>();
    private final JLabel categoryWarningLabel = new JLabel(" ");
    /** Connection name → password exactly as stored in .env when last loaded. */
    private final Map<String, String> storedPasswords = new HashMap<>();
    /** Connection name → that password decrypted. */
    private final Map<String, String> loadedPasswords = new HashMap<>();
    private final JTextField configIniField = new JTextField();
    private final JLabel sectionsLabel = new JLabel(" ");
    private final DefaultTableModel connectionModel = new DefaultTableModel(COLUMNS, 0);
    private final JTable connectionTable = new JTable(connectionModel);
    private final JComboBox<String> sectionEditor = new JComboBox<>();
    private final JSpinner portSpinner = spinner(AppConfig.SERVER_PORT);
    private final JTextField logDirField = new JTextField();
    private final JComboBox<String> logLevelBox =
            new JComboBox<>(AppConfig.LOG_LEVELS.toArray(new String[0]));
    private final JTextField maxFileSizeField = new JTextField();
    private final JSpinner maxHistorySpinner = spinner(AppConfig.LOG_MAX_HISTORY_DAYS);
    private final JTextField totalSizeCapField = new JTextField();
    private final JSpinner threadPoolSpinner = spinner(AppConfig.SERVER_THREAD_POOL_SIZE);
    private final JTextField maxFormSizeField = new JTextField();
    private final JTextField maxJsonSizeField = new JTextField();
    private final JTextField maxMultipartSizeField = new JTextField();
    private final JButton saveButton = new JButton("存檔");

    SettingsPanel(BooleanSupplier serverRunning) {
        super(new BorderLayout(8, 8));
        this.serverRunning = serverRunning;
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        buildLayout();
        reload();
    }

    /** Whether {@code .env} exists. */
    boolean envFileExists() {
        return Files.exists(envPath);
    }

    // ---- layout ----------------------------------------------------------------

    private void buildLayout() {
        envPathLabel.setText(".env 位置：" + envPath);
        JPanel header = new JPanel();
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.add(envPathLabel);
        header.add(envStatusLabel);
        secretStatusLabel.setForeground(new java.awt.Color(180, 40, 40));
        header.add(secretStatusLabel);

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.add(buildCategoryPanel());
        form.add(buildDbFilePanel());
        form.add(buildConnectionPanel());
        form.add(buildServerAndLogPanel());
        form.add(buildRequestPanel());

        JButton reloadButton = new JButton("重新載入");
        reloadButton.addActionListener(event -> reload());
        saveButton.addActionListener(event -> save());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.add(reloadButton);
        buttons.add(saveButton);

        add(header, BorderLayout.NORTH);
        JPanel formTop = new JPanel(new BorderLayout()); // keeps sections at natural height
        formTop.add(form, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(formTop);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll, BorderLayout.CENTER);
        add(buttons, BorderLayout.SOUTH);
    }

    private JPanel buildCategoryPanel() {
        JPanel boxes = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        for (String category : RouteRegistry.declaredCategories()) {
            JCheckBox box = new JCheckBox(category);
            categoryBoxes.put(category, box);
            boxes.add(box);
        }
        categoryWarningLabel.setForeground(new java.awt.Color(180, 40, 40));

        JPanel panel = titled("開放分類（API_CATEGORIES）", new BorderLayout(4, 4));
        panel.add(boxes, BorderLayout.NORTH);
        panel.add(new JLabel("本程序只開放勾選分類的 API，其他分類一律回 404。"
                + "每個 WAF 入口一個資料夾、一份 .env，只勾該入口的分類。"), BorderLayout.CENTER);
        panel.add(categoryWarningLabel, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel buildDbFilePanel() {
        JButton browse = new JButton("瀏覽…");
        browse.addActionListener(event -> chooseFile(configIniField, false));
        JButton read = new JButton("讀取 Config.ini");
        read.addActionListener(event -> loadSections(true));

        JPanel row = new JPanel(new BorderLayout(6, 0));
        row.add(new JLabel("Config.ini 路徑："), BorderLayout.WEST);
        row.add(configIniField, BorderLayout.CENTER);
        JPanel rowButtons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        rowButtons.add(browse);
        rowButtons.add(read);
        row.add(rowButtons, BorderLayout.EAST);

        JPanel panel = titled("DB 設定檔（DBA 維護，提供 IP / PORT / SID）", new BorderLayout(4, 4));
        panel.add(row, BorderLayout.NORTH);
        panel.add(sectionsLabel, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel buildConnectionPanel() {
        connectionTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        connectionTable.setRowHeight(connectionTable.getRowHeight() + 4);
        connectionTable.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        sectionEditor.setEditable(true);
        connectionTable.getColumnModel().getColumn(COL_SECTION)
                .setCellEditor(new DefaultCellEditor(sectionEditor));
        connectionTable.getColumnModel().getColumn(COL_PASSWORD)
                .setCellEditor(new DefaultCellEditor(new JPasswordField()));
        connectionTable.getColumnModel().getColumn(COL_PASSWORD)
                .setCellRenderer(new MaskedRenderer());

        JButton add = new JButton("新增");
        add.addActionListener(event -> connectionModel.addRow(new Object[] {"", "", "", ""}));
        JButton remove = new JButton("刪除");
        remove.addActionListener(event -> removeSelectedConnection());
        JButton test = new JButton("測試連線");
        test.addActionListener(event -> testSelectedConnection());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        buttons.add(add);
        buttons.add(remove);
        buttons.add(test);
        buttons.add(new JLabel("連線名稱只能用大寫英數字，至少要有 DEFAULT。"));

        JScrollPane scroll = new JScrollPane(connectionTable);
        scroll.setPreferredSize(new java.awt.Dimension(600, 130));

        JPanel panel = titled("連線（DB_<名稱>_SECTION / USERNAME / PASSWORD）", new BorderLayout(4, 4));
        panel.add(scroll, BorderLayout.CENTER);
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel buildServerAndLogPanel() {
        portSpinner.setEditor(new JSpinner.NumberEditor(portSpinner, "#"));
        JButton browseLogDir = new JButton("瀏覽…");
        browseLogDir.addActionListener(event -> chooseFile(logDirField, true));
        JPanel logDirRow = new JPanel(new BorderLayout(6, 0));
        logDirRow.add(logDirField, BorderLayout.CENTER);
        logDirRow.add(browseLogDir, BorderLayout.EAST);

        JPanel panel = titled("Server 與 Log", new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(3, 6, 3, 6);
        c.anchor = GridBagConstraints.WEST;
        addRow(panel, c, 0, "Port：", portSpinner, "GUI 啟動時使用；CLI 帶參數時以參數為準");
        addRow(panel, c, 1, "Log 目錄：", logDirRow, "相對路徑以工作目錄為準");
        addRow(panel, c, 2, "Log 等級：", logLevelBox, "");
        addRow(panel, c, 3, "單檔大小上限：", maxFileSizeField, example(AppConfig.LOG_MAX_FILE_SIZE) + "；超過時同一天切新檔");
        addRow(panel, c, 4, "保留天數：", maxHistorySpinner, "超過自動刪除");
        addRow(panel, c, 5, "總容量上限：", totalSizeCapField, example(AppConfig.LOG_TOTAL_SIZE_CAP) + "；每條路由各自計算");
        return panel;
    }

    private JPanel buildRequestPanel() {
        JPanel panel = titled("請求處理（超過上限回 413；內容放在記憶體，上限 1GB）", new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(3, 6, 3, 6);
        c.anchor = GridBagConstraints.WEST;
        addRow(panel, c, 0, "執行緒數：", threadPoolSpinner, "同時處理的請求數，超過的排隊");
        addRow(panel, c, 1, "form 上限：", maxFormSizeField, example(AppConfig.REQUEST_MAX_FORM_SIZE));
        addRow(panel, c, 2, "JSON 上限：", maxJsonSizeField, example(AppConfig.REQUEST_MAX_JSON_SIZE));
        addRow(panel, c, 3, "multipart 上限：", maxMultipartSizeField,
                example(AppConfig.REQUEST_MAX_MULTIPART_SIZE) + "；整個上傳請求，含所有檔案");
        return panel;
    }

    private static void addRow(JPanel panel, GridBagConstraints c, int row, String label,
            Component field, String hint) {
        c.gridy = row;
        c.gridx = 0;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        panel.add(new JLabel(label), c);
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        panel.add(field, c);
        c.gridx = 2;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        panel.add(new JLabel(hint), c);
    }

    private static JPanel titled(String title, java.awt.LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder(title),
                BorderFactory.createEmptyBorder(4, 4, 4, 4)));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        return panel;
    }

    // ---- load ------------------------------------------------------------------

    /** Re-reads {@code .env} into the form, discarding unsaved edits. */
    void reload() {
        stopEditing();
        EnvFile env;
        try {
            env = EnvFile.load(envPath);
            envStatusLabel.setText("已載入。修改後請按「存檔」，重新啟動 Server 後生效。");
            saveButton.setEnabled(true);
        } catch (NoSuchFileException exception) {
            env = EnvFile.empty(envPath);
            envStatusLabel.setText("尚未建立 .env：請填寫以下設定後按「存檔」。");
            saveButton.setEnabled(true);
        } catch (Exception exception) {
            envStatusLabel.setText("無法解析 .env，請先手動修正檔案後按「重新載入」：" + exception.getMessage());
            saveButton.setEnabled(false);
            return;
        }

        List<String> selected = AppConfig.splitCategories(env.get(AppConfig.API_CATEGORIES));
        for (Map.Entry<String, JCheckBox> entry : categoryBoxes.entrySet()) {
            entry.getValue().setSelected(selected.contains(entry.getKey()));
        }
        List<String> unknown = new ArrayList<>(selected);
        unknown.removeAll(categoryBoxes.keySet());
        categoryWarningLabel.setText(unknown.isEmpty() ? " "
                : ".env 列了 Routes.java 中不存在的分類：" + String.join("、", unknown)
                        + "，存檔時會移除。");

        configIniField.setText(orDefault(env.get(AppConfig.CONFIG_INI_PATH),
                AppConfig.SUGGESTED_CONFIG_INI_PATH));

        connectionModel.setRowCount(0);
        storedPasswords.clear();
        loadedPasswords.clear();
        List<String> undecryptable = new ArrayList<>();
        List<String> names = AppConfig.connectionNames(env);
        if (names.isEmpty()) {
            names = List.of(AppConfig.DEFAULT_CONNECTION);
        }
        for (String name : names) {
            String prefix = "DB_" + name + "_";
            String stored = orDefault(env.get(prefix + "PASSWORD"), "");
            String password;
            try {
                password = SecretCipher.reveal(stored);
            } catch (IllegalStateException exception) {
                password = "";
                undecryptable.add(prefix + "PASSWORD");
            }
            storedPasswords.put(name, stored);
            loadedPasswords.put(name, password);
            connectionModel.addRow(new Object[] {name,
                    orDefault(env.get(prefix + "SECTION"), ""),
                    orDefault(env.get(prefix + "USERNAME"), ""),
                    password});
        }
        showSecretStatus(AppConfig.plaintextSecretKeys(env), undecryptable);

        portSpinner.setValue(AppConfig.intOrDefault(env, AppConfig.SERVER_PORT));
        logDirField.setText(AppConfig.valueOrDefault(env, AppConfig.LOG_DIR));
        logLevelBox.setSelectedItem(AppConfig.valueOrDefault(env, AppConfig.LOG_LEVEL).toUpperCase(Locale.ROOT));
        maxFileSizeField.setText(AppConfig.valueOrDefault(env, AppConfig.LOG_MAX_FILE_SIZE));
        maxHistorySpinner.setValue(AppConfig.intOrDefault(env, AppConfig.LOG_MAX_HISTORY_DAYS));
        totalSizeCapField.setText(AppConfig.valueOrDefault(env, AppConfig.LOG_TOTAL_SIZE_CAP));
        threadPoolSpinner.setValue(AppConfig.intOrDefault(env, AppConfig.SERVER_THREAD_POOL_SIZE));
        maxFormSizeField.setText(AppConfig.valueOrDefault(env, AppConfig.REQUEST_MAX_FORM_SIZE));
        maxJsonSizeField.setText(AppConfig.valueOrDefault(env, AppConfig.REQUEST_MAX_JSON_SIZE));
        maxMultipartSizeField.setText(AppConfig.valueOrDefault(env, AppConfig.REQUEST_MAX_MULTIPART_SIZE));

        loadSections(false);
    }

    /** Reads section names from Config.ini in the background for the section drop-down. */
    private void loadSections(boolean reportErrors) {
        String text = configIniField.getText().trim();
        if (text.isEmpty()) {
            return;
        }
        sectionsLabel.setText("讀取 Config.ini 中…");

        new SwingWorker<List<String>, Void>() {
            @Override
            protected List<String> doInBackground() {
                return ConfigIni.load(resolveConfigIni(text)).sectionNames();
            }

            @Override
            protected void done() {
                try {
                    List<String> sections = get();
                    sectionEditor.removeAllItems();
                    for (String section : sections) {
                        sectionEditor.addItem(section);
                    }
                    sectionsLabel.setText("Config.ini 共 " + sections.size() + " 個段落："
                            + String.join(", ", sections));
                } catch (Exception exception) {
                    String message = rootMessage(exception);
                    sectionsLabel.setText("無法讀取 Config.ini：" + message);
                    if (reportErrors) {
                        showError("無法讀取 Config.ini：\n" + message);
                    }
                }
            }
        }.execute();
    }

    // ---- save ------------------------------------------------------------------

    private void save() {
        stopEditing();
        EnvFile env;
        try {
            env = Files.exists(envPath) ? EnvFile.load(envPath) : newEnvFile();
            applyForm(env);
            AppConfig.from(env); // same validation as server start
            env.save();
        } catch (Exception exception) {
            showError("無法存檔：\n" + exception.getMessage());
            return;
        }

        reload();
        JOptionPane.showMessageDialog(this,
                serverRunning.getAsBoolean()
                        ? "已存檔。Server 正在執行，需重新啟動 Server 後才會生效。"
                        : "已存檔，下次啟動 Server 時生效。",
                "設定", JOptionPane.INFORMATION_MESSAGE);
    }

    private EnvFile newEnvFile() {
        EnvFile env = EnvFile.empty(envPath);
        env.addComment("由 API Server 管理工具產生。欄位說明見 .env.example。含密碼，請勿提交進 git。");
        return env;
    }

    private void applyForm(EnvFile env) {
        List<String> categories = new ArrayList<>();
        for (Map.Entry<String, JCheckBox> entry : categoryBoxes.entrySet()) {
            if (entry.getValue().isSelected()) {
                categories.add(entry.getKey());
            }
        }
        if (categories.isEmpty()) {
            throw new IllegalArgumentException("請至少勾選一個開放分類");
        }
        env.set(AppConfig.API_CATEGORIES, String.join(",", categories));
        env.set(AppConfig.CONFIG_INI_PATH, configIniField.getText());

        List<String> names = new ArrayList<>();
        for (int row = 0; row < connectionModel.getRowCount(); row++) {
            String name = cell(row, COL_NAME).toUpperCase(Locale.ROOT);
            if (!AppConfig.isValidConnectionName(name)) {
                throw new IllegalArgumentException("第 " + (row + 1) + " 列的連線名稱無效（只能用大寫英數字）：" + name);
            }
            if (names.contains(name)) {
                throw new IllegalArgumentException("連線名稱重複：" + name);
            }
            names.add(name);
            String prefix = "DB_" + name + "_";
            env.set(prefix + "SECTION", cell(row, COL_SECTION));
            env.set(prefix + "USERNAME", cell(row, COL_USERNAME));
            env.set(prefix + "PASSWORD", passwordToStore(name, cell(row, COL_PASSWORD)));
        }
        for (String removed : AppConfig.connectionNames(env)) {
            if (!names.contains(removed)) {
                env.remove("DB_" + removed + "_SECTION");
                env.remove("DB_" + removed + "_USERNAME");
                env.remove("DB_" + removed + "_PASSWORD");
            }
        }

        env.set(AppConfig.SERVER_PORT, String.valueOf(portSpinner.getValue()));
        env.set(AppConfig.LOG_DIR, logDirField.getText());
        env.set(AppConfig.LOG_LEVEL, String.valueOf(logLevelBox.getSelectedItem()));
        env.set(AppConfig.LOG_MAX_FILE_SIZE, maxFileSizeField.getText());
        env.set(AppConfig.LOG_MAX_HISTORY_DAYS, String.valueOf(maxHistorySpinner.getValue()));
        env.set(AppConfig.LOG_TOTAL_SIZE_CAP, totalSizeCapField.getText());
        env.set(AppConfig.SERVER_THREAD_POOL_SIZE, String.valueOf(threadPoolSpinner.getValue()));
        env.set(AppConfig.REQUEST_MAX_FORM_SIZE, maxFormSizeField.getText());
        env.set(AppConfig.REQUEST_MAX_JSON_SIZE, maxJsonSizeField.getText());
        env.set(AppConfig.REQUEST_MAX_MULTIPART_SIZE, maxMultipartSizeField.getText());
    }

    /** Keeps the stored ciphertext when the password is unchanged; encrypts anything else. */
    private String passwordToStore(String name, String password) {
        if (password.isEmpty()) {
            return "";
        }
        String stored = storedPasswords.get(name);
        if (SecretCipher.isEncrypted(stored) && password.equals(loadedPasswords.get(name))) {
            return stored;
        }
        return SecretCipher.encrypt(password);
    }

    private void showSecretStatus(List<String> plaintext, List<String> undecryptable) {
        List<String> messages = new ArrayList<>();
        if (!undecryptable.isEmpty()) {
            messages.add("無法解密 " + String.join("、", undecryptable) + "，請重新輸入密碼後存檔。");
        }
        if (!plaintext.isEmpty()) {
            messages.add(String.join("、", plaintext) + " 尚未加密，按「存檔」即可加密。");
        }
        secretStatusLabel.setText(messages.isEmpty() ? " " : String.join(" ", messages));
    }

    // ---- connection actions ----------------------------------------------------

    private void removeSelectedConnection() {
        stopEditing();
        int row = connectionTable.getSelectedRow();
        if (row < 0) {
            showError("請先選擇要刪除的連線");
            return;
        }
        connectionModel.removeRow(row);
    }

    private void testSelectedConnection() {
        stopEditing();
        int row = connectionTable.getSelectedRow();
        if (row < 0) {
            showError("請先選擇要測試的連線");
            return;
        }
        ConnectionSettings settings = new ConnectionSettings(cell(row, COL_NAME),
                cell(row, COL_SECTION), cell(row, COL_USERNAME), cell(row, COL_PASSWORD));
        String configIniText = configIniField.getText().trim();
        setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR));

        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                return Databases.testConnection(resolveConfigIni(configIniText), settings);
            }

            @Override
            protected void done() {
                setCursor(null);
                try {
                    String url = get();
                    JOptionPane.showMessageDialog(SettingsPanel.this,
                            "連線 " + settings.name() + " 成功：\n" + url, "測試連線",
                            JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception exception) {
                    showError("連線 " + settings.name() + " 失敗：\n" + rootMessage(exception));
                }
            }
        }.execute();
    }

    // ---- helpers ---------------------------------------------------------------

    private Path resolveConfigIni(String text) {
        Path path = Paths.get(text);
        return path.isAbsolute() ? path : envPath.getParent().resolve(path);
    }

    private void chooseFile(JTextField target, boolean directories) {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileSelectionMode(directories
                ? JFileChooser.DIRECTORIES_ONLY : JFileChooser.FILES_ONLY);
        String current = target.getText().trim();
        if (!current.isEmpty()) {
            File file = new File(current);
            chooser.setCurrentDirectory(file.isDirectory() ? file : file.getParentFile());
        }
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            target.setText(chooser.getSelectedFile().getAbsolutePath());
        }
    }

    private void stopEditing() {
        if (connectionTable.isEditing()) {
            connectionTable.getCellEditor().stopCellEditing();
        }
    }

    private String cell(int row, int column) {
        Object value = connectionModel.getValueAt(row, column);
        return value == null ? "" : value.toString().trim();
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "設定", JOptionPane.ERROR_MESSAGE);
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current instanceof java.util.concurrent.ExecutionException
                && current.getCause() != null) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null || message.isBlank() ? current.getClass().getSimpleName() : message;
    }

    private static String orDefault(String value, String defaultValue) {
        return value == null || value.isEmpty() ? defaultValue : value;
    }

    /** A spinner over the key's range in {@link AppConfig}, starting at its default. */
    private static JSpinner spinner(String key) {
        AppConfig.IntRange range = AppConfig.intRange(key);
        return new JSpinner(new SpinnerNumberModel(
                Integer.parseInt(AppConfig.defaultValue(key)), range.min(), range.max(), 1));
    }

    private static String example(String key) {
        return "例如 " + AppConfig.defaultValue(key);
    }

    /** Shows passwords as dots. */
    private static final class MaskedRenderer extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        protected void setValue(Object value) {
            String text = value == null ? "" : value.toString();
            super.setValue(text.isEmpty() ? "" : "●".repeat(Math.min(text.length(), 12)));
        }
    }
}
