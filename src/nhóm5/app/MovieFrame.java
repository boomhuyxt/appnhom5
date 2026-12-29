package nhóm5.app;

import com.cinevault.net.MovieClient;
import com.cinevault.net.MovieClient.Letter;
import com.cinevault.net.MovieClient.Movie;
import java.awt.*;
import java.io.IOException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import static nhóm5.app.View.*;

/** Máy khách CineVault. Hộp thư chỉ thuộc cửa sổ và máy chủ đang kết nối. */
class MovieFrame extends JFrame {
    private static final long serialVersionUID = 1L;
    private record Mail(Letter letter, String time) {}

    private final JTextField host = field("https://www.manage365.click/", 18);
    private final JTextField port = field("9999", 4);
    private final JLabel portLabel = label("Cổng TCP", 14, MUTED, false);
    private final JButton connect = button("Kết nối", false);
    private final JLabel state = label("Chưa kết nối", 14, MUTED, true);
    private final JLabel status = label(" ", 14, MUTED, false);
    private final JProgressBar progress = new JProgressBar();

    private final DefaultListModel<Movie> movies = new DefaultListModel<>();
    private final DefaultListModel<Mail> mail = new DefaultListModel<>();
    private final JList<Movie> catalog = new JList<>(movies);
    private final JList<Mail> inbox = new JList<>(mail);
    private final JLabel filmCount = label("0 phim", 14, CYAN, true);
    private final JLabel mailCount = label("0 thư", 14, CYAN, true);
    private final JButton request = button("Gửi yêu cầu xem phim", true);
    private final JTextField key = field("", 6);
    private final JTextField entered = field("", 6);
    private final JButton copy = button("Sao chép", false);
    private final JButton watch = button("Xem phim", true);
    private final CardLayout mailLayout = new CardLayout();
    private final JPanel mailBody = panel(mailLayout);
    private final CardLayout listLayout = new CardLayout();
    private final JPanel listBody = panel(listLayout);
    private final JLabel emptyList = label("Kết nối máy chủ để lấy danh sách phim.", 15, MUTED, false);
    private transient MovieClient client;
    private String endpoint = "";
    private boolean busy;

    MovieFrame() {
        super("CineVault  |  Xem phim • Nhóm 5");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(900, 620));
        setSize(1040, 680);
        setLocationRelativeTo(null);
        UIManager.put("Button.disabledText", MUTED);
        JPanel root = new JPanel(new BorderLayout(0, 20));
        root.setBackground(BG);
        root.setBorder(new EmptyBorder(20, 26, 16, 26));
        root.add(header(), BorderLayout.NORTH);
        JPanel main = panel(new GridLayout(1, 2, 18, 0));
        main.add(moviePanel());
        main.add(mailPanel());
        root.add(main);
        JPanel footer = panel(new BorderLayout(16, 0));
        footer.add(status);
        progress.setPreferredSize(new Dimension(180, 16));
        progress.setVisible(false);
        footer.add(progress, BorderLayout.EAST);
        root.add(footer, BorderLayout.SOUTH);
        setContentPane(root);

