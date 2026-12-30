package nhóm5.app;

import com.cinevault.net.MovieClient;
import com.cinevault.net.MovieClient.ChatMessage;
import java.awt.*;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import static nhóm5.app.View.*;

/** Câu 4. Trò chuyện trên cùng phiên đã dùng để mở kho phim. */
final class ChatPanel extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm")
            .withZone(ZoneId.systemDefault());
    private final MovieClient client;
    private final Runnable expired;
    private final IntConsumer notifyUnread;
    private final JTextField input = field("", 20);
    private final JButton send = button("Gửi", true);
    private final JLabel state = label("Đang kết nối…", 14, MUTED, false);
    private final JLabel hint = label("", 13, MUTED, false);
    private final JPanel messages = panel(null);
    private final JScrollPane scroll = new JScrollPane(messages);
    private final JPanel empty = panel(new GridBagLayout());
    private final Timer timer = new Timer(2400, e -> poll());
    private final ExecutorService network = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "CineVault-Chat");
        t.setDaemon(true);
        return t;
    });
    private boolean open, closed, fetching, sending;
    private int unread;
    private long after;

    ChatPanel(MovieClient client, Runnable expired, IntConsumer notifyUnread) {
        super(new BorderLayout());
        this.client = client;
        this.expired = expired;
        this.notifyUnread = notifyUnread;
        JPanel card = card("Chat với Server", state);
        add(card);

        messages.setLayout(new BoxLayout(messages, BoxLayout.Y_AXIS));
        messages.setName("chat-history");
        scroll.setBorder(null);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getViewport().setBackground(BG);
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        JPanel welcome = panel(new GridLayout(2, 1, 0, 6));
        welcome.add(label("Chưa có tin nhắn", 18, TEXT, true));
        welcome.add(label("Gửi lời chào để bắt đầu chat với Server.", 15, MUTED, false));
        for (Component line : welcome.getComponents()) ((JLabel) line).setHorizontalAlignment(JLabel.CENTER);
        empty.add(welcome);
        scroll.setViewportView(empty);
        card.add(scroll);

        input.setName("chat-input");
        input.getAccessibleContext().setAccessibleName("Tin nhắn cho Server");
        input.setToolTipText("Nhập tin nhắn cho Server");
        send.setName("chat-send");
        send.setPreferredSize(new Dimension(105, 42));
        updateSend();
        input.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { updateSend(); }
            @Override public void removeUpdate(DocumentEvent e) { updateSend(); }
            @Override public void changedUpdate(DocumentEvent e) { updateSend(); }
        });
        input.addActionListener(e -> send.doClick());
        send.addActionListener(e -> sendMessage());
        JPanel form = panel(new BorderLayout(12, 6));
        form.add(input);
        form.add(send, BorderLayout.EAST);
        form.add(hint, BorderLayout.SOUTH);
        card.add(form, BorderLayout.SOUTH);
    }

    void start() {
        if (closed) return;
        timer.start();
        poll();
    }

    void stop() {
        closed = true;
        timer.stop();
        network.shutdownNow();
        input.setText("");
        messages.removeAll();
    }

    void setOpen(boolean open) {
        this.open = open;
        timer.setDelay(open ? 1200 : 2400);
        if (open) {
            unread = 0;
            poll();
            scrollToEnd();
            input.requestFocusInWindow();
        }
    }

    private void updateSend() {
        String value = input.getText();
        int length = value.length();
        boolean tooLong = length > 500;
        send.setEnabled(!closed && !sending && !tooLong && !value.isBlank());
        hint.setForeground(tooLong ? RED : MUTED);
        hint.setText((tooLong ? "Tin nhắn quá dài" : "Nhập tin nhắn rồi nhấn Enter để gửi") + "   ·   " + length + "/500");
    }

    // Chờ Socket ở luồng nền. Chỉ sửa thành phần Swing trên EDT.
    private void poll() {
        if (closed || fetching || sending || !input.isEnabled()) return;
        fetching = true;
        long cursor = after;
        network.execute(() -> {
            try {
                List<ChatMessage> fresh = client.chatSince(cursor);
                SwingUtilities.invokeLater(() -> {
                    if (closed) return;
                    fetching = false;
                    state.setText("●  Đã kết nối");
                    state.setForeground(GREEN);
                    state.setToolTipText(null);
                    if (!fresh.isEmpty()) append(fresh);
                });
            } catch (IOException error) {
                SwingUtilities.invokeLater(() -> {
                    if (closed) return;
                    fetching = false;
                    if (error instanceof MovieClient.LoginRequired) expired.run();
                    else {
                        if (error instanceof MovieClient.ChatUnavailable) {
                            state.setText(error.getMessage());
                            hint.setText("Đăng nhập lại bằng địa chỉ của Server có chức năng chat.");
                            send.setEnabled(false);
                            input.setEnabled(false);
                            timer.stop();
                        } else {
                            state.setText("Chưa kết nối được chat · Đang thử lại…");
                        }
                        state.setForeground(RED);
                        state.setToolTipText(error.getMessage());
                    }
                });
            }
        });
    }

    private void sendMessage() {
        if (closed || !send.isEnabled()) return;
        String draft = input.getText();
        sending = true;
        updateSend();
        input.requestFocusInWindow();
        network.execute(() -> {
            try {
                client.sendMessage(draft);
                SwingUtilities.invokeLater(() -> {
                    if (closed) return;
                    sending = false;
                    if (draft.equals(input.getText())) input.setText("");
                    updateSend();
                    poll();
                });
            } catch (IOException error) {
                SwingUtilities.invokeLater(() -> {
                    if (closed) return;
                    sending = false;
                    updateSend();
                    if (error instanceof MovieClient.LoginRequired) expired.run();
                    else {
                        hint.setText("Chưa gửi được tin nhắn. " + error.getMessage());
                        hint.setForeground(RED);
                    }
                });
            }
        });
    }

    private void append(List<ChatMessage> fresh) {
        JScrollBar bar = scroll.getVerticalScrollBar();
        boolean atEnd = bar.getValue() + bar.getVisibleAmount() >= bar.getMaximum() - 45;
        if (after == 0) scroll.setViewportView(messages);
        for (ChatMessage m : fresh) {
            after = m.id();
            messages.add(rowFor(m));
            if (messages.getComponentCount() > 100) messages.remove(0);
            if (!open && m.fromServer()) unread++;
        }
        if (!open && unread > 0) notifyUnread.accept(unread);
        messages.revalidate();
        messages.repaint();
        if (atEnd || !fresh.get(fresh.size() - 1).fromServer()) scrollToEnd();
    }

    private void scrollToEnd() {
        SwingUtilities.invokeLater(() -> {
            JScrollBar bar = scroll.getVerticalScrollBar();
            bar.setValue(bar.getMaximum());
        });
    }

    private JPanel rowFor(ChatMessage message) {
        boolean fromServer = message.fromServer();
        JPanel row = new JPanel(new FlowLayout(fromServer ? FlowLayout.LEFT : FlowLayout.RIGHT, 16, 7)) {
            @Override public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        row.setOpaque(false);
        JPanel column = panel(new BorderLayout(0, 4));
        String who = fromServer ? "Server" : "Bạn";
        JLabel caption = label(who + "  ·  " + TIME.format(Instant.ofEpochMilli(message.sentAt())), 13,
                fromServer ? CYAN : MUTED, false);
        caption.setHorizontalAlignment(fromServer ? JLabel.LEFT : JLabel.RIGHT);
        caption.setBorder(new EmptyBorder(0, 3, 0, 6));
        column.add(caption, BorderLayout.NORTH);

        JTextArea text = new JTextArea(message.text());
        text.setName("chat-message");
        text.setEditable(false);
        text.setOpaque(false);
        text.setFont(new Font("Dialog", Font.PLAIN, 15));
        text.setForeground(fromServer ? TEXT : BG);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        int width = Math.min(520, Math.max(65, text.getFontMetrics(text.getFont()).stringWidth(message.text()) + 4));
        text.setSize(width, Short.MAX_VALUE);
        text.setPreferredSize(new Dimension(width, text.getPreferredSize().height));
        JPanel bubble = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D brush = (Graphics2D) g.create();
                brush.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                brush.setColor(fromServer ? SELECT : GOLD);
                brush.fillRoundRect(0, 0, getWidth(), getHeight(), 18, 18);
                brush.dispose();
            }
        };
        bubble.setOpaque(false);
        bubble.setBorder(new EmptyBorder(9, 14, 9, 14));
        bubble.add(text);
        column.add(bubble);
        row.add(column);
        return row;
    }
}
