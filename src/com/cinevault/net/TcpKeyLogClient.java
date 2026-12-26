package com.cinevault.net;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Scanner;

/**
 * Module 4 — TCP Key & Log Client (CineVault Transfer).
 * Mở Socket TCP kết nối tới Server (127.0.0.1:9999 mặc định), gửi chuỗi thông tin:
 * Tên file .vault, Mã khóa giải mã (Key), Kích thước byte và tùy chọn Checksum MD5/CRC32
 * (mở rộng Chủ đề 5), sau đó nhận và phân tích phản hồi ACK/NACK từ Server.
 */
public class TcpKeyLogClient {

    private static final int DEFAULT_CONNECT_TIMEOUT_MS = 5_000;
    private static final int DEFAULT_READ_TIMEOUT_MS = 5_000;

    private final String host;
    private final int port;
    private final int connectTimeoutMs;
    private final int readTimeoutMs;

    public TcpKeyLogClient() {
        this(TcpKeyLogProtocol.DEFAULT_HOST, TcpKeyLogProtocol.DEFAULT_PORT);
    }

    public TcpKeyLogClient(String host, int port) {
        this(host, port, DEFAULT_CONNECT_TIMEOUT_MS, DEFAULT_READ_TIMEOUT_MS);
    }

    public TcpKeyLogClient(String host, int port, int connectTimeoutMs, int readTimeoutMs) {
        this.host = (host == null || host.isBlank()) ? TcpKeyLogProtocol.DEFAULT_HOST : host.trim();
        this.port = port;
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
    }

    /**
     * Gửi thông tin file .vault (tự động tính MD5 & CRC32 từ file cục bộ nếu includeChecksum = true).
     */
    public SendResult sendKeyLog(
            String vaultFileName,
            String decryptKey,
            long fileSize,
            Path localVaultFile,
            boolean includeChecksum,
            boolean simulateCorruption
    ) {
        String md5 = "";
        String crc32 = "";
        long effectiveSize = fileSize;

        if (localVaultFile != null && Files.isRegularFile(localVaultFile)) {
            try {
                TcpKeyLogProtocol.FileChecksums checksums = TcpKeyLogProtocol.computeFileChecksums(localVaultFile);
                effectiveSize = checksums.sizeBytes();
                if (includeChecksum) {
                    md5 = checksums.md5Hex();
                    crc32 = checksums.crc32Hex();
                }
            } catch (IOException ioe) {
                return SendResult.error("", "Khong the doc file .vault de tinh checksum: " + ioe.getMessage());
            }
        }
        return sendKeyLogWithChecksums(
                vaultFileName, decryptKey, effectiveSize, md5, crc32, includeChecksum, simulateCorruption
        );
    }

    /**
     * Gửi thông tin Key giải mã kèm MD5/CRC32 đã có sẵn (hoặc nhập thủ công).
     */
    public SendResult sendKeyLogWithChecksums(
            String vaultFileName,
            String decryptKey,
            long fileSize,
            String md5Hex,
            String crc32Hex,
            boolean includeChecksum,
            boolean simulateCorruption
    ) {
        String effectiveMd5 = md5Hex == null ? "" : md5Hex.trim();
        String effectiveCrc32 = crc32Hex == null ? "" : crc32Hex.trim();

        if (includeChecksum && (effectiveMd5.isEmpty() || effectiveCrc32.isEmpty())) {
            String seed = (vaultFileName == null ? "" : vaultFileName) + "|" + fileSize + "|" + (decryptKey == null ? "" : decryptKey);
            byte[] seedBytes = seed.getBytes(StandardCharsets.UTF_8);
            if (effectiveMd5.isEmpty()) {
                effectiveMd5 = TcpKeyLogProtocol.computeMd5Hex(seedBytes);
            }
            if (effectiveCrc32.isEmpty()) {
                effectiveCrc32 = TcpKeyLogProtocol.computeCrc32Hex(seedBytes);
            }
        }

        TcpKeyLogProtocol.BuiltPayload payload = TcpKeyLogProtocol.buildPayload(
                vaultFileName,
                decryptKey,
                fileSize,
                includeChecksum,
                effectiveMd5,
                effectiveCrc32,
                TcpKeyLogProtocol.nowTimestamp(),
                simulateCorruption
        );

        return sendLine(payload.rawLine(), payload.md5Hex(), payload.crc32Hex(), payload.packetCrc32(), fileSize);
    }

    /**
     * Gửi chuỗi thông điệp thuần túy qua Socket TCP (phục vụ kiểm thử tương thích).
     */
    public SendResult sendRawMessage(String rawMessage) {
        String clean = (rawMessage == null) ? "" : rawMessage.replace('\r', ' ').replace('\n', ' ');
        return sendLine(clean, "", "", "", -1);
    }

