package com.cinevault.net;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

/**
 * Tiện ích giao thức truyền Key & Nhật ký TCP cho Module 4 (CineVault Transfer).
 * Hỗ trợ đóng gói chuỗi UTF-8, thoát ký tự đặc biệt, tính checksum MD5/CRC32
 * (mở rộng Chủ đề 5), kiểm tra toàn vẹn gói tin (PKT_CRC32), định dạng và phân tích log.
 */
public final class TcpKeyLogProtocol {

    public static final String DEFAULT_HOST = "127.0.0.1";
    public static final int DEFAULT_PORT = 9999;
    public static final String DEFAULT_SHARED_DIR = "shared_data";
    public static final String DEFAULT_LOG_FILE = "shared_data/server_log.txt";
    public static final int CHUNK_SIZE_BYTES = 100;

    public static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final Pattern MD5_PATTERN = Pattern.compile("^[0-9a-fA-F]{32}$");
    private static final Pattern CRC32_PATTERN = Pattern.compile("^[0-9a-fA-F]{8}$");
    private static final Pattern STRUCTURED_LOG_PATTERN = Pattern.compile(
            "^\\[(?<ts>[^\\]]+)]\\s+\\[CLIENT=(?<client>[^\\]]+)]\\s+\\[STATUS=(?<status>[^\\]]+)]\\s+\\[ACK=(?<ack>[^\\]]+)]\\s+(?<body>.*)$"
    );

    private TcpKeyLogProtocol() {
    }

    public static String nowTimestamp() {
        return LocalDateTime.now().format(TIMESTAMP_FORMAT);
    }

