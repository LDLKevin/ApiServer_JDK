package com.eitc.apiserver.gui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.ExecutionException;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;

import com.eitc.apiserver.core.ApiHttpServer;
import com.eitc.apiserver.core.RequestLog;
import com.eitc.apiserver.core.ServerEventListener;
import com.eitc.apiserver.core.config.AppConfig;

/**
 * Desktop control panel for starting, stopping and monitoring the API Server.
 *
 * <p>Production runs one GUI per WAF entry, each from its own folder, so the window title
 * and the Server tab show the jar's file name, the served categories and the port: enough
 * to tell the windows apart and to spot a process started from the wrong folder.
 */
public final class ServerFrame extends JFrame implements ServerEventListener {

    private static final long serialVersionUID = 1L;
    private static final int MAX_LOG_CHARACTERS = 100_000;
    private static final Color RUNNING_COLOR = new Color(25, 125, 55);
    private static final Color STOPPED_COLOR = new Color(165, 45, 45);
    private static final Color CATEGORY_COLOR = new Color(20, 70, 160);
    private static final String APP_NAME = applicationName();

    private final ApiHttpServer server;
    private final JTextField ipField = new JTextField();
    private final JSpinner portSpinner = new JSpinner(
            new SpinnerNumberModel(AppConfig.readServerPortOrDefault(), 1, 65_535, 1));
    private final JLabel statusLabel = new JLabel();
    private final JLabel categoriesLabel = new JLabel();
    private final JButton startButton = new JButton("啟動 Server");
    private final JButton stopButton = new JButton("停止 Server");
    private final JButton clearLogButton = new JButton("清除紀錄");
    private final JTextArea logArea = new JTextArea();
    private final JTabbedPane tabs = new JTabbedPane();
    private final SettingsPanel settingsPanel;

