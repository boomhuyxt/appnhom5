package com.cinevault.net;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableColumnModel;

/**
 * Form giao diện Java Swing (NetBeans Form) cho Module 4:
 * Gửi Key Giải Mã & Ghi Nhật Ký Truyền Phim qua TCP (CineVault Transfer).
 */
public class TcpKeyLogForm extends javax.swing.JFrame {

    private static final Color COLOR_HEADER_BG = new Color(18, 32, 54);
    private static final Color COLOR_HEADER_SUB = new Color(184, 204, 232);
    private static final Color COLOR_ACCENT_BLUE = new Color(25, 118, 210);
    private static final Color COLOR_GREEN_BG = new Color(220, 245, 228);
    private static final Color COLOR_GREEN_FG = new Color(22, 101, 52);
    private static final Color COLOR_RED_BG = new Color(254, 226, 226);
    private static final Color COLOR_RED_FG = new Color(153, 27, 27);
    private static final Color COLOR_WARN_BG = new Color(254, 243, 199);
    private static final Color COLOR_WARN_FG = new Color(146, 64, 14);
    private static final Color COLOR_LOG_BG = new Color(15, 23, 42);
    private static final Color COLOR_LOG_FG = new Color(226, 232, 240);

    private final Path sharedDirPath = Path.of(TcpKeyLogProtocol.DEFAULT_SHARED_DIR).toAbsolutePath().normalize();
    private final Path logFilePath = Path.of(TcpKeyLogProtocol.DEFAULT_LOG_FILE).toAbsolutePath().normalize();

    private TcpKeyLogServer tcpServer;
    private Path selectedVaultFile;
    private DefaultTableModel logTableModel;
    private Timer logWatchTimer;
    private long lastObservedLogStamp = -1L;
    private long lastObservedLogSize = -1L;

    public TcpKeyLogForm() {
        initComponents();
        initCustomLogic();
    }