    /**
     * Làm sạch và thoát các ký tự đặc biệt để đảm bảo mỗi bản tin TCP nằm gọn trên 1 dòng.
     */
    public static String escape(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '|' -> sb.append("\\|");
                case '=' -> sb.append("\\=");
                case '\r', '\n' -> sb.append(' ');
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    public static String unescape(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' && i + 1 < value.length()) {
                sb.append(value.charAt(i + 1));
                i++;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    public static String sanitizeForLogValue(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('\r', ' ').replace('\n', ' ').replace('|', '/').trim();
    }

    /**
     * Tách chuỗi theo ký tự '|' không bị escape bằng '\'.
     */
    public static List<String> splitEscapedPipe(String line) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean escaped = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (escaped) {
                current.append(c);
                escaped = false;
            } else if (c == '\\') {
                current.append(c);
                escaped = true;
            } else if (c == '|') {
                parts.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        parts.add(current.toString());
        return parts;
    }

    /**
     * Tìm vị trí dấu '=' đầu tiên không bị escape.
     */
    private static int indexOfUnescapedEquals(String token) {
        boolean escaped = false;
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            if (escaped) {
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else if (c == '=') {
                return i;
            }
        }
        return -1;
    }

    public static Map<String, String> parseFields(String line) {
        Map<String, String> fields = new LinkedHashMap<>();
        if (line == null || line.isBlank()) {
            return fields;
        }
        for (String token : splitEscapedPipe(line)) {
            int eq = indexOfUnescapedEquals(token);
            if (eq > 0) {
                String key = unescape(token.substring(0, eq)).trim().toUpperCase(Locale.ROOT);
                String val = unescape(token.substring(eq + 1));
                fields.put(key, val);
            }
        }
        return fields;
    }

    /**
     * Đóng gói bản tin gửi Key qua TCP. Nếu bật includeChecksum, bổ sung MD5, CRC32 và PKT_CRC32.
     */
    public static BuiltPayload buildPayload(
            String vaultFileName,
            String decryptKey,
            long fileSize,
            boolean includeChecksum,
            String md5Hex,
            String crc32Hex,
            String timestamp,
            boolean simulateCorruption
    ) {
        String ts = (timestamp == null || timestamp.isBlank()) ? nowTimestamp() : timestamp;
        String safeFile = escape(vaultFileName == null ? "" : vaultFileName.trim());
        String safeKey = escape(decryptKey == null ? "" : decryptKey);

        StringBuilder body = new StringBuilder();
        body.append("FILE=").append(safeFile)
                .append("|KEY=").append(safeKey)
                .append("|SIZE=").append(fileSize);

        String sentMd5 = "";
        String sentCrc32 = "";
        String pktCrc32 = "";

        if (includeChecksum) {
            sentMd5 = (md5Hex == null) ? "" : md5Hex.trim().toLowerCase(Locale.ROOT);
            sentCrc32 = (crc32Hex == null) ? "" : crc32Hex.trim().toLowerCase(Locale.ROOT);
            if (simulateCorruption) {
                sentMd5 = corruptHexLastChar(sentMd5, 32);
                sentCrc32 = corruptHexLastChar(sentCrc32, 8);
            }
            body.append("|MD5=").append(escape(sentMd5))
                    .append("|CRC32=").append(escape(sentCrc32));
        }

        body.append("|TS=").append(escape(ts));
        String bodyStr = body.toString();

        if (includeChecksum) {
            pktCrc32 = computeCrc32Hex(bodyStr.getBytes(StandardCharsets.UTF_8));
            if (simulateCorruption) {
                pktCrc32 = corruptHexLastChar(pktCrc32, 8);
            }
            return new BuiltPayload(bodyStr + "|PKT_CRC32=" + pktCrc32, sentMd5, sentCrc32, pktCrc32, ts);
        }
        return new BuiltPayload(bodyStr, "", "", "", ts);
    }

    /**
     * Tách phần thân trước "|PKT_CRC32=" để server tự tính lại CRC32 của gói tin.
     */
    public static String extractBodyBeforePacketCrc(String rawLine) {
        if (rawLine == null) {
            return null;
        }
        List<String> tokens = splitEscapedPipe(rawLine);
        int pktIndex = -1;
        for (int i = 0; i < tokens.size(); i++) {
            int eq = indexOfUnescapedEquals(tokens.get(i));
            if (eq > 0) {
                String key = unescape(tokens.get(i).substring(0, eq)).trim().toUpperCase(Locale.ROOT);
                if ("PKT_CRC32".equals(key)) {
                    pktIndex = i;
                    break;
                }
            }
        }
        if (pktIndex <= 0) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < pktIndex; i++) {
            if (i > 0) {
                sb.append('|');
            }
            sb.append(tokens.get(i));
        }
        return sb.toString();
    }

    public static String corruptHexLastChar(String hex, int expectedLen) {
        if (hex == null || hex.isEmpty()) {
            return "f".repeat(expectedLen);
        }
        char last = hex.charAt(hex.length() - 1);
        char flipped = (last == '0' || last == 'a') ? 'f' : '0';
        return hex.substring(0, hex.length() - 1) + flipped;
    }

    public static boolean isValidMd5(String hex) {
        return hex != null && MD5_PATTERN.matcher(hex.trim()).matches();
    }

    public static boolean isValidCrc32(String hex) {
        return hex != null && CRC32_PATTERN.matcher(hex.trim()).matches();
    }

    public static String computeMd5Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            return bytesToHex(md.digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM khong ho tro thuat toan MD5", e);
        }
    }

    public static String computeCrc32Hex(byte[] data) {
        CRC32 crc32 = new CRC32();
        crc32.update(data);
        return String.format(Locale.ROOT, "%08x", crc32.getValue());
    }

