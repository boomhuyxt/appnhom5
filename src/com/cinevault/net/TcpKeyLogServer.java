package com.cinevault.net;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Module 4 — TCP Key & Log Server (CineVault Transfer).
 * Lắng nghe tại cổng 9999 (mặc định), đọc chuỗi thông điệp bằng BufferedReader,
 * kiểm tra toàn vẹn Checksum MD5/CRC32 & PKT_CRC32 (mở rộng Chủ đề 5),
 * ghi nhật ký chế độ append vào server_log.txt bằng PrintWriter (UTF-8),
 * và gửi gói tin phản hồi ACK/NACK về Client.
 */
public class TcpKeyLogServer implements AutoCloseable {

    private static final int MAX_WORKER_THREADS = 16;
    private static final int CLIENT_SO_TIMEOUT_MS = 10_000;

    private final int port;
    private final Path logFilePath;
    private final Path sharedDirPath;

    private final Object logLock = new Object();
    private final CopyOnWriteArrayList<ServerEventListener> listeners = new CopyOnWriteArrayList<>();

    private final AtomicInteger totalReceived = new AtomicInteger();
    private final AtomicInteger totalAck = new AtomicInteger();
    private final AtomicInteger totalNack = new AtomicInteger();
    private final AtomicInteger activeClients = new AtomicInteger();
    private final AtomicInteger workerSeq = new AtomicInteger(1);

    private volatile boolean running;
    private ServerSocket serverSocket;
    private ExecutorService clientPool;
    private Thread acceptThread;

    public TcpKeyLogServer() {
        this(
                TcpKeyLogProtocol.DEFAULT_PORT,
                Path.of(TcpKeyLogProtocol.DEFAULT_LOG_FILE),
                Path.of(TcpKeyLogProtocol.DEFAULT_SHARED_DIR)
        );
    }