    private void initCustomLogic() {
        setTitle("CineVault Transfer — Module 4: TCP Key & Log Transfer");
        setMinimumSize(new Dimension(1080, 680));
        setSize(1240, 760);
        setLocationRelativeTo(null);

        // Màu sắc & style hiện đại cho Header, nút bấm, khung Live Log
        panelHeader.setBackground(COLOR_HEADER_BG);
        panelHeader.setBorder(new EmptyBorder(12, 18, 12, 18));
        lblTitle.setForeground(Color.WHITE);
        lblSubtitle.setForeground(COLOR_HEADER_SUB);
        lblServerBadge.setOpaque(true);
        lblServerBadge.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(255, 255, 255, 90), 1),
                new EmptyBorder(6, 12, 6, 12)
        ));
        updateServerBadge(false, TcpKeyLogProtocol.DEFAULT_PORT);

        panelClient.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("TCP Client — Gửi Key Giải Mã & Checksum"),
                new EmptyBorder(8, 10, 8, 10)
        ));
        panelServer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("TCP Server — Cổng 9999 & Live Log"),
                new EmptyBorder(8, 10, 8, 10)
        ));
        panelFooter.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(210, 218, 230)),
                new EmptyBorder(6, 14, 6, 14)
        ));

        stylePrimaryButton(btnSendKey, COLOR_ACCENT_BLUE);
        stylePrimaryButton(btnStartServer, new Color(22, 130, 72));
        stylePrimaryButton(btnStopServer, new Color(185, 45, 45));
        btnStopServer.setEnabled(false);
        btnStopServer.setForeground(new Color(100, 100, 100));

        Font mono = new Font(Font.MONOSPACED, Font.PLAIN, 12);
        txtMd5.setFont(mono);
        txtCrc32.setFont(mono);
        txtClientResult.setFont(mono);
        txtLiveLog.setFont(mono);
        txtLiveLog.setBackground(COLOR_LOG_BG);
        txtLiveLog.setForeground(COLOR_LOG_FG);
        txtLiveLog.setCaretColor(Color.WHITE);
        txtServerEvents.setFont(mono);

        lblClientAckBadge.setOpaque(true);
        lblClientAckBadge.setBackground(new Color(235, 241, 248));
        lblClientAckBadge.setForeground(new Color(30, 58, 95));
        lblClientAckBadge.setBorder(new EmptyBorder(6, 10, 6, 10));

        styleStatLabel(lblStatTotal, new Color(235, 241, 248), new Color(30, 58, 95));
        styleStatLabel(lblStatAck, COLOR_GREEN_BG, COLOR_GREEN_FG);
        styleStatLabel(lblStatNack, COLOR_RED_BG, COLOR_RED_FG);
        styleStatLabel(lblStatClients, COLOR_WARN_BG, COLOR_WARN_FG);

        lblLogPath.setText("File log: " + sharedDirPath.getFileName() + "/" + logFilePath.getFileName());
        lblLogPath.setToolTipText(logFilePath.toString());

        // Cấu hình bảng log có cấu trúc (đưa ACK lên trước để thấy ngay không cần cuộn ngang)
        String[] cols = {"Thời gian", "File .vault", "ACK", "Key", "Byte", "CRC32", "MD5", "Client", "Trạng thái / Ghi chú"};
        logTableModel = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        tblLogs.setModel(logTableModel);
        tblLogs.setRowHeight(24);
        tblLogs.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        tblLogs.getTableHeader().setReorderingAllowed(false);

        int[] widths = {128, 108, 50, 110, 56, 72, 120, 108, 280};
        TableColumnModel cm = tblLogs.getColumnModel();
        for (int i = 0; i < widths.length; i++) {
            cm.getColumn(i).setPreferredWidth(widths[i]);
        }
        cm.getColumn(2).setCellRenderer(new AckCellRenderer());

        // Tự tạo thư mục shared_data nếu chưa tồn tại và nạp sẵn log cũ
        try {
            Files.createDirectories(sharedDirPath);
            if (!Files.exists(logFilePath)) {
                Files.createFile(logFilePath);
            }
        } catch (IOException ioe) {
            appendServerEvent("Khong tao duoc thu muc shared_data: " + ioe.getMessage());
        }

        // Kiểm tra nếu file mẫu Teaser_4K.vault đã có sẵn thì tự nạp checksum
        Path existingSample = TcpKeyLogProtocol.resolveSafeSharedFile(sharedDirPath, txtVaultFile.getText());
        if (existingSample != null) {
            loadLocalVaultFile(existingSample, false);
        }

        refreshLogViews(true);
        appendServerEvent("San sang. Thu muc dung chung: " + sharedDirPath);
        appendServerEvent("Nhan 'Khoi dong Server' de mo ServerSocket tai cong " + txtServerPort.getText().trim());
        updateChecksumFieldsEnabled();

        // Theo dõi thay đổi file server_log.txt (hỗ trợ cả khi Server chạy tiến trình CLI riêng)
        logWatchTimer = new Timer(1200, e -> {
            if (chkAutoRefresh.isSelected()) {
                refreshLogViews(false);
            }
        });
        logWatchTimer.start();

        splitMain.setDividerLocation(510);
    }

    private void stylePrimaryButton(JButton btn, Color bg) {
        btn.setBackground(bg);
        btn.setForeground(Color.WHITE);
        btn.setFocusPainted(false);
        btn.setFont(btn.getFont().deriveFont(Font.BOLD));
    }

    private void styleStatLabel(javax.swing.JLabel lbl, Color bg, Color fg) {
        lbl.setOpaque(true);
        lbl.setBackground(bg);
        lbl.setForeground(fg);
        lbl.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(fg.brighter(), 1),
                new EmptyBorder(5, 8, 5, 8)
        ));
    }

    private void updateServerBadge(boolean running, int port) {
        if (running) {
            lblServerBadge.setText("● SERVER: ĐANG LẮNG NGHE :" + port);
            lblServerBadge.setBackground(new Color(22, 163, 74));
            lblServerBadge.setForeground(Color.WHITE);
        } else {
            lblServerBadge.setText("● SERVER: ĐÃ DỪNG");
            lblServerBadge.setBackground(new Color(71, 85, 105));
            lblServerBadge.setForeground(Color.WHITE);
        }
    }

    private void updateChecksumFieldsEnabled() {
        boolean enabled = chkIncludeChecksum.isSelected();
        txtMd5.setEnabled(enabled);
        txtCrc32.setEnabled(enabled);
        btnRecalcChecksum.setEnabled(enabled);
        chkSimulateCorruption.setEnabled(enabled);
        if (!enabled) {
            chkSimulateCorruption.setSelected(false);
        }
    }

    private void updateStatsLabels(TcpKeyLogServer.ServerStats stats) {
        lblStatTotal.setText("Đã nhận: " + stats.totalReceived());
        lblStatAck.setText("ACK: " + stats.totalAck());
        lblStatNack.setText("NACK: " + stats.totalNack());
        lblStatClients.setText("Đang kết nối: " + stats.activeClients());
    }

    private void appendServerEvent(String msg) {
        String line = "[" + TcpKeyLogProtocol.nowTimestamp() + "] " + msg;
        txtServerEvents.append(line + System.lineSeparator());
        txtServerEvents.setCaretPosition(txtServerEvents.getDocument().getLength());
    }

    private void setFooterStatus(String msg) {
        lblFooterStatus.setText(msg);
    }

    private int parsePort(String text, String label) {
        try {
            int p = Integer.parseInt(text.trim());
            if (p < 1 || p > 65535) {
                throw new NumberFormatException();
            }
            return p;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(label + " phải là số nguyên trong khoảng 1–65535.");
        }
    }

    private void loadLocalVaultFile(Path file, boolean notifyUser) {
        try {
            TcpKeyLogProtocol.FileChecksums cs = TcpKeyLogProtocol.computeFileChecksums(file);
            selectedVaultFile = file;
            txtVaultFile.setText(file.getFileName().toString());
            txtFileSize.setText(String.valueOf(cs.sizeBytes()));
            txtMd5.setText(cs.md5Hex());
            txtCrc32.setText(cs.crc32Hex());
            String msg = "Đã nạp file: " + file.getFileName() + " (" + cs.sizeBytes() + " byte) | CRC32=" + cs.crc32Hex();
            setFooterStatus(msg);
            if (notifyUser) {
                lblClientAckBadge.setText("Đã tính Checksum MD5/CRC32 cho " + file.getFileName());
                lblClientAckBadge.setBackground(new Color(219, 234, 254));
                lblClientAckBadge.setForeground(new Color(30, 64, 175));
            }
        } catch (IOException ioe) {
            JOptionPane.showMessageDialog(this,
                    "Không đọc được file .vault:\n" + ioe.getMessage(),
                    "Lỗi đọc file", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void refreshLogViews(boolean force) {
        try {
            if (!Files.exists(logFilePath)) {
                return;
            }
            long stamp = Files.getLastModifiedTime(logFilePath).toMillis();
            long size = Files.size(logFilePath);
            if (!force && stamp == lastObservedLogStamp && size == lastObservedLogSize) {
                return;
            }
            lastObservedLogStamp = stamp;
            lastObservedLogSize = size;

            List<String> lines = Files.readAllLines(logFilePath, java.nio.charset.StandardCharsets.UTF_8);
            StringBuilder rawText = new StringBuilder();
            logTableModel.setRowCount(0);

            int countTotal = 0;
            int countAck = 0;
            int countNack = 0;
            for (String line : lines) {
                if (line.isBlank()) {
                    continue;
                }
                rawText.append(line).append(System.lineSeparator());
                TcpKeyLogProtocol.LogEntry entry = TcpKeyLogProtocol.parseLogLine(line);
                if (entry != null) {
                    countTotal++;
                    if ("ACK".equalsIgnoreCase(entry.ackCode())) {
                        countAck++;
                    } else if ("NACK".equalsIgnoreCase(entry.ackCode())) {
                        countNack++;
                    }
                    logTableModel.addRow(new Object[]{
                        entry.timestamp(),
                        entry.vaultFile(),
                        entry.ackCode(),
                        entry.decryptKey(),
                        entry.fileSize() >= 0 ? entry.fileSize() : "-",
                        entry.crc32(),
                        entry.md5(),
                        entry.clientAddress(),
                        entry.status() + (entry.note().isEmpty() ? "" : " — " + entry.note())
                    });
                }
            }

            txtLiveLog.setText(rawText.toString());
            if (!rawText.isEmpty()) {
                txtLiveLog.setCaretPosition(txtLiveLog.getDocument().getLength());
            }
            if (logTableModel.getRowCount() > 0) {
                int lastRow = logTableModel.getRowCount() - 1;
                tblLogs.scrollRectToVisible(tblLogs.getCellRect(lastRow, 0, true));
            }

            if (tcpServer == null || !tcpServer.isRunning()) {
                updateStatsLabels(new TcpKeyLogServer.ServerStats(countTotal, countAck, countNack, 0));
            }
        } catch (IOException ioe) {
            appendServerEvent("Loi doc file server_log.txt: " + ioe.getMessage());
        }
    }

    private void showClientResult(TcpKeyLogClient.SendResult result) {
        StringBuilder sb = new StringBuilder();
        sb.append("[REQUEST GUI DI]\n").append(result.rawRequest()).append("\n\n");
        sb.append("[RESPONSE TU SERVER]\n")
                .append(result.rawResponse().isEmpty() ? "(khong co phan hoi)" : result.rawResponse())
                .append("\n\n");
        sb.append(String.format(Locale.ROOT,
                "ACK/NACK: %s | Trạng thái: %s | RTT: %.2f ms%n",
                result.ackCode(), result.status(), result.rttMillis()));
        if (!result.md5Hex().isEmpty()) {
            sb.append("MD5 gửi:   ").append(result.md5Hex()).append('\n');
        }
        if (!result.crc32Hex().isEmpty()) {
            sb.append("CRC32 gửi: ").append(result.crc32Hex()).append('\n');
        }
        if (!result.packetCrc32().isEmpty()) {
            sb.append("PKT_CRC32: ").append(result.packetCrc32()).append('\n');
        }
        if (!result.reason().isEmpty()) {
            sb.append("Chi tiết:  ").append(result.reason()).append('\n');
        }
        sb.append("Thông báo: ").append(result.message());
        txtClientResult.setText(sb.toString());
        txtClientResult.setCaretPosition(0);

        lblRtt.setText(String.format(Locale.ROOT, "RTT: %.2f ms", result.rttMillis()));
        if ("ACK".equalsIgnoreCase(result.ackCode())) {
            lblClientAckBadge.setText("✔ " + result.ackCode() + " — " + result.status());
            lblClientAckBadge.setBackground(COLOR_GREEN_BG);
            lblClientAckBadge.setForeground(COLOR_GREEN_FG);
        } else {
            lblClientAckBadge.setText("✖ " + result.ackCode() + " — " + result.status());
            lblClientAckBadge.setBackground(COLOR_RED_BG);
            lblClientAckBadge.setForeground(COLOR_RED_FG);
        }
        setFooterStatus("Client nhận " + result.ackCode() + " (" + result.status() + "): " + result.message());
    }

    private void startTcpServer() {
        try {
            int port = parsePort(txtServerPort.getText(), "Cổng Server");
            tcpServer = new TcpKeyLogServer(port, logFilePath, sharedDirPath);
            tcpServer.addListener(new TcpKeyLogServer.ServerEventListener() {
                @Override
                public void onStateChanged(boolean running, int boundPort) {
                    SwingUtilities.invokeLater(() -> {
                        updateServerBadge(running, boundPort);
                        panelServer.setBorder(BorderFactory.createCompoundBorder(
                                BorderFactory.createTitledBorder("TCP Server — Cổng " + boundPort + " & Live Log"),
                                new EmptyBorder(8, 10, 8, 10)
                        ));
                        btnStartServer.setEnabled(!running);
                        btnStartServer.setForeground(running ? new Color(100, 100, 100) : Color.WHITE);
                        btnStopServer.setEnabled(running);
                        btnStopServer.setForeground(running ? Color.WHITE : new Color(100, 100, 100));
                        txtServerPort.setEnabled(!running);
                        if (running) {
                            txtClientPort.setText(String.valueOf(boundPort));
                        }
                    });
                }

                @Override
                public void onLogRecorded(TcpKeyLogProtocol.LogEntry entry, String formattedLine) {
                    SwingUtilities.invokeLater(() -> {
                        if (chkAutoRefresh.isSelected()) {
                            refreshLogViews(true);
                        }
                        appendServerEvent("Ghi log [" + entry.ackCode() + "/" + entry.status() + "] tu " + entry.clientAddress());
                    });
                }

                @Override
                public void onStatsChanged(TcpKeyLogServer.ServerStats stats) {
                    SwingUtilities.invokeLater(() -> updateStatsLabels(stats));
                }

                @Override
                public void onServerMessage(String message) {
                    SwingUtilities.invokeLater(() -> appendServerEvent(message));
                }
            });
            tcpServer.start();
            setFooterStatus("TCP Server đã khởi động tại cổng " + port);
        } catch (IllegalArgumentException | IOException ex) {
            JOptionPane.showMessageDialog(this,
                    "Không khởi động được TCP Server:\n" + ex.getMessage(),
                    "Lỗi Server", JOptionPane.ERROR_MESSAGE);
            appendServerEvent("Loi khoi dong Server: " + ex.getMessage());
        }
    }

    private void stopTcpServer() {
        if (tcpServer != null) {
            tcpServer.stop();
            setFooterStatus("TCP Server đã dừng.");
        }
    }

    private Path resolveEffectiveLocalVaultFile(String fileName) {
        if (selectedVaultFile != null
                && Files.isRegularFile(selectedVaultFile)
                && selectedVaultFile.getFileName().toString().equals(fileName)) {
            return selectedVaultFile;
        }
        return TcpKeyLogProtocol.resolveSafeSharedFile(sharedDirPath, fileName);
    }

    private void sendKeyFromForm() {
        final String host = txtHost.getText().trim();
        final int port;
        final long fileSize;
        try {
            port = parsePort(txtClientPort.getText(), "Cổng Client");
            fileSize = Long.parseLong(txtFileSize.getText().trim());
            if (fileSize < 0) {
                throw new NumberFormatException();
            }
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this,
                    "Kiểm tra lại cổng TCP (1–65535) và kích thước byte (>= 0).",
                    "Dữ liệu không hợp lệ", JOptionPane.WARNING_MESSAGE);
            return;
        }

        final String fileName = txtVaultFile.getText().trim();
        final String decryptKey = txtDecryptKey.getText();
        final boolean includeChecksum = chkIncludeChecksum.isSelected();
        final boolean simulateCorruption = chkSimulateCorruption.isSelected();
        final String md5Field = txtMd5.getText().trim();
        final String crc32Field = txtCrc32.getText().trim();
        final Path localFile = resolveEffectiveLocalVaultFile(fileName);

        btnSendKey.setEnabled(false);
        lblClientAckBadge.setText("Đang kết nối TCP tới " + host + ":" + port + "...");

        CompletableFuture.supplyAsync(() -> {
            TcpKeyLogClient client = new TcpKeyLogClient(host, port);
            if (localFile != null) {
                return client.sendKeyLog(fileName, decryptKey, fileSize, localFile, includeChecksum, simulateCorruption);
            }
            return client.sendKeyLogWithChecksums(
                    fileName, decryptKey, fileSize, md5Field, crc32Field, includeChecksum, simulateCorruption
            );
        }).whenComplete((result, throwable) -> SwingUtilities.invokeLater(() -> {
            btnSendKey.setEnabled(true);
            if (throwable != null) {
                showClientResult(TcpKeyLogClient.SendResult.error("", throwable.getMessage()));
                return;
            }
            if (includeChecksum && !simulateCorruption && !result.md5Hex().isEmpty()) {
                txtMd5.setText(result.md5Hex());
                txtCrc32.setText(result.crc32Hex());
            }
            showClientResult(result);
            if (chkAutoRefresh.isSelected()) {
                refreshLogViews(true);
            }
        }));
    }

    private void sendConcurrentBatch() {
        final String host = txtHost.getText().trim();
        final int port;
        final long baseSize;
        try {
            port = parsePort(txtClientPort.getText(), "Cổng Client");
            baseSize = Math.max(100L, Long.parseLong(txtFileSize.getText().trim()));
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, "Cổng hoặc kích thước không hợp lệ.", "Lỗi", JOptionPane.WARNING_MESSAGE);
            return;
        }
        final String baseName = txtVaultFile.getText().trim().isEmpty() ? "Teaser_4K.vault" : txtVaultFile.getText().trim();
        final String baseKey = txtDecryptKey.getText().trim().isEmpty() ? "CV-SECRET-2026" : txtDecryptKey.getText().trim();
        final boolean includeChecksum = chkIncludeChecksum.isSelected();
        final Path localFile = resolveEffectiveLocalVaultFile(baseName);

        btnSendConcurrent.setEnabled(false);
        lblClientAckBadge.setText("Đang gửi đồng thời 5 Client TCP...");

        CompletableFuture.supplyAsync(() -> {
            AtomicInteger okCount = new AtomicInteger();
            AtomicInteger failCount = new AtomicInteger();
            List<CompletableFuture<TcpKeyLogClient.SendResult>> tasks = new ArrayList<>();
            long start = System.nanoTime();
            for (int i = 1; i <= 5; i++) {
                final int idx = i;
                tasks.add(CompletableFuture.supplyAsync(() -> {
                    TcpKeyLogClient client = new TcpKeyLogClient(host, port);
                    String name = (localFile != null) ? baseName : ("Batch" + idx + "_" + baseName);
                    String key = baseKey + "-C" + idx;
                    TcpKeyLogClient.SendResult res = (localFile != null)
                            ? client.sendKeyLog(name, key, baseSize, localFile, includeChecksum, false)
                            : client.sendKeyLogWithChecksums(name, key, baseSize + idx * 100L, "", "", includeChecksum, false);
                    if (res.success()) {
                        okCount.incrementAndGet();
                    } else {
                        failCount.incrementAndGet();
                    }
                    return res;
                }));
            }
            CompletableFuture.allOf(tasks.toArray(new CompletableFuture[0])).join();
            double totalMs = (System.nanoTime() - start) / 1_000_000.0;
            StringBuilder sb = new StringBuilder();
            sb.append(String.format(Locale.ROOT,
                    "=== KẾT QUẢ GỬI ĐỒNG THỜI 5 CLIENT (%.2f ms) ===%nACK: %d | NACK/Lỗi: %d%n%n",
                    totalMs, okCount.get(), failCount.get()));
            for (int i = 0; i < tasks.size(); i++) {
                TcpKeyLogClient.SendResult r = tasks.get(i).join();
                sb.append("Client #").append(i + 1).append(": ")
                        .append(r.ackCode()).append(" (").append(r.status()).append(") | ")
                        .append(String.format(Locale.ROOT, "%.2f ms", r.rttMillis()))
                        .append('\n');
            }
            return new Object[]{okCount.get(), failCount.get(), sb.toString()};
        }).whenComplete((arr, err) -> SwingUtilities.invokeLater(() -> {
            btnSendConcurrent.setEnabled(true);
            if (err != null) {
                txtClientResult.setText("Lỗi gửi đồng thời: " + err.getMessage());
                return;
            }
            int ok = (Integer) arr[0];
            int fail = (Integer) arr[1];
            txtClientResult.setText((String) arr[2]);
            txtClientResult.setCaretPosition(0);
            lblClientAckBadge.setText("Batch 5 Client: ACK=" + ok + " / Lỗi=" + fail);
            lblClientAckBadge.setBackground(fail == 0 ? COLOR_GREEN_BG : COLOR_WARN_BG);
            lblClientAckBadge.setForeground(fail == 0 ? COLOR_GREEN_FG : COLOR_WARN_FG);
            refreshLogViews(true);
            setFooterStatus("Hoàn tất gửi đồng thời 5 Client TCP (ACK=" + ok + ", Lỗi=" + fail + ")");
        }));
    }

    private void cleanupBeforeClose() {
        if (logWatchTimer != null) {
            logWatchTimer.stop();
        }
        if (tcpServer != null && tcpServer.isRunning()) {
            tcpServer.stop();
        }
    }

    private static class AckCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
            Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
            setHorizontalAlignment(CENTER);
            if (!isSelected) {
                String text = value == null ? "" : value.toString();
                if ("ACK".equalsIgnoreCase(text)) {
                    c.setBackground(COLOR_GREEN_BG);
                    c.setForeground(COLOR_GREEN_FG);
                } else if ("NACK".equalsIgnoreCase(text)) {
                    c.setBackground(COLOR_RED_BG);
                    c.setForeground(COLOR_RED_FG);
                } else {
                    c.setBackground(Color.WHITE);
                    c.setForeground(Color.DARK_GRAY);
                }
            }
            return c;
        }
    }

    /**
     * This method is called from within the constructor to initialize the form.
     * WARNING: Do NOT modify this code. The content of this method is always
     * regenerated by the Form Editor.
     */
    @SuppressWarnings("unchecked")
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {
        java.awt.GridBagConstraints gridBagConstraints;

        panelHeader = new javax.swing.JPanel();
        panelHeaderText = new javax.swing.JPanel();
        lblTitle = new javax.swing.JLabel();
        lblSubtitle = new javax.swing.JLabel();
        lblServerBadge = new javax.swing.JLabel();
        splitMain = new javax.swing.JSplitPane();
        panelClient = new javax.swing.JPanel();
        panelClientTop = new javax.swing.JPanel();
        panelClientFields = new javax.swing.JPanel();
        lblHost = new javax.swing.JLabel();
        txtHost = new javax.swing.JTextField();
        lblClientPort = new javax.swing.JLabel();
        txtClientPort = new javax.swing.JTextField();
        lblVaultFile = new javax.swing.JLabel();
        txtVaultFile = new javax.swing.JTextField();
        btnBrowseVault = new javax.swing.JButton();
        btnCreateSample = new javax.swing.JButton();
        lblDecryptKey = new javax.swing.JLabel();
        txtDecryptKey = new javax.swing.JTextField();
        lblFileSize = new javax.swing.JLabel();
        txtFileSize = new javax.swing.JTextField();
        chkIncludeChecksum = new javax.swing.JCheckBox();
        lblMd5 = new javax.swing.JLabel();
        txtMd5 = new javax.swing.JTextField();
        lblCrc32 = new javax.swing.JLabel();
        txtCrc32 = new javax.swing.JTextField();
        btnRecalcChecksum = new javax.swing.JButton();
        chkSimulateCorruption = new javax.swing.JCheckBox();
        panelClientButtons = new javax.swing.JPanel();
        btnSendKey = new javax.swing.JButton();
        btnSendConcurrent = new javax.swing.JButton();
        btnClearClient = new javax.swing.JButton();
        panelClientResult = new javax.swing.JPanel();
        panelClientResultTop = new javax.swing.JPanel();
        lblClientAckBadge = new javax.swing.JLabel();
        lblRtt = new javax.swing.JLabel();
        scrollClientResult = new javax.swing.JScrollPane();
        txtClientResult = new javax.swing.JTextArea();
        panelServer = new javax.swing.JPanel();
        panelServerTop = new javax.swing.JPanel();
        panelServerControls = new javax.swing.JPanel();
        lblServerPort = new javax.swing.JLabel();
        txtServerPort = new javax.swing.JTextField();
        btnStartServer = new javax.swing.JButton();
        btnStopServer = new javax.swing.JButton();
        btnRefreshLog = new javax.swing.JButton();
        btnClearLog = new javax.swing.JButton();
        panelServerMeta = new javax.swing.JPanel();
        lblLogPath = new javax.swing.JLabel();
        panelServerMetaRight = new javax.swing.JPanel();
        chkAutoRefresh = new javax.swing.JCheckBox();
        btnOpenSharedDir = new javax.swing.JButton();
        panelServerStats = new javax.swing.JPanel();
        lblStatTotal = new javax.swing.JLabel();
        lblStatAck = new javax.swing.JLabel();
        lblStatNack = new javax.swing.JLabel();
        lblStatClients = new javax.swing.JLabel();
        tabServerViews = new javax.swing.JTabbedPane();
        scrollLogTable = new javax.swing.JScrollPane();
        tblLogs = new javax.swing.JTable();
        scrollLiveLog = new javax.swing.JScrollPane();
        txtLiveLog = new javax.swing.JTextArea();
        scrollServerEvents = new javax.swing.JScrollPane();
        txtServerEvents = new javax.swing.JTextArea();
        panelFooter = new javax.swing.JPanel();
        lblFooterStatus = new javax.swing.JLabel();

        setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
        setTitle("CineVault Transfer - Module 4: TCP Key & Log Transfer");
        addWindowListener(new java.awt.event.WindowAdapter() {
            public void windowClosing(java.awt.event.WindowEvent evt) {
                formWindowClosing(evt);
            }
        });

        panelHeader.setLayout(new java.awt.BorderLayout(12, 0));

        panelHeaderText.setOpaque(false);
        panelHeaderText.setLayout(new java.awt.GridLayout(2, 1, 0, 2));

        lblTitle.setFont(new java.awt.Font("Segoe UI", 1, 18)); // NOI18N
        lblTitle.setText("CineVault Transfer — Module 4: TCP Key & Log");
        panelHeaderText.add(lblTitle);

        lblSubtitle.setFont(new java.awt.Font("Segoe UI", 0, 12)); // NOI18N
        lblSubtitle.setText("Gửi khóa giải mã .vault qua Socket TCP • Ghi server_log.txt • Checksum MD5/CRC32 & phản hồi ACK/NACK (Chủ đề 5)");
        panelHeaderText.add(lblSubtitle);

        panelHeader.add(panelHeaderText, java.awt.BorderLayout.CENTER);

        lblServerBadge.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        lblServerBadge.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        lblServerBadge.setText("● SERVER: ĐÃ DỪNG");
        panelHeader.add(lblServerBadge, java.awt.BorderLayout.EAST);

        getContentPane().add(panelHeader, java.awt.BorderLayout.NORTH);

        splitMain.setDividerLocation(500);
        splitMain.setResizeWeight(0.42);

        panelClient.setLayout(new java.awt.BorderLayout(0, 8));

        panelClientTop.setLayout(new java.awt.BorderLayout(0, 4));

        panelClientFields.setLayout(new java.awt.GridBagLayout());

        lblHost.setText("Server Host:");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 0;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.insets = new java.awt.Insets(4, 4, 4, 8);
        panelClientFields.add(lblHost, gridBagConstraints);

        txtHost.setText("127.0.0.1");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 1;
        gridBagConstraints.gridy = 0;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(4, 0, 4, 8);
        panelClientFields.add(txtHost, gridBagConstraints);

        lblClientPort.setText("Port:");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 2;
        gridBagConstraints.gridy = 0;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.insets = new java.awt.Insets(4, 4, 4, 6);
        panelClientFields.add(lblClientPort, gridBagConstraints);

        txtClientPort.setColumns(6);
        txtClientPort.setText("9999");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 3;
        gridBagConstraints.gridy = 0;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.insets = new java.awt.Insets(4, 0, 4, 4);
        panelClientFields.add(txtClientPort, gridBagConstraints);

        lblVaultFile.setText("Tên file .vault:");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 1;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.insets = new java.awt.Insets(4, 4, 4, 8);
        panelClientFields.add(lblVaultFile, gridBagConstraints);

        txtVaultFile.setText("Teaser_4K.vault");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 1;
        gridBagConstraints.gridy = 1;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(4, 0, 4, 8);
        panelClientFields.add(txtVaultFile, gridBagConstraints);

        btnBrowseVault.setText("Chọn file...");
        btnBrowseVault.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnBrowseVaultActionPerformed(evt);
            }
        });
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 2;
        gridBagConstraints.gridy = 1;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.insets = new java.awt.Insets(4, 0, 4, 4);
        panelClientFields.add(btnBrowseVault, gridBagConstraints);

        btnCreateSample.setText("Tạo mẫu");
        btnCreateSample.setToolTipText("Tạo file .vault mẫu trong thư mục shared_data và tự tính MD5/CRC32");
        btnCreateSample.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnCreateSampleActionPerformed(evt);
            }
        });
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 3;
        gridBagConstraints.gridy = 1;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.insets = new java.awt.Insets(4, 0, 4, 4);
        panelClientFields.add(btnCreateSample, gridBagConstraints);

        lblDecryptKey.setText("Mã khóa (Key):");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 2;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.insets = new java.awt.Insets(4, 4, 4, 8);
        panelClientFields.add(lblDecryptKey, gridBagConstraints);

        txtDecryptKey.setText("CV-SECRET-2026");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 1;
        gridBagConstraints.gridy = 2;
        gridBagConstraints.gridwidth = 3;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(4, 0, 4, 4);
        panelClientFields.add(txtDecryptKey, gridBagConstraints);

        lblFileSize.setText("Kích thước (byte):");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 3;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.insets = new java.awt.Insets(4, 4, 4, 8);
        panelClientFields.add(lblFileSize, gridBagConstraints);

        txtFileSize.setText("10000");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 1;
        gridBagConstraints.gridy = 3;
        gridBagConstraints.gridwidth = 3;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(4, 0, 4, 4);
        panelClientFields.add(txtFileSize, gridBagConstraints);

        chkIncludeChecksum.setSelected(true);
        chkIncludeChecksum.setText("Gửi kèm Checksum MD5 / CRC32 & PKT_CRC32 (Chủ đề 5)");
        chkIncludeChecksum.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                chkIncludeChecksumActionPerformed(evt);
            }
        });
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 4;
        gridBagConstraints.gridwidth = 4;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.insets = new java.awt.Insets(8, 2, 2, 4);
        panelClientFields.add(chkIncludeChecksum, gridBagConstraints);

        lblMd5.setText("MD5:");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 5;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.insets = new java.awt.Insets(4, 4, 4, 8);
        panelClientFields.add(lblMd5, gridBagConstraints);

        txtMd5.setToolTipText("Tự tính khi chọn/tạo file .vault (có thể nhập thủ công khi demo)");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 1;
        gridBagConstraints.gridy = 5;
        gridBagConstraints.gridwidth = 3;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(4, 0, 4, 4);
        panelClientFields.add(txtMd5, gridBagConstraints);

        lblCrc32.setText("CRC32:");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 6;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.insets = new java.awt.Insets(4, 4, 4, 8);
        panelClientFields.add(lblCrc32, gridBagConstraints);

        txtCrc32.setToolTipText("Mã CRC32 8 ký tự hex của file .vault");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 1;
        gridBagConstraints.gridy = 6;
        gridBagConstraints.gridwidth = 2;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(4, 0, 4, 8);
        panelClientFields.add(txtCrc32, gridBagConstraints);

        btnRecalcChecksum.setText("Tính lại");
        btnRecalcChecksum.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnRecalcChecksumActionPerformed(evt);
            }
        });
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 3;
        gridBagConstraints.gridy = 6;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.insets = new java.awt.Insets(4, 0, 4, 4);
        panelClientFields.add(btnRecalcChecksum, gridBagConstraints);

        chkSimulateCorruption.setText("Giả lập sai lệch Checksum khi gửi (Kiểm thử NACK)");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 7;
        gridBagConstraints.gridwidth = 4;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.insets = new java.awt.Insets(4, 2, 4, 4);
        panelClientFields.add(chkSimulateCorruption, gridBagConstraints);

        panelClientTop.add(panelClientFields, java.awt.BorderLayout.NORTH);

        panelClientButtons.setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 8, 6));

        btnSendKey.setText("Gửi Key qua TCP");
        btnSendKey.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnSendKeyActionPerformed(evt);
            }
        });
        panelClientButtons.add(btnSendKey);

        btnSendConcurrent.setText("Test 5 Client");
        btnSendConcurrent.setToolTipText("Gửi đồng thời 5 kết nối TCP để kiểm chứng ghi file log an toàn đa luồng");
        btnSendConcurrent.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnSendConcurrentActionPerformed(evt);
            }
        });
        panelClientButtons.add(btnSendConcurrent);

        btnClearClient.setText("Xóa form");
        btnClearClient.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnClearClientActionPerformed(evt);
            }
        });
        panelClientButtons.add(btnClearClient);

        panelClientTop.add(panelClientButtons, java.awt.BorderLayout.SOUTH);

        panelClient.add(panelClientTop, java.awt.BorderLayout.NORTH);

        panelClientResult.setBorder(javax.swing.BorderFactory.createTitledBorder("Phản hồi từ Server (Payload & ACK/NACK)"));
        panelClientResult.setLayout(new java.awt.BorderLayout(0, 6));

        panelClientResultTop.setLayout(new java.awt.BorderLayout(8, 0));

        lblClientAckBadge.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        lblClientAckBadge.setText("Sẵn sàng gửi bản tin TCP...");
        panelClientResultTop.add(lblClientAckBadge, java.awt.BorderLayout.CENTER);

        lblRtt.setFont(new java.awt.Font("Segoe UI", 0, 12)); // NOI18N
        lblRtt.setText("RTT: - ms");
        panelClientResultTop.add(lblRtt, java.awt.BorderLayout.EAST);

        panelClientResult.add(panelClientResultTop, java.awt.BorderLayout.NORTH);

        txtClientResult.setEditable(false);
        txtClientResult.setColumns(20);
        txtClientResult.setLineWrap(true);
        txtClientResult.setRows(9);
        txtClientResult.setWrapStyleWord(true);
        scrollClientResult.setViewportView(txtClientResult);

        panelClientResult.add(scrollClientResult, java.awt.BorderLayout.CENTER);

        panelClient.add(panelClientResult, java.awt.BorderLayout.CENTER);

        splitMain.setLeftComponent(panelClient);

        panelServer.setLayout(new java.awt.BorderLayout(0, 8));

        panelServerTop.setLayout(new java.awt.GridLayout(3, 1, 0, 6));

        panelServerControls.setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 2));

        lblServerPort.setText("Cổng TCP:");
        panelServerControls.add(lblServerPort);

        txtServerPort.setColumns(5);
        txtServerPort.setText("9999");
        panelServerControls.add(txtServerPort);

        btnStartServer.setText("Khởi động Server");
        btnStartServer.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnStartServerActionPerformed(evt);
            }
        });
        panelServerControls.add(btnStartServer);

        btnStopServer.setText("Dừng Server");
        btnStopServer.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnStopServerActionPerformed(evt);
            }
        });
        panelServerControls.add(btnStopServer);

        btnRefreshLog.setText("Tải lại Log");
        btnRefreshLog.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnRefreshLogActionPerformed(evt);
            }
        });
        panelServerControls.add(btnRefreshLog);

        btnClearLog.setText("Xóa Log");
        btnClearLog.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnClearLogActionPerformed(evt);
            }
        });
        panelServerControls.add(btnClearLog);

        panelServerTop.add(panelServerControls);

        panelServerMeta.setLayout(new java.awt.BorderLayout(8, 0));

        lblLogPath.setFont(new java.awt.Font("Segoe UI", 0, 12)); // NOI18N
        lblLogPath.setText("File log: shared_data/server_log.txt");
        panelServerMeta.add(lblLogPath, java.awt.BorderLayout.CENTER);

        panelServerMetaRight.setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 6, 0));

        chkAutoRefresh.setSelected(true);
        chkAutoRefresh.setText("Tự động làm mới Live Log");
        panelServerMetaRight.add(chkAutoRefresh);

        btnOpenSharedDir.setText("Mở shared_data");
        btnOpenSharedDir.addActionListener(new java.awt.event.ActionListener() {
            public void actionPerformed(java.awt.event.ActionEvent evt) {
                btnOpenSharedDirActionPerformed(evt);
            }
        });
        panelServerMetaRight.add(btnOpenSharedDir);

        panelServerMeta.add(panelServerMetaRight, java.awt.BorderLayout.EAST);

        panelServerTop.add(panelServerMeta);

        panelServerStats.setLayout(new java.awt.GridLayout(1, 4, 8, 0));

        lblStatTotal.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        lblStatTotal.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        lblStatTotal.setText("Đã nhận: 0");
        panelServerStats.add(lblStatTotal);

        lblStatAck.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        lblStatAck.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        lblStatAck.setText("ACK: 0");
        panelServerStats.add(lblStatAck);

        lblStatNack.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        lblStatNack.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        lblStatNack.setText("NACK: 0");
        panelServerStats.add(lblStatNack);

        lblStatClients.setFont(new java.awt.Font("Segoe UI", 1, 12)); // NOI18N
        lblStatClients.setHorizontalAlignment(javax.swing.SwingConstants.CENTER);
        lblStatClients.setText("Đang kết nối: 0");
        panelServerStats.add(lblStatClients);

        panelServerTop.add(panelServerStats);

        panelServer.add(panelServerTop, java.awt.BorderLayout.NORTH);

        tblLogs.setModel(new javax.swing.table.DefaultTableModel(
            new Object [][] {

            },
            new String [] {
                "Thời gian", "File .vault", "ACK", "Key", "Byte", "CRC32", "MD5", "Client", "Trạng thái / Ghi chú"
            }
        ));
        scrollLogTable.setViewportView(tblLogs);

        tabServerViews.addTab("Bảng Nhật Ký", scrollLogTable);

        txtLiveLog.setEditable(false);
        txtLiveLog.setColumns(20);
        txtLiveLog.setRows(10);
        scrollLiveLog.setViewportView(txtLiveLog);

        tabServerViews.addTab("Live Log (server_log.txt)", scrollLiveLog);

        txtServerEvents.setEditable(false);
        txtServerEvents.setColumns(20);
        txtServerEvents.setRows(10);
        scrollServerEvents.setViewportView(txtServerEvents);

        tabServerViews.addTab("Sự Kiện Server", scrollServerEvents);

        panelServer.add(tabServerViews, java.awt.BorderLayout.CENTER);

        splitMain.setRightComponent(panelServer);

        getContentPane().add(splitMain, java.awt.BorderLayout.CENTER);

        panelFooter.setLayout(new java.awt.BorderLayout());

        lblFooterStatus.setFont(new java.awt.Font("Segoe UI", 0, 12)); // NOI18N
        lblFooterStatus.setText("Sẵn sàng.");
        panelFooter.add(lblFooterStatus, java.awt.BorderLayout.CENTER);

        getContentPane().add(panelFooter, java.awt.BorderLayout.SOUTH);

        pack();
    }// </editor-fold>//GEN-END:initComponents

    private void formWindowClosing(java.awt.event.WindowEvent evt) {//GEN-FIRST:event_formWindowClosing
        cleanupBeforeClose();
    }//GEN-LAST:event_formWindowClosing

    private void btnBrowseVaultActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnBrowseVaultActionPerformed
        JFileChooser chooser = new JFileChooser(sharedDirPath.toFile());
        chooser.setDialogTitle("Chọn tệp .vault để gửi Key & Checksum");
        chooser.setFileFilter(new FileNameExtensionFilter("CineVault (.vault)", "vault"));
        chooser.setAcceptAllFileFilterUsed(true);
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            loadLocalVaultFile(chooser.getSelectedFile().toPath(), true);
        }
    }//GEN-LAST:event_btnBrowseVaultActionPerformed

    private void btnCreateSampleActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnCreateSampleActionPerformed
        try {
            String requestedName = txtVaultFile.getText().trim();
            if (requestedName.isEmpty()) {
                requestedName = "Teaser_4K.vault";
            }
            int sizeBytes = 10_000;
            try {
                int parsed = Integer.parseInt(txtFileSize.getText().trim());
                if (parsed >= 100 && parsed <= 50_000_000) {
                    sizeBytes = parsed;
                }
            } catch (NumberFormatException ignored) {
                sizeBytes = 10_000;
            }
            TcpKeyLogProtocol.SampleVaultResult sample = TcpKeyLogProtocol.createSampleVaultFile(
                    sharedDirPath, requestedName, sizeBytes, txtDecryptKey.getText()
            );
            selectedVaultFile = sample.path();
            txtVaultFile.setText(sample.fileName());
            txtFileSize.setText(String.valueOf(sample.checksums().sizeBytes()));
            txtMd5.setText(sample.checksums().md5Hex());
            txtCrc32.setText(sample.checksums().crc32Hex());
            lblClientAckBadge.setText("Đã tạo file mẫu " + sample.fileName() + " (" + sample.checksums().sizeBytes() + " byte)");
            lblClientAckBadge.setBackground(new Color(219, 234, 254));
            lblClientAckBadge.setForeground(new Color(30, 64, 175));
            setFooterStatus("Đã tạo file mẫu trong " + sample.path());
            appendServerEvent("Da tao file .vault mau: " + sample.fileName() + " | CRC32=" + sample.checksums().crc32Hex());
        } catch (IllegalArgumentException | IOException ex) {
            JOptionPane.showMessageDialog(this,
                    "Không tạo được file .vault mẫu:\n" + ex.getMessage(),
                    "Lỗi tạo file mẫu", JOptionPane.ERROR_MESSAGE);
        }
    }//GEN-LAST:event_btnCreateSampleActionPerformed

    private void chkIncludeChecksumActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_chkIncludeChecksumActionPerformed
        updateChecksumFieldsEnabled();
    }//GEN-LAST:event_chkIncludeChecksumActionPerformed

    private void btnRecalcChecksumActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnRecalcChecksumActionPerformed
        Path file = resolveEffectiveLocalVaultFile(txtVaultFile.getText().trim());
        if (file == null) {
            JOptionPane.showMessageDialog(this,
                    "Không tìm thấy file cục bộ trong shared_data/ (hãy bấm 'Chọn file...' hoặc 'Tạo mẫu').",
                    "Chưa có file .vault", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        loadLocalVaultFile(file, true);
    }//GEN-LAST:event_btnRecalcChecksumActionPerformed

    private void btnSendKeyActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnSendKeyActionPerformed
        sendKeyFromForm();
    }//GEN-LAST:event_btnSendKeyActionPerformed

    private void btnSendConcurrentActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnSendConcurrentActionPerformed
        sendConcurrentBatch();
    }//GEN-LAST:event_btnSendConcurrentActionPerformed

    private void btnClearClientActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnClearClientActionPerformed
        selectedVaultFile = null;
        txtVaultFile.setText("");
        txtDecryptKey.setText("");
        txtFileSize.setText("0");
        txtMd5.setText("");
        txtCrc32.setText("");
        txtClientResult.setText("");
        chkSimulateCorruption.setSelected(false);
        lblClientAckBadge.setText("Đã xóa form Client.");
        lblClientAckBadge.setBackground(new Color(235, 241, 248));
        lblClientAckBadge.setForeground(new Color(30, 58, 95));
        lblRtt.setText("RTT: - ms");
    }//GEN-LAST:event_btnClearClientActionPerformed

    private void btnStartServerActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnStartServerActionPerformed
        startTcpServer();
    }//GEN-LAST:event_btnStartServerActionPerformed

    private void btnStopServerActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnStopServerActionPerformed
        stopTcpServer();
    }//GEN-LAST:event_btnStopServerActionPerformed

    private void btnRefreshLogActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnRefreshLogActionPerformed
        refreshLogViews(true);
        setFooterStatus("Đã tải lại nội dung server_log.txt.");
    }//GEN-LAST:event_btnRefreshLogActionPerformed

    private void btnClearLogActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnClearLogActionPerformed
        int confirm = JOptionPane.showConfirmDialog(this,
                "Bạn có chắc chắn muốn xóa toàn bộ nội dung file server_log.txt?",
                "Xác nhận xóa Log", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }
        try {
            if (tcpServer != null) {
                tcpServer.clearLogFile();
            } else {
                Files.createDirectories(logFilePath.getParent());
                Files.writeString(logFilePath, "", java.nio.charset.StandardCharsets.UTF_8);
            }
            refreshLogViews(true);
            setFooterStatus("Đã xóa nội dung server_log.txt.");
        } catch (IOException ioe) {
            JOptionPane.showMessageDialog(this,
                    "Không xóa được server_log.txt:\n" + ioe.getMessage(),
                    "Lỗi I/O", JOptionPane.ERROR_MESSAGE);
        }
    }//GEN-LAST:event_btnClearLogActionPerformed

    private void btnOpenSharedDirActionPerformed(java.awt.event.ActionEvent evt) {//GEN-FIRST:event_btnOpenSharedDirActionPerformed
        try {
            Files.createDirectories(sharedDirPath);
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(sharedDirPath.toFile());
            } else {
                JOptionPane.showMessageDialog(this, "Thư mục shared_data:\n" + sharedDirPath);
            }
        } catch (IOException ioe) {
            JOptionPane.showMessageDialog(this,
                    "Không mở được thư mục:\n" + sharedDirPath + "\n(" + ioe.getMessage() + ")",
                    "Lỗi mở thư mục", JOptionPane.ERROR_MESSAGE);
        }
    }//GEN-LAST:event_btnOpenSharedDirActionPerformed

    public static void main(String[] args) {
        try {
            boolean nimbusFound = false;
            for (UIManager.LookAndFeelInfo info : UIManager.getInstalledLookAndFeels()) {
                if ("Nimbus".equals(info.getName())) {
                    UIManager.setLookAndFeel(info.getClassName());
                    nimbusFound = true;
                    break;
                }
            }
            if (!nimbusFound) {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            }
        } catch (ReflectiveOperationException | javax.swing.UnsupportedLookAndFeelException ignored) {
            // fallback to default look and feel
        }

        SwingUtilities.invokeLater(() -> new TcpKeyLogForm().setVisible(true));
    }

    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JButton btnBrowseVault;
    private javax.swing.JButton btnClearClient;
    private javax.swing.JButton btnClearLog;
    private javax.swing.JButton btnCreateSample;
    private javax.swing.JButton btnOpenSharedDir;
    private javax.swing.JButton btnRecalcChecksum;
    private javax.swing.JButton btnRefreshLog;
    private javax.swing.JButton btnSendConcurrent;
    private javax.swing.JButton btnSendKey;
    private javax.swing.JButton btnStartServer;
    private javax.swing.JButton btnStopServer;
    private javax.swing.JCheckBox chkAutoRefresh;
    private javax.swing.JCheckBox chkIncludeChecksum;
    private javax.swing.JCheckBox chkSimulateCorruption;
    private javax.swing.JLabel lblClientAckBadge;
    private javax.swing.JLabel lblClientPort;
    private javax.swing.JLabel lblCrc32;
    private javax.swing.JLabel lblDecryptKey;
    private javax.swing.JLabel lblFileSize;
    private javax.swing.JLabel lblFooterStatus;
    private javax.swing.JLabel lblHost;
    private javax.swing.JLabel lblLogPath;
    private javax.swing.JLabel lblMd5;
    private javax.swing.JLabel lblRtt;
    private javax.swing.JLabel lblServerBadge;
    private javax.swing.JLabel lblServerPort;
    private javax.swing.JLabel lblStatAck;
    private javax.swing.JLabel lblStatClients;
    private javax.swing.JLabel lblStatNack;
    private javax.swing.JLabel lblStatTotal;
    private javax.swing.JLabel lblSubtitle;
    private javax.swing.JLabel lblTitle;
    private javax.swing.JLabel lblVaultFile;
    private javax.swing.JPanel panelClient;
    private javax.swing.JPanel panelClientButtons;
    private javax.swing.JPanel panelClientFields;
    private javax.swing.JPanel panelClientResult;
    private javax.swing.JPanel panelClientResultTop;
    private javax.swing.JPanel panelClientTop;
    private javax.swing.JPanel panelFooter;
    private javax.swing.JPanel panelHeader;
    private javax.swing.JPanel panelHeaderText;
    private javax.swing.JPanel panelServer;
    private javax.swing.JPanel panelServerControls;
    private javax.swing.JPanel panelServerMeta;
    private javax.swing.JPanel panelServerMetaRight;
    private javax.swing.JPanel panelServerStats;
    private javax.swing.JPanel panelServerTop;
    private javax.swing.JScrollPane scrollClientResult;
    private javax.swing.JScrollPane scrollLiveLog;
    private javax.swing.JScrollPane scrollLogTable;
    private javax.swing.JScrollPane scrollServerEvents;
    private javax.swing.JSplitPane splitMain;
    private javax.swing.JTabbedPane tabServerViews;
    private javax.swing.JTable tblLogs;
    private javax.swing.JTextField txtClientPort;
    private javax.swing.JTextArea txtClientResult;
    private javax.swing.JTextField txtCrc32;
    private javax.swing.JTextField txtDecryptKey;
    private javax.swing.JTextField txtFileSize;
    private javax.swing.JTextField txtHost;
    private javax.swing.JTextArea txtLiveLog;
    private javax.swing.JTextField txtMd5;
    private javax.swing.JTextArea txtServerEvents;
    private javax.swing.JTextField txtServerPort;
    private javax.swing.JTextField txtVaultFile;
    // End of variables declaration//GEN-END:variables
}