    /**
     * Tính kích thước, MD5 và CRC32 theo luồng (stream) để hỗ trợ cả file .vault dung lượng lớn.
     */
    public static FileChecksums computeFileChecksums(Path file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            CRC32 crc32 = new CRC32();
            long totalBytes = 0;
            byte[] buffer = new byte[8192];
            try (FileInputStream fis = new FileInputStream(file.toFile())) {
                int read;
                while ((read = fis.read(buffer)) != -1) {
                    md.update(buffer, 0, read);
                    crc32.update(buffer, 0, read);
                    totalBytes += read;
                }
            }
            return new FileChecksums(
                    totalBytes,
                    bytesToHex(md.digest()),
                    String.format(Locale.ROOT, "%08x", crc32.getValue())
            );
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM khong ho tro thuat toan MD5", e);
        }
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format(Locale.ROOT, "%02x", b & 0xFF));
        }
        return sb.toString();
    }

    /**
     * Xác định file .vault nằm an toàn trong thư mục shared_data (chống path traversal).
     * Trả về null nếu tên file không hợp lệ hoặc không tồn tại cục bộ.
     */
    public static Path resolveSafeSharedFile(Path sharedDir, String fileName) {
        if (sharedDir == null || fileName == null) {
            return null;
        }
        String trimmed = fileName.trim();
        if (trimmed.isEmpty()
                || trimmed.contains("/")
                || trimmed.contains("\\")
                || trimmed.contains("..")
                || trimmed.contains(":")) {
            return null;
        }
        Path base = sharedDir.toAbsolutePath().normalize();
        Path candidate = base.resolve(trimmed).normalize();
        if (!candidate.startsWith(base) || !candidate.getParent().equals(base)) {
            return null;
        }
        return Files.isRegularFile(candidate) ? candidate : null;
    }

    /**
     * Tạo file .vault mẫu trong thư mục shared_data (mã hóa XOR từng khối 100 byte tương tự Module 1)
     * để kiểm thử nhanh Module 4 ngay cả khi chưa chạy Module 1.
     */
    public static SampleVaultResult createSampleVaultFile(Path sharedDir, String fileName, int sizeBytes, String key)
            throws IOException {
        String safeName = (fileName == null || fileName.isBlank()) ? "Teaser_4K.vault" : fileName.trim();
        if (safeName.contains("/") || safeName.contains("\\") || safeName.contains("..") || safeName.contains(":")) {
            throw new IllegalArgumentException("Ten file .vault khong duoc chua duong dan dac biet: " + safeName);
        }
        if (!safeName.toLowerCase(Locale.ROOT).endsWith(".vault")) {
            safeName = safeName + ".vault";
        }
        Files.createDirectories(sharedDir);
        Path target = sharedDir.toAbsolutePath().normalize().resolve(safeName);

        byte[] keyBytes = (key == null || key.isEmpty() ? "CINEVAULT_KEY" : key).getBytes(StandardCharsets.UTF_8);
        int effectiveSize = Math.max(CHUNK_SIZE_BYTES, sizeBytes);
        byte[] chunk = new byte[CHUNK_SIZE_BYTES];

        int written = 0;
        try (FileOutputStream fos = new FileOutputStream(target.toFile())) {
            while (written < effectiveSize) {
                int len = Math.min(CHUNK_SIZE_BYTES, effectiveSize - written);
                for (int i = 0; i < len; i++) {
                    byte plain = (byte) ((written + i * 31 + 0x5A) & 0xFF);
                    chunk[i] = (byte) (plain ^ keyBytes[(written + i) % keyBytes.length]);
                }
                fos.write(chunk, 0, len);
                written += len;
            }
        }
        FileChecksums checksums = computeFileChecksums(target);
        return new SampleVaultResult(target, safeName, checksums);
    }

    /**
     * Định dạng một dòng ghi vào server_log.txt (dễ đọc trực tiếp và dễ phân tích cho JTable).
     */
    public static String formatLogLine(LogEntry entry) {
        StringBuilder sb = new StringBuilder();
        sb.append('[').append(sanitizeForLogValue(entry.timestamp())).append("] ")
                .append("[CLIENT=").append(sanitizeForLogValue(entry.clientAddress())).append("] ")
                .append("[STATUS=").append(sanitizeForLogValue(entry.status())).append("] ")
                .append("[ACK=").append(sanitizeForLogValue(entry.ackCode())).append("] ");

        if ("RAW".equals(entry.status())) {
            sb.append("RAW=").append(sanitizeForLogValue(entry.rawBody()));
        } else {
            sb.append("FILE=").append(sanitizeForLogValue(entry.vaultFile()))
                    .append(" | KEY=").append(sanitizeForLogValue(entry.decryptKey()))
                    .append(" | SIZE=").append(entry.fileSize());
            if (entry.md5() != null && !entry.md5().isBlank()) {
                sb.append(" | MD5=").append(sanitizeForLogValue(entry.md5()));
            }
            if (entry.crc32() != null && !entry.crc32().isBlank()) {
                sb.append(" | CRC32=").append(sanitizeForLogValue(entry.crc32()));
            }
            if (entry.note() != null && !entry.note().isBlank()) {
                sb.append(" | NOTE=").append(sanitizeForLogValue(entry.note()));
            }
        }
        return sb.toString();
    }

    /**
     * Phân tích một dòng trong server_log.txt thành đối tượng LogEntry để hiển thị trên bảng.
     */
    public static LogEntry parseLogLine(String line) {
        if (line == null || line.isBlank()) {
            return null;
        }
        Matcher matcher = STRUCTURED_LOG_PATTERN.matcher(line.trim());
        if (!matcher.matches()) {
            return new LogEntry("", "-", "LEGACY", "-", "", "", -1, "", "", line.trim(), line.trim());
        }
        String ts = matcher.group("ts");
        String client = matcher.group("client");
        String status = matcher.group("status");
        String ack = matcher.group("ack");
        String body = matcher.group("body");

        if (body.startsWith("RAW=")) {
            return new LogEntry(ts, client, status, ack, "-", "-", -1, "", "", body.substring(4), line);
        }

        String file = "";
        String key = "";
        long size = -1;
        String md5 = "";
        String crc32 = "";
        String note = "";

        String[] segments = body.split("\\s+\\|\\s+");
        for (String seg : segments) {
            int eq = seg.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String k = seg.substring(0, eq).trim().toUpperCase(Locale.ROOT);
            String v = seg.substring(eq + 1).trim();
            switch (k) {
                case "FILE" -> file = v;
                case "KEY" -> key = v;
                case "SIZE" -> {
                    try {
                        size = Long.parseLong(v);
                    } catch (NumberFormatException ignored) {
                        size = -1;
                    }
                }
                case "MD5" -> md5 = v;
                case "CRC32" -> crc32 = v;
                case "NOTE" -> note = v;
                default -> {
                    // ignore unknown fields
                }
            }
        }
        return new LogEntry(ts, client, status, ack, file, key, size, md5, crc32, note, body);
    }

    public static String buildResponseLine(
            String ackCode,
            String status,
            String vaultFile,
            long fileSize,
            String reason,
            String message,
            String timestamp
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append(ackCode)
                .append("|STATUS=").append(escape(status));
        if (vaultFile != null && !vaultFile.isBlank()) {
            sb.append("|FILE=").append(escape(vaultFile));
        }
        if (fileSize >= 0) {
            sb.append("|SIZE=").append(fileSize);
        }
        sb.append("|LOGGED=true");
        if (reason != null && !reason.isBlank()) {
            sb.append("|REASON=").append(escape(reason));
        }
        if (message != null && !message.isBlank()) {
            sb.append("|MSG=").append(escape(message));
        }
        sb.append("|TIME=").append(escape(timestamp));
        return sb.toString();
    }

    public static ParsedResponse parseResponseLine(String rawResponse) {
        if (rawResponse == null || rawResponse.isBlank()) {
            return new ParsedResponse("ERROR", "EMPTY_RESPONSE", "", "Server khong tra ve phan hoi", "", "");
        }
        List<String> parts = splitEscapedPipe(rawResponse.trim());
        String ackCode = parts.get(0).trim().toUpperCase(Locale.ROOT);
        Map<String, String> fields = new LinkedHashMap<>();
        for (int i = 1; i < parts.size(); i++) {
            int eq = indexOfUnescapedEquals(parts.get(i));
            if (eq > 0) {
                fields.put(
                        unescape(parts.get(i).substring(0, eq)).trim().toUpperCase(Locale.ROOT),
                        unescape(parts.get(i).substring(eq + 1))
                );
            }
        }
        return new ParsedResponse(
                ackCode,
                fields.getOrDefault("STATUS", ""),
                fields.getOrDefault("REASON", ""),
                fields.getOrDefault("MSG", rawResponse),
                fields.getOrDefault("TIME", ""),
                rawResponse
        );
    }

    public record FileChecksums(long sizeBytes, String md5Hex, String crc32Hex) {
    }

    public record BuiltPayload(String rawLine, String md5Hex, String crc32Hex, String packetCrc32, String timestamp) {
    }

    public record SampleVaultResult(Path path, String fileName, FileChecksums checksums) {
    }

    public record LogEntry(
            String timestamp,
            String clientAddress,
            String status,
            String ackCode,
            String vaultFile,
            String decryptKey,
            long fileSize,
            String md5,
            String crc32,
            String note,
            String rawBody
    ) {
    }

    public record ParsedResponse(
            String ackCode,
            String status,
            String reason,
            String message,
            String serverTime,
            String rawLine
    ) {
    }
}
