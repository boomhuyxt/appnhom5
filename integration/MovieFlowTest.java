import com.cinevault.core.VideoCipherService;
import com.cinevault.net.TcpKeyLogClient;
import com.cinevault.net.TcpKeyLogServer;
import com.cinevault.net.MovieClient;
import com.cinevault.net.MovieTcpBridge;
import com.sun.net.httpserver.HttpServer;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Dùng server thật của web trên cổng trống, không sửa kho phim và log của nhóm. */
public class MovieFlowTest {
    private static final Path SAMPLE = Path.of("../webnhoms5/shared_data/sample_cinevault.mp4");
    public static void main(String[] args) {
        try {
            run();
        } catch (Exception | AssertionError e) {
            e.printStackTrace();
            System.exit(1);
        }
        System.exit(0); // Dừng cả RMI nhúng trong tiến trình kiểm thử.
    }

    static void run() throws Exception {
        Path dir = Files.createTempDirectory(Path.of("build"), "test-phim-");
        Path vault = dir.resolve("Buổi tối.vault");
        Path custom = dir.resolve("Phim thứ hai.vault");
        Path log = dir.resolve("server_log.txt");
        Files.copy(Path.of("../webnhoms5/shared_data/sample_cinevault.vault"), vault);
        TcpKeyLogServer server = new TcpKeyLogServer("127.0.0.1", 0, log);
        server.start();
        try {
            MovieClient client = new MovieClient("127.0.0.1", server.getPort());
            expectError(() -> client.request(new MovieClient.Movie("../ngoai.vault", 1)), "không có trong kho");
            expectError(() -> client.request(new MovieClient.Movie("server_log.txt", 1)), "không có trong kho");
            var movie = new MovieClient.Movie("Buổi tối.vault", 725645);
            check(client.movies().equals(List.of(movie)), "Chỉ liệt kê .vault, đúng tên và số byte");
            var letter = client.request(movie);
            check(letter.movie().equals(movie) && letter.key().matches("[0-9]{6}"), "Thư có key của phim đã chọn");
            var another = client.request(movie);
            check(!another.key().equals(letter.key()), "Mỗi lần yêu cầu có key riêng");
            check(Files.readString(log).contains("Buổi tối.vault"), "Yêu cầu hiện trong nhật ký M4");
            expectError(() -> client.watch(letter, another.key(), dir, p -> {}), "Key không đúng");
            try (var files = Files.list(dir)) {
                check(files.noneMatch(p -> p.toString().endsWith(".mp4")), "Sai key không tạo video");
            }
            verifyPlayback(client, letter, dir);

            String packingKey = "Khóa khác của nhóm 5";
            new VideoCipherService(dir).packVideoToVault(SAMPLE, custom, packingKey, false, true);
            var sender = new TcpKeyLogClient("127.0.0.1", server.getPort());
            check(sender.sendKeyLogFromFile(custom, packingKey, "PACKED_OK", false).acknowledged(),
                    "M4 vẫn nhận key đóng gói từ web");
            var secondFilm = new MovieClient.Movie(custom.getFileName().toString(), Files.size(custom));
            var secondMail = client.request(secondFilm);
            expectError(() -> client.watch(secondMail, letter.key(), dir, p -> {}), "Key không đúng");
            var changedFilm = new MovieClient.Letter(secondFilm, letter.id(), letter.key());
            expectError(() -> client.watch(changedFilm, letter.key(), dir, p -> {}), "Key không đúng");
            verifyPlayback(client, secondMail, dir);
            testWeb(server.getPort(), secondFilm, dir);

            Files.copy(custom, vault, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            expectError(() -> client.watch(letter, letter.key(), dir, p -> {}), "Phim đã đổi");
            Files.delete(custom);
            expectError(() -> client.watch(secondMail, secondMail.key(), dir, p -> {}), "bị xóa");
            brokenTransfer(dir, letter, true);
            brokenTransfer(dir, letter, false);
        } finally {
            server.stop();
            Files.deleteIfExists(log);
            Files.deleteIfExists(vault);
            Files.deleteIfExists(custom);
            Files.delete(dir);
        }
    }

    // Bài 05. Bộ HTTP của JDK dùng cùng hàm chuyển tiếp với servlet trên web.
    static void testWeb(int tcpPort, MovieClient.Movie movie, Path dir) throws Exception {
        HttpServer http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        http.createContext("/movie-tcp", exchange -> {
            try (exchange) {
                String command = new String(exchange.getRequestBody().readAllBytes(), UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/octet-stream");
                exchange.sendResponseHeaders(200, 0);
                MovieTcpBridge.forward("127.0.0.1", tcpPort, command, exchange.getResponseBody());
            }
        });
        http.start();
        try {
            var web = MovieClient.online("http://127.0.0.1:" + http.getAddress().getPort() + "/");
            check(web.movies().contains(movie), "URL của web trả đúng kho phim TCP");
            var mail = web.request(movie);
            expectError(() -> web.watch(mail, "000000", dir, p -> {}), "Key không đúng");
            verifyPlayback(web, mail, dir);
        } finally {
            http.stop(0);
        }
    }

    // Đầu gửi thử lần lượt ngắt giữa chừng và gửi sai CRC32.
    static void brokenTransfer(Path dir, MovieClient.Letter letter, boolean truncate) throws Exception {
        byte[] bytes = Files.readAllBytes(SAMPLE.resolveSibling("sample_cinevault.vault"));
        try (var socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            socket.setSoTimeout(5000);
            String[] reply = new String[1];
            Thread sender = new Thread(() -> {
                try (Socket s = socket.accept()) {
                    s.setSoTimeout(5000);
                    var in = new BufferedReader(new InputStreamReader(s.getInputStream(), UTF_8));
                    in.readLine();
                    var out = s.getOutputStream();
                    String head = "ACK|VAULT|" + letter.movie().name() + "|" + bytes.length
                            + "|00000000|" + VideoCipherService.DEFAULT_SECRET_KEY + "\n";
                    out.write(head.getBytes(UTF_8));
                    out.write(bytes, 0, truncate ? 101 : bytes.length);
                    s.shutdownOutput();
                    reply[0] = in.readLine();
                } catch (IOException e) {
                    reply[0] = e.toString();
                }
            });
            sender.start();
            var client = new MovieClient("127.0.0.1", socket.getLocalPort());
            expectError(() -> client.watch(letter, letter.key(), dir, p -> {}),
                    truncate ? "chưa đủ byte" : "Dữ liệu phim bị lỗi");
            sender.join();
            check("NACK".equals(reply[0]), "Client báo NACK cho server khi tệp lỗi");
            try (var files = Files.list(dir)) {
                check(files.noneMatch(p -> p.toString().endsWith(".part") || p.toString().endsWith(".mp4")),
                        "Không giữ tệp dở hoặc phim hỏng");
            }
        }
    }

    static void verifyPlayback(MovieClient client, MovieClient.Letter letter, Path dir) throws IOException {
        Path played = client.watch(letter, letter.key(), dir, p -> {});
        try {
            check(Files.mismatch(played, SAMPLE) == -1, letter.movie().title() + " trùng từng byte với bản gốc");
        } finally {
            Files.delete(played);
        }
    }

    interface Action { void run() throws IOException; }

    static void expectError(Action action, String text) throws IOException {
        try {
            action.run();
            throw new AssertionError("Phải từ chối " + text);
        } catch (IOException expected) {
            check(expected.getMessage().contains(text), expected.getMessage());
        }
    }

    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        System.out.println("OK  " + message);
    }
}