        connect.addActionListener(e -> connect());
        DocumentListener addressChanged = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { updateAddress(); }
            @Override public void removeUpdate(DocumentEvent e) { updateAddress(); }
            @Override public void changedUpdate(DocumentEvent e) { updateAddress(); }
        };
        host.getDocument().addDocumentListener(addressChanged);
        port.getDocument().addDocumentListener(addressChanged);
        host.addActionListener(e -> connect());
        port.addActionListener(e -> connect());
        request.addActionListener(e -> requestMovie());
        watch.addActionListener(e -> watchMovie());
        entered.addActionListener(e -> watch.doClick());
        copy.addActionListener(e -> {
            key.selectAll();
            key.copy();
            entered.requestFocusInWindow();
            entered.selectAll();
            message("Đã sao chép key. Dán bằng Ctrl + V rồi nhấn Enter để xem phim.", CYAN);
        });
        catalog.addListSelectionListener(e -> refreshButtons());
        inbox.addListSelectionListener(e -> {
            Mail selected = inbox.getSelectedValue();
            key.setText(selected == null ? "" : selected.letter().key());
            if (selected != null) catalog.setSelectedValue(selected.letter().movie(), true);
            entered.setText("");
            refreshButtons();
        });
        refreshButtons();
    }

    private JPanel header() {
        JPanel top = panel(new BorderLayout(12, 0));
        JLabel logo = label(" CV ", 20, BG, true);
        logo.setBackground(GOLD);
        logo.setOpaque(true);
        logo.setHorizontalAlignment(SwingConstants.CENTER);
        logo.setPreferredSize(new Dimension(54, 54));
        top.add(logo, BorderLayout.WEST);
        JPanel brand = panel(new GridLayout(2, 1));
        brand.add(label("CineVault", 23, TEXT, true));
        brand.add(state);
        top.add(brand);
        JPanel address = panel(new FlowLayout(FlowLayout.RIGHT, 8, 7));
        JLabel hostLabel = label("Máy chủ", 14, MUTED, false);
        host.setToolTipText("Nhập liên kết HTTPS hoặc IP máy chạy server TCP, ví dụ 127.0.0.1");
        portLabel.setVisible(false);
        port.setVisible(false);
        hostLabel.setLabelFor(host);
        portLabel.setLabelFor(port);
        address.add(hostLabel);
        address.add(host);
        address.add(portLabel);
        address.add(port);
        address.add(connect);
        top.add(address, BorderLayout.EAST);
        return top;
    }

    private JPanel moviePanel() {
        JPanel card = card("Kho phim", filmCount);
        catalog.setCellRenderer((list, film, i, selected, focus) ->
                row("▶", film.title(), String.format(Locale.forLanguageTag("vi-VN"),
                        "%.2f MB   ·   .vault", film.bytes() / 1_000_000.0), selected));
        emptyList.setHorizontalAlignment(SwingConstants.CENTER);
        listBody.add(emptyList, "empty");
        listBody.add(scroll(catalog), "list");
        card.add(listBody);
        card.add(request, BorderLayout.SOUTH);
        return card;
    }

    private JPanel mailPanel() {
        JPanel card = card("Hộp thư", mailCount);
        JPanel empty = panel(new GridLayout(3, 1, 0, 4));
        JLabel envelope = label("✉", 38, CYAN, false);
        envelope.setFont(new Font("Segoe UI Symbol", Font.PLAIN, 36));
        empty.add(envelope);
        empty.add(label("Chưa có thư", 18, TEXT, true));
        empty.add(label("Gửi yêu cầu từ kho phim để nhận key.", 14, MUTED, false));
        for (Component c : empty.getComponents()) ((JLabel) c).setHorizontalAlignment(SwingConstants.CENTER);
        JPanel centered = panel(new GridBagLayout());
        centered.add(empty);
        mailBody.add(centered, "empty");
        inbox.setCellRenderer((list, item, i, selected, focus) ->
                row("✉", item.letter().movie().title(), "CineVault   ·   " + item.time(), selected));
        mailBody.add(scroll(inbox), "list");
        card.add(mailBody);

        JPanel form = panel(new GridLayout(2, 1, 0, 10));
        key.setEditable(false);
        key.setHorizontalAlignment(JTextField.CENTER);
        key.setFont(new Font("Consolas", Font.BOLD, 21));
        key.setForeground(GOLD);
        entered.setHorizontalAlignment(JTextField.CENTER);
        form.add(keyRow("Key trong thư", key, copy));
        form.add(keyRow("Nhập key", entered, watch));
        card.add(form, BorderLayout.SOUTH);
        return card;
    }

    private JPanel keyRow(String title, JTextField input, JButton action) {
        JPanel line = panel(new BorderLayout(10, 0));
        JLabel caption = label(title, 14, MUTED, false);
        caption.setPreferredSize(new Dimension(94, 36));
        caption.setLabelFor(input);
        action.setPreferredSize(new Dimension(118, 40));
        line.add(caption, BorderLayout.WEST);
        line.add(input);
        line.add(action, BorderLayout.EAST);
        return line;
    }

    private void updateAddress() {
        boolean tcp = !host.getText().trim().contains("://");
        portLabel.setVisible(tcp);
        port.setVisible(tcp);
        if (client == null) return;
        client = null;
        connect.setText("Kết nối");
        state.setText("●  Chưa kết nối");
        state.setForeground(MUTED);
        message("Bấm Kết nối để tải kho phim của máy chủ đã nhập.", CYAN);
        refreshButtons();
    }

    void connect() {
        if (busy) return;
        String address = host.getText().trim();
        MovieClient next;
        String target;
        try {
            if (address.contains("://")) {
                next = MovieClient.online(address);
                target = address.replaceFirst("/+$", "");
            } else {
                int number = Integer.parseInt(port.getText().trim());
                if (address.isEmpty() || number < 1 || number > 65535) throw new NumberFormatException();
                next = new MovieClient(address, number);
                target = address + ":" + number;
            }
        } catch (NumberFormatException e) {
            message("Nhập địa chỉ máy chủ và cổng TCP từ 1 đến 65535.", RED);
            return;
        } catch (IllegalArgumentException e) {
            message("Nhập liên kết HTTPS của web hoặc địa chỉ IP của server TCP.", RED);
            return;
        }
        client = null;
        movies.clear();
        filmCount.setText("0 phim");
        emptyList.setText("Đang tải danh sách phim…");
        listLayout.show(listBody, "empty");
        state.setForeground(MUTED);
        state.setText("Đang kết nối…");
        runTask("Đang kết nối " + target + "…", next::movies, result -> {
            if (!target.equals(endpoint)) {
                mail.clear();
                mailCount.setText("0 thư");
                mailLayout.show(mailBody, "empty");
            }
            endpoint = target;
            client = next;
            connect.setText("Tải lại");
            state.setForeground(GREEN);
            String protocol = target.contains("://") ? target.substring(0, target.indexOf(':')).toUpperCase(Locale.ROOT) : "TCP";
            state.setText("●  Đã kết nối  ·  " + protocol);
            movies.addAll(result);
            filmCount.setText(movies.size() + " phim");
            if (movies.isEmpty()) {
                emptyList.setText("Kho chưa có phim.");
                message("Hãy đóng gói phim sang .vault trên web, sau đó bấm Tải lại.", MUTED);
            } else {
                listLayout.show(listBody, "list");
                catalog.setSelectedIndex(0);
                message("Chọn phim và gửi yêu cầu. Máy chủ sẽ gửi key vào hộp thư.", MUTED);
            }
        });
    }

    private void requestMovie() {
        Movie selected = catalog.getSelectedValue();
        runTask("Đang gửi yêu cầu xem phim…", () -> client.request(selected), letter -> {
            String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"));
            mail.add(0, new Mail(letter, time));
            mailCount.setText(mail.size() + " thư");
            mailLayout.show(mailBody, "list");
            inbox.setSelectedIndex(0);
            inbox.ensureIndexIsVisible(0);
            message("Đã nhận thư. Nhập key 6 số của thư đang chọn rồi bấm Xem phim.", GREEN);
            entered.requestFocusInWindow();
        });
    }

    private void watchMovie() {
        Letter selected = inbox.getSelectedValue().letter();
        String input = entered.getText().trim();
        progress.setValue(0);
        progress.setVisible(true);
        runTask("Đang kiểm tra key và nhận phim…", () -> {
            Path video = client.watch(selected, input, Path.of("phim_tam"),
                    p -> SwingUtilities.invokeLater(() -> progress.setValue(p)));
            video.toFile().deleteOnExit();
            try {
                Desktop.getDesktop().open(video.toFile());
            } catch (IOException | UnsupportedOperationException e) {
                throw new IOException("Hãy mở phim bằng trình phát MP4 tại " + video.toAbsolutePath(), e);
            }
            return selected.movie();
        }, movie -> {
            entered.setText("");
            message("Đã mở phim • " + movie.title() + "   ·   " + movie.bytes() + " byte   ·   CRC32 khớp", GREEN);
        });
    }

    private void refreshButtons() {
        boolean ready = !busy && client != null;
        boolean hasMail = ready && inbox.getSelectedValue() != null;
        host.setEnabled(!busy);
        port.setEnabled(!busy);
        connect.setEnabled(!busy);
        catalog.setEnabled(ready);
        request.setEnabled(ready && catalog.getSelectedValue() != null);
        inbox.setEnabled(ready);
        entered.setEnabled(hasMail);
        copy.setEnabled(hasMail);
        watch.setEnabled(hasMail);
    }

    private void message(String text, Color color) {
        status.setText(text);
        status.setToolTipText(text);
        status.setForeground(color);
    }

    // Bài 8. Luồng phụ chờ mạng và ghi file. Chỉ luồng Swing cập nhật giao diện.
    private <T> void runTask(String note, Callable<T> action, Consumer<T> done) {
        busy = true;
        refreshButtons();
        message(note, CYAN);
        Thread task = new Thread(() -> {
            try {
                T result = action.call();
                SwingUtilities.invokeLater(() -> {
                    finishTask();
                    done.accept(result);
                    refreshButtons();
                });
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> {
                    finishTask();
                    if (client == null) {
                        connect.setText("Kết nối");
                        state.setText("●  Chưa kết nối");
                        state.setForeground(RED);
                        emptyList.setText("Kiểm tra máy chủ rồi bấm Kết nối.");
                    }
                    if (e instanceof SocketException || e instanceof SocketTimeoutException) {
                        message("Mất kết nối với máy chủ. Hãy kiểm tra mạng và tải lại kho phim.", RED);
                    } else {
                        message(e.getMessage(), RED);
                    }
                    entered.selectAll();
                    entered.requestFocusInWindow();
                });
            }
        }, "CineVault-Client");
        task.setDaemon(true);
        task.start();
    }

    private void finishTask() {
        busy = false;
        progress.setVisible(false);
        refreshButtons();
    }
}
