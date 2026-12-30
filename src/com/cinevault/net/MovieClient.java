package com.cinevault.net;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.zip.CRC32;
import java.util.zip.GZIPInputStream;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Bài 5 và 6. Dùng URLConnection qua HTTPS hoặc Socket TCP trực tiếp trong LAN. */
public final class MovieClient {
    private static final long MAX_BYTES = 512L * 1024 * 1024; // Cùng giới hạn của VaultProtocol trên web.
    private final String host;
    private final int port;
    private final URI web;
    private volatile String session;

    public static final class LoginRequired extends IOException {
        public LoginRequired() { super("Phiên đã hết hạn. Hãy đăng nhập lại."); }
    }

    public static final class ChatUnavailable extends IOException {
        public ChatUnavailable() { super("Máy chủ chưa hỗ trợ chat. Hãy cập nhật Server."); }
    }

    public record Movie(String name, long bytes) {
        public String title() {
            return name.substring(0, name.length() - ".vault".length());
        }
    }

    public record Letter(Movie movie, String id, String key) {}
    public record ChatMessage(long id, long sentAt, boolean fromServer, String text) {}

    public MovieClient(String host, int port) {
        this.host = host;
        this.port = port;
        this.web = null;
    }

    private MovieClient(URI web) {
        this.web = web;
        this.host = web.getHost();
        this.port = web.getPort();
    }

    public static MovieClient online(String address) {
        String base = address.trim().replaceFirst("/+$", "");
        URI uri = URI.create(base.endsWith("/movie-tcp") ? base : base + "/movie-tcp");
        boolean local = "http".equalsIgnoreCase(uri.getScheme())
                && ("127.0.0.1".equals(uri.getHost()) || "localhost".equalsIgnoreCase(uri.getHost()));
        if (uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null
                || uri.getFragment() != null || uri.getPort() > 65535 || uri.getPort() == 0
                || (!local && !"https".equalsIgnoreCase(uri.getScheme()))) {
            throw new IllegalArgumentException("Địa chỉ web không hợp lệ.");
        }
        return new MovieClient(uri);
    }