    private SendResult sendLine(String rawRequest, String md5, String crc32, String pktCrc32, long fileSize) {
        long startNanos = System.nanoTime();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), connectTimeoutMs);
            socket.setSoTimeout(readTimeoutMs);

            try (PrintWriter out = new PrintWriter(
                    new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)), true);
                 BufferedReader in = new BufferedReader(
                         new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {

                out.println(rawRequest);
                String rawResponse = in.readLine();
                double rttMs = (System.nanoTime() - startNanos) / 1_000_000.0;

                TcpKeyLogProtocol.ParsedResponse parsed = TcpKeyLogProtocol.parseResponseLine(rawResponse);
                boolean ok = "ACK".equalsIgnoreCase(parsed.ackCode());
                return new SendResult(
                        ok,
                        parsed.ackCode(),
                        parsed.status(),
                        parsed.reason(),
                        parsed.message(),
                        rawRequest,
                        rawResponse == null ? "" : rawResponse,
                        md5,
                        crc32,
                        pktCrc32,
                        fileSize,
                        rttMs,
                        parsed.serverTime()
                );
            }
        } catch (IOException ioe) {
            double rttMs = (System.nanoTime() - startNanos) / 1_000_000.0;
            return new SendResult(
                    false,
                    "ERROR",
                    "CONNECTION_FAILED",
                    ioe.getMessage(),
                    "Khong ket noi duoc toi TCP Server " + host + ":" + port + " (" + ioe.getMessage() + ")",
                    rawRequest,
                    "",
                    md5,
                    crc32,
                    pktCrc32,
                    fileSize,
                    rttMs,
                    TcpKeyLogProtocol.nowTimestamp()
            );
        }
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public record SendResult(
            boolean success,
            String ackCode,
            String status,
            String reason,
            String message,
            String rawRequest,
            String rawResponse,
            String md5Hex,
            String crc32Hex,
            String packetCrc32,
            long fileSize,
            double rttMillis,
            String serverTime
    ) {
        public static SendResult error(String rawRequest, String detail) {
            return new SendResult(
                    false, "ERROR", "LOCAL_ERROR", detail, detail, rawRequest, "",
                    "", "", "", -1, 0.0, TcpKeyLogProtocol.nowTimestamp()
            );
        }
    }

    public static void main(String[] args) {
        if (args.length >= 2) {
            String fileName = args[0];
            String key = args[1];
            String host = (args.length >= 3) ? args[2] : TcpKeyLogProtocol.DEFAULT_HOST;
            int port = (args.length >= 4) ? Integer.parseInt(args[3]) : TcpKeyLogProtocol.DEFAULT_PORT;
            Path localFile = (args.length >= 5) ? Path.of(args[4])
                    : TcpKeyLogProtocol.resolveSafeSharedFile(Path.of(TcpKeyLogProtocol.DEFAULT_SHARED_DIR), fileName);
            long size = (localFile != null && Files.isRegularFile(localFile)) ? localFile.toFile().length() : 0L;

            TcpKeyLogClient client = new TcpKeyLogClient(host, port);
            SendResult result = client.sendKeyLog(fileName, key, size, localFile, true, false);
            printCliResult(result);
            return;
        }

        try (Scanner scanner = new Scanner(System.in, StandardCharsets.UTF_8)) {
            System.out.println("=== CineVault Transfer - TCP Key Log Client (Module 4) ===");
            System.out.print("Host [" + TcpKeyLogProtocol.DEFAULT_HOST + "]: ");
            String host = scanner.nextLine().trim();
            if (host.isEmpty()) {
                host = TcpKeyLogProtocol.DEFAULT_HOST;
            }
            System.out.print("Port [" + TcpKeyLogProtocol.DEFAULT_PORT + "]: ");
            String portStr = scanner.nextLine().trim();
            int port = portStr.isEmpty() ? TcpKeyLogProtocol.DEFAULT_PORT : Integer.parseInt(portStr);

            System.out.print("Ten file .vault [Teaser_4K.vault]: ");
            String fileName = scanner.nextLine().trim();
            if (fileName.isEmpty()) {
                fileName = "Teaser_4K.vault";
            }
            System.out.print("Ma khoa giai ma (Key) [CV-SECRET-2026]: ");
            String key = scanner.nextLine().trim();
            if (key.isEmpty()) {
                key = "CV-SECRET-2026";
            }

            Path localFile = TcpKeyLogProtocol.resolveSafeSharedFile(
                    Path.of(TcpKeyLogProtocol.DEFAULT_SHARED_DIR), fileName
            );
            long size = 0L;
            if (localFile != null) {
                try {
                    size = Files.size(localFile);
                    System.out.println("Tim thay file cuc bo: " + localFile + " (" + size + " byte)");
                } catch (IOException ioe) {
                    System.out.print("Khong doc duoc kich thuoc file (" + ioe.getMessage() + "), nhap kich thuoc byte [10240]: ");
                    String sizeStr = scanner.nextLine().trim();
                    size = sizeStr.isEmpty() ? 10240L : Long.parseLong(sizeStr);
                }
            } else {
                System.out.print("Kich thuoc byte [10240]: ");
                String sizeStr = scanner.nextLine().trim();
                size = sizeStr.isEmpty() ? 10240L : Long.parseLong(sizeStr);
            }

            TcpKeyLogClient client = new TcpKeyLogClient(host, port);
            SendResult result = client.sendKeyLog(fileName, key, size, localFile, true, false);
            printCliResult(result);
        }
    }

    private static void printCliResult(SendResult result) {
        System.out.println("-> GUI:  " + result.rawRequest());
        System.out.println("<- NHAN: " + result.rawResponse());
        System.out.printf("Trang thai: %s (%s) | RTT: %.2f ms%n",
                result.ackCode(), result.status(), result.rttMillis());
        System.out.println("Thong bao: " + result.message());
    }
}