    public ServerFrame() {
        super(APP_NAME);
        server = new ApiHttpServer(this);
        settingsPanel = new SettingsPanel(server::isRunning, savedPort -> {
            if (!server.isRunning()) {
                portSpinner.setValue(savedPort);
            }
        });

        configureWindow();
        configureComponents();
        buildLayout();
        registerActions();
        updateControls(false, false);

        if (!settingsPanel.envFileExists()) {
            tabs.setSelectedComponent(settingsPanel);
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this,
                    "找不到設定檔 .env：\n" + AppConfig.defaultEnvPath()
                            + "\n\n請在「設定」分頁填寫連線資訊後按「存檔」，密碼會自動加密。",
                    "尚未設定", JOptionPane.INFORMATION_MESSAGE));
        }
    }

    private void configureWindow() {
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(820, 600));
        setSize(980, 720);
        setLocationRelativeTo(null);
    }

    private void configureComponents() {
        ipField.setText(findLocalIpv4Addresses());
        ipField.setEditable(false);
        ipField.setToolTipText("Server 監聽所有網路介面；此處列出可連線的本機 IPv4");

        JSpinner.NumberEditor portEditor = new JSpinner.NumberEditor(portSpinner, "#");
        portSpinner.setEditor(portEditor);

        statusLabel.setFont(statusLabel.getFont().deriveFont(Font.BOLD));
        categoriesLabel.setFont(categoriesLabel.getFont().deriveFont(Font.BOLD, 20f));
        categoriesLabel.setToolTipText("本程序開放的分類（.env 的 API_CATEGORIES）");

        logArea.setEditable(false);
        logArea.setLineWrap(true);
        logArea.setWrapStyleWord(true);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
    }

    private void buildLayout() {
        JPanel serverPanel = new JPanel(new GridBagLayout());
        serverPanel.setBorder(BorderFactory.createTitledBorder("Server 設定"));
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.insets = new Insets(5, 6, 5, 6);
        constraints.anchor = GridBagConstraints.WEST;

        addSettingRow(serverPanel, constraints, 0, "本機 IP：", ipField);
        addSettingRow(serverPanel, constraints, 1, "監聽範圍：",
                new JLabel("所有網路介面 (0.0.0.0)"));
        addSettingRow(serverPanel, constraints, 2, "Port：", portSpinner);
        addSettingRow(serverPanel, constraints, 3, "開放分類：", categoriesLabel);
        addSettingRow(serverPanel, constraints, 4, "狀態：", statusLabel);

        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttonPanel.add(startButton);
        buttonPanel.add(stopButton);
        constraints.gridx = 1;
        constraints.gridy = 5;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        serverPanel.add(buttonPanel, constraints);

        JPanel logPanel = new JPanel(new BorderLayout(5, 5));
        logPanel.setBorder(BorderFactory.createTitledBorder("Request / Response Log"));
        logPanel.add(new JScrollPane(logArea), BorderLayout.CENTER);

        JPanel logButtonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        logButtonPanel.add(clearLogButton);
        logPanel.add(logButtonPanel, BorderLayout.SOUTH);

        JPanel serverTab = new JPanel(new BorderLayout(10, 10));
        serverTab.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        serverTab.add(serverPanel, BorderLayout.NORTH);
        serverTab.add(logPanel, BorderLayout.CENTER);

        tabs.addTab("Server", serverTab);
        tabs.addTab("設定", settingsPanel);
        setLayout(new BorderLayout());
        add(tabs, BorderLayout.CENTER);
    }

    private static void addSettingRow(JPanel panel, GridBagConstraints constraints,
            int row, String label, java.awt.Component component) {
        constraints.gridx = 0;
        constraints.gridy = row;
        constraints.weightx = 0;
        constraints.fill = GridBagConstraints.NONE;
        panel.add(new JLabel(label), constraints);

        constraints.gridx = 1;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        panel.add(component, constraints);
    }

    private void registerActions() {
        startButton.addActionListener(event -> startServer());
        stopButton.addActionListener(event -> stopServer(false));
        clearLogButton.addActionListener(event -> logArea.setText(""));

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                closeWindow();
            }
        });
    }

    private void startServer() {
        if (!settingsPanel.envFileExists()) {
            tabs.setSelectedComponent(settingsPanel);
            showError("尚未建立設定檔 .env，請先在「設定」分頁填寫並存檔。");
            return;
        }

        final int requestedPort;

        try {
            portSpinner.commitEdit();
            requestedPort = ((Number) portSpinner.getValue()).intValue();
        } catch (Exception exception) {
            showError("Port 必須是 1 到 65535 之間的數字");
            return;
        }

        updateControls(false, true);
        appendLog("[System] 正在啟動 Server，Port " + requestedPort + "...");

        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                server.start(requestedPort);
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    updateControls(true, false);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    updateControls(false, false);
                    showError("啟動作業被中斷");
                } catch (ExecutionException exception) {
                    updateControls(false, false);
                    // Top-level message: config errors already say which file/key is wrong.
                    Throwable cause = exception.getCause() == null
                            ? exception : exception.getCause();
                    appendLog("[System] 啟動失敗：" + safeMessage(cause));
                    showError("無法啟動 API Server：\n" + safeMessage(cause));
                }
            }
        }.execute();
    }

    private void stopServer(final boolean closeAfterStop) {
        updateControls(true, true);
        appendLog("[System] 正在停止 Server...");

        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                server.stop();
                return null;
            }

            @Override
            protected void done() {
                updateControls(false, false);
                if (closeAfterStop) {
                    dispose();
                }
            }
        }.execute();
    }

    private void closeWindow() {
        if (!server.isRunning()) {
            dispose();
            return;
        }

        int choice = JOptionPane.showConfirmDialog(
                this,
                "API Server 正在執行。要停止 Server 並關閉視窗嗎？",
                "確認關閉",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);

        if (choice == JOptionPane.YES_OPTION) {
            stopServer(true);
        }
    }

    private void updateControls(boolean running, boolean busy) {
        List<String> categories = server.getCategories();
        if (running && !categories.isEmpty()) {
            String served = String.join(", ", categories);
            categoriesLabel.setText(served + "　（Port " + server.getPort() + "）");
            categoriesLabel.setForeground(CATEGORY_COLOR);
            setTitle(APP_NAME + " — " + served + " :" + server.getPort());
        } else {
            categoriesLabel.setText("—（Server 未啟動）");
            categoriesLabel.setForeground(STOPPED_COLOR);
            setTitle(APP_NAME);
        }
        statusLabel.setText(running ? "● 執行中" : "● 已停止");
        statusLabel.setForeground(running ? RUNNING_COLOR : STOPPED_COLOR);
        portSpinner.setEnabled(!running && !busy);
        startButton.setEnabled(!running && !busy);
        stopButton.setEnabled(running && !busy);
    }

    @Override
    public void onServerStarted(int port, List<String> categories) {
        runOnEventThread(() -> {
            updateControls(true, false);
            appendLog("[System] API Server 已啟動，Port " + port + "，開放分類："
                    + String.join(", ", categories));
        });
    }

    @Override
    public void onServerStopped() {
        runOnEventThread(() -> {
            updateControls(false, false);
            appendLog("[System] API Server 已停止");
        });
    }

    @Override
    public void onRequest(RequestLog requestLog) {
        runOnEventThread(() -> appendLog(requestLog.toDisplayString()));
    }

    @Override
    public void onServerError(Throwable error) {
        runOnEventThread(() -> appendLog(
                "[Server Error] " + error.getClass().getSimpleName()
                        + ": " + safeMessage(error)));
    }

    private void appendLog(String message) {
        if (!SwingUtilities.isEventDispatchThread()) {
            runOnEventThread(() -> appendLog(message));
            return;
        }

        if (logArea.getDocument().getLength() > 0) {
            logArea.append(System.lineSeparator());
            logArea.append("------------------------------------------------------------");
            logArea.append(System.lineSeparator());
        }
        logArea.append(message);

        Document document = logArea.getDocument();
        int excessCharacters = document.getLength() - MAX_LOG_CHARACTERS;
        if (excessCharacters > 0) {
            try {
                document.remove(0, excessCharacters);
            } catch (BadLocationException exception) {
                // A later append will enforce the limit again.
            }
        }
        logArea.setCaretPosition(document.getLength());
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(
                this, message, "API Server 錯誤", JOptionPane.ERROR_MESSAGE);
    }

    private static void runOnEventThread(Runnable action) {
        if (SwingUtilities.isEventDispatchThread()) {
            action.run();
        } else {
            SwingUtilities.invokeLater(action);
        }
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        return message == null || message.trim().isEmpty()
                ? error.getClass().getSimpleName()
                : message;
    }

    /** The jar's file name without {@code .jar} (e.g. 關貿ApiServer), or "ApiServer" outside a jar. */
    private static String applicationName() {
        try {
            CodeSource source = ServerFrame.class.getProtectionDomain().getCodeSource();
            if (source != null && source.getLocation() != null) {
                Path location = Paths.get(source.getLocation().toURI());
                Path fileName = location.getFileName();
                String name = fileName == null ? "" : fileName.toString();
                if (name.toLowerCase(java.util.Locale.ROOT).endsWith(".jar") && name.length() > 4) {
                    return name.substring(0, name.length() - 4);
                }
            }
        } catch (URISyntaxException | RuntimeException exception) {
            // Fall through to the default name.
        }
        return "ApiServer";
    }

    private static String findLocalIpv4Addresses() {
        List<String> addresses = new ArrayList<>();

        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface networkInterface = interfaces.nextElement();
                if (!networkInterface.isUp() || networkInterface.isLoopback()) {
                    continue;
                }

                Enumeration<InetAddress> interfaceAddresses =
                        networkInterface.getInetAddresses();
                while (interfaceAddresses.hasMoreElements()) {
                    InetAddress address = interfaceAddresses.nextElement();
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()) {
                        addresses.add(address.getHostAddress());
                    }
                }
            }
        } catch (Exception exception) {
            return "無法取得本機 IP";
        }

        if (addresses.isEmpty()) {
            return "127.0.0.1";
        }

        Collections.sort(addresses);
        return String.join(", ", addresses);
    }
}