    /** Base64 phân cách dữ liệu UTF-8 với dấu | của giao thức. Chỉ dùng TCP trực tiếp trong mạng tin cậy. */
    public void login(String username, char[] password) throws IOException {
        String name = username.strip();
        if (name.isEmpty() || name.length() > 150 || password.length == 0 || password.length > 128) {
            throw new IOException("Hãy nhập tên đăng nhập và mật khẩu.");
        }
        var encoder = Base64.getEncoder();
        ByteBuffer encoded = UTF_8.encode(CharBuffer.wrap(password));
        byte[] bytes = new byte[encoded.remaining()];
        encoded.get(bytes);
        if (encoded.hasArray()) Arrays.fill(encoded.array(), (byte) 0);
        session = null;
        try (Connection c = new Connection("MOVIE|LOGIN|" + encoder.encodeToString(name.getBytes(UTF_8))
                + "|" + encoder.encodeToString(bytes))) {
            String[] fields = c.readLine().split("\\|", -1);
            if (fields.length != 3 || !"ACK".equals(fields[0]) || !"LOGIN".equals(fields[1])
                    || !fields[2].matches("[A-Za-z0-9_-]{43}")) {
                throw new IOException("Máy chủ không hỗ trợ đăng nhập CineVault.");
            }
            session = fields[2];
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    public void logout() throws IOException {
        String old = session;
        session = null;
        if (old == null) return;
        try (Connection c = new Connection("MOVIE|LOGOUT|" + old)) {
            if (!"ACK|LOGOUT".equals(c.readLine())) throw new IOException("Chưa xác nhận đăng xuất.");
        }
    }

    private String command(String action) throws LoginRequired {
        String token = session;
        if (token == null) throw new LoginRequired();
        return "MOVIE|" + action + "|" + token;
    }

    /** Câu 4. Chỉ nhận tin mới của chính tài khoản đã đăng nhập. */
    public List<ChatMessage> chatSince(long after) throws IOException {
        List<ChatMessage> messages = new ArrayList<>();
        try (Connection c = new Connection(command("CHAT") + "|" + after)) {
            if (!"ACK|CHAT".equals(c.readLine())) throw new ChatUnavailable();
            String line;
            while (!"END".equals(line = c.readLine())) {
                String[] parts = line.split("\\|", -1);
                if (parts.length != 5 || !"MSG".equals(parts[0]) || messages.size() >= 100
                        || !("SERVER".equals(parts[3]) || "CLIENT".equals(parts[3]))) {
                    throw new IOException("Phản hồi chat không hợp lệ.");
                }
                long id = Long.parseLong(parts[1]);
                String body = new String(Base64.getDecoder().decode(parts[4]), UTF_8);
                if (id <= after || body.isBlank() || body.length() > 500) {
                    throw new IOException("Tin nhắn không hợp lệ.");
                }
                messages.add(new ChatMessage(id, Long.parseLong(parts[2]), "SERVER".equals(parts[3]), body));
                after = id;
            }
        } catch (IllegalArgumentException e) {
            throw new IOException("Không đọc được tin nhắn.", e);
        }
        return messages;
    }

    public void sendMessage(String text) throws IOException {
        String body = text.strip();
        if (body.isBlank() || body.length() > 500 || body.chars().anyMatch(Character::isISOControl)) {
            throw new IOException("Nhập tin nhắn một dòng, từ 1 đến 500 ký tự.");
        }
        String encoded = Base64.getEncoder().encodeToString(body.getBytes(UTF_8));
        try (Connection c = new Connection(command("SEND") + "|" + encoded)) {
            if (!c.readLine().matches("ACK\\|SENT\\|[1-9][0-9]*")) {
                throw new IOException("Server chưa xác nhận tin nhắn.");
            }
        }
    }

    public List<Movie> movies() throws IOException {
        List<Movie> result = new ArrayList<>();
        try (Connection c = new Connection(command("LIST"))) {
            if (!"ACK|LIST".equals(c.readLine())) {
                throw new IOException("Server chưa hỗ trợ xem phim. Kiểm tra cổng TCP và bản web đang chạy.");
            }
            String line;
            while (!"END".equals(line = c.readLine())) {
                String[] fields = line.split("\\|", -1);
                if (fields.length != 3 || !"FILE".equals(fields[0]) || !fields[1].endsWith(".vault")) {
                    throw new IOException("Danh sách phim không hợp lệ.");
                }
                long size = Long.parseLong(fields[2]);
                if (size <= 0 || size > MAX_BYTES || fields[1].length() <= ".vault".length()) {
                    throw new IOException("Tên hoặc dung lượng phim không hợp lệ.");
                }
                result.add(new Movie(fields[1], size));
            }
        } catch (NumberFormatException e) {
            throw new IOException("Dung lượng phim không hợp lệ.", e);
        }
        return result;
    }

    public Letter request(Movie movie) throws IOException {
        try (Connection c = new Connection(command("REQUEST") + "|" + movie.name())) {
            String[] fields = c.readLine().split("\\|", -1);
            if (fields.length != 5 || !"ACK".equals(fields[0]) || !"KEY".equals(fields[1])
                    || !movie.name().equals(fields[2]) || fields[3].isBlank() || !fields[4].matches("[0-9]{6}")) {
                throw new IOException("Thư trả về không khớp yêu cầu.");
            }
            return new Letter(movie, fields[3], fields[4]);
        }
    }

    /** Chỉ server quyết định key nào được xem phim nào. */
    public Path watch(Letter letter, String enteredKey, Path directory, IntConsumer progress) throws IOException {
        if (!enteredKey.matches("[0-9]{6}")) throw new IOException("Hãy nhập đủ 6 chữ số trong thư.");
        Movie movie = letter.movie();
        String command = command("WATCH") + "|" + movie.name() + "|" + letter.id() + "|" + enteredKey;
        try (Connection c = new Connection(command)) {
            String[] fields = c.readLine().split("\\|", -1);
            if (fields.length != 9 || !"ACK".equals(fields[0]) || !"VAULT".equals(fields[1])
                    || !movie.name().equals(fields[2]) || !Long.toString(movie.bytes()).equals(fields[3])
                    || !fields[4].matches("[a-f0-9]{8}") || fields[5].isEmpty() || !"GZIP".equals(fields[6])
                    || movie.bytes() < 12 || movie.bytes() > MAX_BYTES) {
                throw new IOException("Gói phim đã thay đổi. Hãy tải lại danh sách.");
            }
            Files.createDirectories(directory);
            // Không dùng đường dẫn do máy chủ gửi để ghi trực tiếp xuống đĩa.
            String name = movie.title().replaceAll("[^\\p{L}\\p{N} _-]", "_");
            String prefix = "decoded_" + name.substring(0, Math.min(name.length(), 64)) + "-";
            Path temp = Files.createTempFile(directory, prefix, ".part");
            temp.toFile().deleteOnExit();
            try {
                String extension = c.receive(temp, movie.bytes(), fields[4], fields[5].getBytes(UTF_8), progress);
                Path video = temp.resolveSibling(temp.getFileName().toString().replace(".part", extension));
                Files.move(temp, video);
                c.ack("ACK|" + movie.bytes() + "|" + fields[4]);
                return video;
            } catch (IOException e) {
                c.ack("NACK");
                throw e;
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (SocketTimeoutException e) {
            throw new IOException("Quá thời gian chờ nhận phim. Hãy thử lại.", e);
        }
    }

    private final class Connection implements AutoCloseable {
        private final boolean chat;
        private Socket socket;
        private HttpURLConnection http;
        private PrintWriter out;
        final BufferedInputStream in;

        Connection(String command) throws IOException {
            chat = command.startsWith("MOVIE|CHAT|") || command.startsWith("MOVIE|SEND|");
            if (web != null) {
                http = (HttpURLConnection) web.toURL().openConnection();
                try {
                    in = openWeb(command);
                } catch (IOException e) {
                    http.disconnect();
                    throw e;
                }
                return;
            }
            socket = new Socket();
            try {
                socket.connect(new InetSocketAddress(host, port), 3000);
                socket.setSoTimeout(chat ? 8000 : 45000);
                in = new BufferedInputStream(socket.getInputStream());
                out = new PrintWriter(socket.getOutputStream(), true, UTF_8);
                out.println(command);
            } catch (IOException e) {
                socket.close();
                throw new IOException("Không kết nối được " + host + ":" + port + ". Kiểm tra server TCP.", e);
            }
        }

        // Bài 05. Máy ở ngoài LAN dùng URLConnection, web chuyển lệnh đến Socket TCP nội bộ.
        private BufferedInputStream openWeb(String command) throws IOException {
            http.setConnectTimeout(8000);
            http.setReadTimeout(chat ? 8000 : 45000);
            http.setInstanceFollowRedirects(false);
            http.setUseCaches(false);
            http.setDoOutput(true);
            http.setRequestMethod("POST");
            http.setRequestProperty("Content-Type", "application/octet-stream");
            http.setRequestProperty("Accept-Encoding", "identity");
            byte[] bytes = command.getBytes(UTF_8);
            http.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream body = http.getOutputStream()) {
                body.write(bytes);
            }
            int status = http.getResponseCode();
            if (status == 404 || status == 405) {
                throw new IOException("Không tìm thấy /movie-tcp. Hãy kiểm tra địa chỉ web.");
            }
            if (status != 200) throw new IOException("Web trả lỗi HTTP " + status + ". Kiểm tra máy chủ " + host + ".");
            if (http.getContentType() == null || http.getContentType().startsWith("text/html")) {
                throw new IOException("Địa chỉ này trả về trang HTML. Kiểm tra đường dẫn web CineVault.");
            }
            return new BufferedInputStream(http.getInputStream());
        }

        // Qua web, máy chủ HTTP xác nhận gói nén. App vẫn kiểm tra lại CRC32 sau giải nén.
        void ack(String reply) {
            if (out != null) out.println(reply);
        }

        // Dùng cùng một bộ đệm cho cả dòng UTF-8 và phần nhị phân ngay sau dòng đó.
        String readLine() throws IOException {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            int b;
            while ((b = in.read()) != '\n') {
                if (b == -1) throw new IOException("Server ngắt kết nối trước khi trả đủ dữ liệu.");
                if (bytes.size() >= 8192) throw new IOException("Phản hồi quá dài.");
                if (b != '\r') bytes.write(b);
            }
            String line = bytes.toString(UTF_8);
            if ("NACK|LOGIN_REQUIRED".equals(line)) {
                session = null;
                throw new LoginRequired();
            }
            if ("NACK|LOGIN_FAILED".equals(line)) throw new IOException("Tên đăng nhập hoặc mật khẩu chưa đúng.");
            // Bản Server cũ chỉ hiểu lệnh xem phim.
            if (chat && "NACK|Lệnh xem phim không hợp lệ.".equals(line)) throw new ChatUnavailable();
            if (line.startsWith("NACK|")) throw new IOException(line.substring(5));
            return line;
        }

        // Bài 4 và M1. Tính CRC trên .vault trước khi XOR, giữ vị trí khóa giữa các khối.
        String receive(Path temp, long size, String expectedCrc, byte[] secret, IntConsumer progress)
                throws IOException {
            CRC32 crc = new CRC32();
            byte[] block = new byte[100];
            long total = 0;
            int previous = -1;
            String extension = ".mp4";
            // Socket còn dùng để gửi ACK nên không đóng luồng gốc khi kết thúc giải nén.
            var source = new java.io.FilterInputStream(in) { @Override public void close() {} };
            try (var gzip = new GZIPInputStream(source, 65536);
                 var file = new BufferedOutputStream(Files.newOutputStream(temp))) {
                while (total < size) {
                    int length = (int) Math.min(block.length, size - total);
                    if (gzip.readNBytes(block, 0, length) != length) throw new IOException("Phim nhận chưa đủ byte.");
                    crc.update(block, 0, length);
                    for (int i = 0; i < length; i++) {
                        block[i] ^= secret[(int) ((total + i) % secret.length)];
                    }
                    if (total == 0) {
                        if (block[0] == 0x1A && block[1] == 0x45 && block[2] == (byte) 0xDF && block[3] == (byte) 0xA3) {
                            extension = ".mkv";
                        } else if (block[4] != 'f' || block[5] != 't' || block[6] != 'y' || block[7] != 'p') {
                            throw new IOException("Không nhận diện được video. Hãy kiểm tra khóa đóng gói và nhật ký TCP.");
                        }
                    }
                    file.write(block, 0, length);
                    total += length;
                    int percent = (int) (100 * total / size);
                    if (percent != previous) progress.accept(percent);
                    previous = percent;
                }
                if (gzip.read() != -1 || !String.format("%08x", crc.getValue()).equals(expectedCrc)) {
                    throw new IOException("Dữ liệu phim bị lỗi. Hãy tải lại.");
                }
                return extension;
            }
        }

        @Override
        public void close() throws IOException {
            if (socket != null) socket.close();
            else {
                try {
                    in.close();
                } finally {
                    http.disconnect();
                }
            }
        }
    }
}