    public TcpKeyLogServer(int port, Path logFilePath, Path sharedDirPath) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Cong TCP khong hop le: " + port);
        }
        this.port = port;
        this.logFilePath = logFilePath.toAbsolutePath().normalize();
        this.sharedDirPath = sharedDirPath.toAbsolutePath().normalize();
    }

    public void addListener(ServerEventListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public void removeListener(ServerEventListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    public synchronized void start() throws IOException {
        if (running) {
            return;
        }
        Path parent = logFilePath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.createDirectories(sharedDirPath);
        if (!Files.exists(logFilePath)) {
            Files.createFile(logFilePath);
        }

        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(new InetSocketAddress(port));
        this.serverSocket = ss;
        int actualPort = ss.getLocalPort();

        ThreadFactory factory = r -> {
            Thread t = new Thread(r, "TcpKeyLogWorker-" + workerSeq.getAndIncrement());
            t.setDaemon(true);
            return t;
        };
        this.clientPool = Executors.newFixedThreadPool(MAX_WORKER_THREADS, factory);
        this.running = true;

        this.acceptThread = new Thread(() -> acceptLoop(ss), "TcpKeyLogAccept-" + actualPort);
        this.acceptThread.setDaemon(true);
        this.acceptThread.start();

        fireStateChanged(true, actualPort);
        fireServerMessage("TCP Server dang lang nghe tai cong " + actualPort
                + " | Log: " + logFilePath + " | Shared: " + sharedDirPath);
    }

    public synchronized void stop() {
        if (!running && serverSocket == null) {
            return;
        }
        running = false;
        int stoppedPort = getBoundPort();
        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (IOException ignored) {
                // ignore during shutdown
            }
            serverSocket = null;
        }
        if (clientPool != null) {
            clientPool.shutdownNow();
            clientPool = null;
        }
        fireStateChanged(false, stoppedPort);
        fireServerMessage("TCP Server tai cong " + stoppedPort + " da dung.");
    }

    @Override
    public void close() {
        stop();
    }

    private void acceptLoop(ServerSocket ss) {
        while (running && !ss.isClosed()) {
            try {
                Socket client = ss.accept();
                ExecutorService pool = this.clientPool;
                if (pool != null && !pool.isShutdown()) {
                    pool.submit(() -> handleClient(client));
                } else {
                    client.close();
                }
            } catch (SocketException se) {
                if (running) {
                    fireServerMessage("Loi Socket khi chap nhan ket noi: " + se.getMessage());
                }
                break;
            } catch (IOException ioe) {
                if (running) {
                    fireServerMessage("Loi I/O tren ServerSocket: " + ioe.getMessage());
                }
            }
        }
    }

    private void handleClient(Socket socket) {
        String clientAddress = socket.getInetAddress().getHostAddress() + ":" + socket.getPort();
        activeClients.incrementAndGet();
        fireStatsChanged();

        try (Socket s = socket;
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
             PrintWriter writer = new PrintWriter(
                     new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8)), true)) {

            s.setSoTimeout(CLIENT_SO_TIMEOUT_MS);
            String rawLine = reader.readLine();
            if (rawLine == null || rawLine.isBlank()) {
                String ts = TcpKeyLogProtocol.nowTimestamp();
                String resp = TcpKeyLogProtocol.buildResponseLine(
                        "NACK", "EMPTY_MESSAGE", "", -1, "Du lieu rong",
                        "Ban tin gui len bi rong", ts
                );
                writer.println(resp);
                return;
            }

            ProcessingOutcome outcome = processMessage(rawLine, clientAddress);
            writer.println(outcome.responseLine());
        } catch (SocketTimeoutException te) {
            fireServerMessage("Timeout doc du lieu tu Client " + clientAddress);
        } catch (IOException ioe) {
            fireServerMessage("Loi xu ly Client " + clientAddress + ": " + ioe.getMessage());
        } finally {
            activeClients.decrementAndGet();
            fireStatsChanged();
        }
    }

    private ProcessingOutcome processMessage(String rawLine, String clientAddress) {
        String ts = TcpKeyLogProtocol.nowTimestamp();
        Map<String, String> fields = TcpKeyLogProtocol.parseFields(rawLine);

        String ackCode;
        String status;
        String reason = "";
        String note;
        String vaultFile = "";
        String decryptKey = "";
        long fileSize = -1;
        String md5 = "";
        String crc32 = "";

        boolean looksStructured = fields.containsKey("FILE")
                || fields.containsKey("KEY")
                || fields.containsKey("SIZE");

        if (!looksStructured) {
            // Tương thích ngược nếu client bên ngoài chỉ gửi chuỗi văn bản thuần
            ackCode = "ACK";
            status = "RAW";
            note = "Da ghi chuoi tho tu Client";
            TcpKeyLogProtocol.LogEntry entry = new TcpKeyLogProtocol.LogEntry(
                    ts, clientAddress, status, ackCode, "-", "-", -1, "", "", note, rawLine.trim()
            );
            recordLogAndCounters(entry);
            String response = TcpKeyLogProtocol.buildResponseLine(
                    ackCode, status, "", -1, "", "Da luu chuoi log tho thanh cong", ts
            );
            return new ProcessingOutcome(entry, response);
        }

        vaultFile = fields.getOrDefault("FILE", "").trim();
        decryptKey = fields.getOrDefault("KEY", "");
        String sizeRaw = fields.getOrDefault("SIZE", "").trim();
        md5 = fields.getOrDefault("MD5", "").trim().toLowerCase(Locale.ROOT);
        crc32 = fields.getOrDefault("CRC32", "").trim().toLowerCase(Locale.ROOT);
        String pktCrc32 = fields.getOrDefault("PKT_CRC32", "").trim().toLowerCase(Locale.ROOT);

        List<String> errors = new ArrayList<>();
        if (vaultFile.isEmpty()) {
            errors.add("Thieu ten file .vault");
        }
        if (decryptKey.isBlank()) {
            errors.add("Thieu ma khoa giai ma (Key)");
        }
        if (sizeRaw.isEmpty()) {
            errors.add("Thieu kich thuoc byte");
        } else {
            try {
                fileSize = Long.parseLong(sizeRaw);
                if (fileSize < 0) {
                    errors.add("Kich thuoc file khong duoc am");
                }
            } catch (NumberFormatException e) {
                errors.add("Kich thuoc file khong phai so nguyen hop le");
            }
        }

        if (!errors.isEmpty()) {
            ackCode = "NACK";
            status = "INVALID_FORMAT";
            reason = String.join("; ", errors);
            note = "Tu choi: " + reason;
        } else {
            boolean hasChecksum = !md5.isEmpty() || !crc32.isEmpty() || !pktCrc32.isEmpty();
            if (!hasChecksum) {
                ackCode = "ACK";
                status = "LOGGED_BASIC";
                note = "Da luu log co ban (khong kem checksum)";
            } else {
                List<String> mismatchReasons = new ArrayList<>();
                List<String> verifyNotes = new ArrayList<>();

                // 1) Kiểm tra toàn vẹn gói tin truyền TCP (PKT_CRC32)
                if (!pktCrc32.isEmpty()) {
                    if (!TcpKeyLogProtocol.isValidCrc32(pktCrc32)) {
                        mismatchReasons.add("PKT_CRC32 sai dinh dang");
                    } else {
                        String body = TcpKeyLogProtocol.extractBodyBeforePacketCrc(rawLine);
                        String expectedPktCrc = (body == null)
                                ? ""
                                : TcpKeyLogProtocol.computeCrc32Hex(body.getBytes(StandardCharsets.UTF_8));
                        if (!expectedPktCrc.equalsIgnoreCase(pktCrc32)) {
                            mismatchReasons.add("PKT_CRC32 khong khop (nhan=" + pktCrc32 + ", tinh=" + expectedPktCrc + ")");
                        } else {
                            verifyNotes.add("PKT_CRC32 OK");
                        }
                    }
                }

                // 2) Kiểm tra định dạng MD5 & CRC32 file .vault
                boolean md5FormatOk = true;
                boolean crcFormatOk = true;
                if (!md5.isEmpty() && !TcpKeyLogProtocol.isValidMd5(md5)) {
                    mismatchReasons.add("MD5 sai dinh dang (can 32 ky tu hex)");
                    md5FormatOk = false;
                }
                if (!crc32.isEmpty() && !TcpKeyLogProtocol.isValidCrc32(crc32)) {
                    mismatchReasons.add("CRC32 sai dinh dang (can 8 ky tu hex)");
                    crcFormatOk = false;
                }

                // 3) Nếu file .vault có mặt an toàn trong shared_data/, đối chiếu trực tiếp checksum thật trên đĩa
                Path localVault = TcpKeyLogProtocol.resolveSafeSharedFile(sharedDirPath, vaultFile);
                if (localVault != null && md5FormatOk && crcFormatOk) {
                    try {
                        TcpKeyLogProtocol.FileChecksums actual = TcpKeyLogProtocol.computeFileChecksums(localVault);
                        if (fileSize != actual.sizeBytes()) {
                            mismatchReasons.add("Kich thuoc lech (gui=" + fileSize + ", that=" + actual.sizeBytes() + ")");
                        }
                        if (!md5.isEmpty() && !actual.md5Hex().equalsIgnoreCase(md5)) {
                            mismatchReasons.add("MD5 file .vault khong khop");
                        } else if (!md5.isEmpty()) {
                            verifyNotes.add("MD5 file OK");
                        }
                        if (!crc32.isEmpty() && !actual.crc32Hex().equalsIgnoreCase(crc32)) {
                            mismatchReasons.add("CRC32 file .vault khong khop");
                        } else if (!crc32.isEmpty()) {
                            verifyNotes.add("CRC32 file OK");
                        }
                    } catch (IOException ioe) {
                        mismatchReasons.add("Khong doc duoc file .vault cuc bo de doi chieu");
                    }
                }

                if (!mismatchReasons.isEmpty()) {
                    ackCode = "NACK";
                    status = "CHECKSUM_MISMATCH";
                    reason = String.join("; ", mismatchReasons);
                    note = "Canh bao toan ven: " + reason;
                } else if (localVault != null) {
                    ackCode = "ACK";
                    status = "VERIFIED";
                    note = "Da luu log & xac minh toan ven file (" + String.join(", ", verifyNotes) + ")";
                } else {
                    ackCode = "ACK";
                    status = "LOGGED_NO_FILE";
                    note = "Da luu log & dinh dang checksum hop le (chua co file cuc bo trong shared_data)";
                }
            }
        }

        TcpKeyLogProtocol.LogEntry entry = new TcpKeyLogProtocol.LogEntry(
                ts, clientAddress, status, ackCode, vaultFile, decryptKey, fileSize, md5, crc32, note, rawLine
        );
        recordLogAndCounters(entry);

        String response = TcpKeyLogProtocol.buildResponseLine(
                ackCode, status, vaultFile, fileSize, reason, note, ts
        );
        return new ProcessingOutcome(entry, response);
    }

    private void recordLogAndCounters(TcpKeyLogProtocol.LogEntry entry) {
        String formattedLine = TcpKeyLogProtocol.formatLogLine(entry);
        synchronized (logLock) {
            try {
                Path parent = logFilePath.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                // Ghi nối tiếp (append) bằng PrintWriter theo đặc tả Module 4
                try (PrintWriter logWriter = new PrintWriter(
                        new BufferedWriter(new OutputStreamWriter(
                                new FileOutputStream(logFilePath.toFile(), true),
                                StandardCharsets.UTF_8)),
                        true)) {
                    logWriter.println(formattedLine);
                }
            } catch (IOException ioe) {
                fireServerMessage("Loi ghi server_log.txt: " + ioe.getMessage());
            }
        }

        totalReceived.incrementAndGet();
        if ("ACK".equals(entry.ackCode())) {
            totalAck.incrementAndGet();
        } else {
            totalNack.incrementAndGet();
        }
        fireLogRecorded(entry, formattedLine);
        fireStatsChanged();
    }

    public List<String> readAllLogLines() throws IOException {
        synchronized (logLock) {
            if (!Files.exists(logFilePath)) {
                return List.of();
            }
            return Files.readAllLines(logFilePath, StandardCharsets.UTF_8);
        }
    }

    public String readLogContent() throws IOException {
        synchronized (logLock) {
            if (!Files.exists(logFilePath)) {
                return "";
            }
            return Files.readString(logFilePath, StandardCharsets.UTF_8);
        }
    }

    public void clearLogFile() throws IOException {
        synchronized (logLock) {
            Path parent = logFilePath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(logFilePath, "", StandardCharsets.UTF_8);
        }
        totalReceived.set(0);
        totalAck.set(0);
        totalNack.set(0);
        fireStatsChanged();
        fireServerMessage("Da xoa noi dung file " + logFilePath.getFileName());
    }

    public boolean isRunning() {
        return running;
    }

    public int getPort() {
        return port;
    }

    public int getBoundPort() {
        ServerSocket ss = this.serverSocket;
        return (ss != null && !ss.isClosed()) ? ss.getLocalPort() : port;
    }

    public Path getLogFilePath() {
        return logFilePath;
    }

    public Path getSharedDirPath() {
        return sharedDirPath;
    }

    public ServerStats getStats() {
        return new ServerStats(
                totalReceived.get(),
                totalAck.get(),
                totalNack.get(),
                activeClients.get()
        );
    }

    private void fireStateChanged(boolean isRunning, int currentPort) {
        for (ServerEventListener listener : listeners) {
            listener.onStateChanged(isRunning, currentPort);
        }
    }

    private void fireLogRecorded(TcpKeyLogProtocol.LogEntry entry, String formattedLine) {
        for (ServerEventListener listener : listeners) {
            listener.onLogRecorded(entry, formattedLine);
        }
    }

    private void fireStatsChanged() {
        ServerStats stats = getStats();
        for (ServerEventListener listener : listeners) {
            listener.onStatsChanged(stats);
        }
    }

    private void fireServerMessage(String message) {
        for (ServerEventListener listener : listeners) {
            listener.onServerMessage(message);
        }
    }

    public interface ServerEventListener {
        default void onStateChanged(boolean running, int port) {
        }

        default void onLogRecorded(TcpKeyLogProtocol.LogEntry entry, String formattedLine) {
        }

        default void onStatsChanged(ServerStats stats) {
        }

        default void onServerMessage(String message) {
        }
    }

    public record ServerStats(int totalReceived, int totalAck, int totalNack, int activeClients) {
    }

    private record ProcessingOutcome(TcpKeyLogProtocol.LogEntry entry, String responseLine) {
    }

    public static void main(String[] args) {
        int port = (args.length >= 1) ? Integer.parseInt(args[0]) : TcpKeyLogProtocol.DEFAULT_PORT;
        Path logFile = (args.length >= 2) ? Path.of(args[1]) : Path.of(TcpKeyLogProtocol.DEFAULT_LOG_FILE);
        Path sharedDir = (args.length >= 3) ? Path.of(args[2]) : Path.of(TcpKeyLogProtocol.DEFAULT_SHARED_DIR);

        TcpKeyLogServer server = new TcpKeyLogServer(port, logFile, sharedDir);
        server.addListener(new ServerEventListener() {
            @Override
            public void onServerMessage(String message) {
                System.out.println("[SERVER] " + message);
            }

            @Override
            public void onLogRecorded(TcpKeyLogProtocol.LogEntry entry, String formattedLine) {
                System.out.println("[LOG] " + formattedLine);
            }
        });

        Runtime.getRuntime().addShutdownHook(new Thread(server::stop, "TcpServerShutdownHook"));
        try {
            server.start();
            System.out.println("Nhan Ctrl+C de dung TCP Server...");
            Thread.currentThread().join();
        } catch (IOException | InterruptedException e) {
            System.err.println("Loi khoi dong TcpKeyLogServer: " + e.getMessage());
            server.stop();
        }
    }
}
