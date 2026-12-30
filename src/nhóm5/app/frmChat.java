package nhóm5.app;

import com.cinevault.net.MovieClient;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.function.IntConsumer;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import static nhóm5.app.View.*;

/** Form chat tách riêng để mở từ MovieFrame hoặc chạy độc lập trong NetBeans. */
public class frmChat extends JFrame {
    private static final long serialVersionUID = 1L;
    private static final String DEFAULT_ENDPOINT = "http://localhost:3060/";

    private final MovieFrame owner;
    private final String endpoint;
    private final ChatPanel chat;
    private final IntConsumer notifyUnread;
    private boolean positioned;

    public frmChat() {
        this(DEFAULT_ENDPOINT);
    }

    public frmChat(String endpoint) {
        this.owner = null;
        this.endpoint = endpoint == null || endpoint.isBlank() ? DEFAULT_ENDPOINT : endpoint.strip();
        this.chat = null;
        this.notifyUnread = count -> {};
        initComponents();
        setName("chat-window");
        styleShell("Chưa đăng nhập  ·  " + this.endpoint, "Đăng nhập");
        contentPanel.add(standalonePrompt(), BorderLayout.CENTER);
        backButton.addActionListener(e -> openLogin());
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { dispose(); }
        });
        setLocationRelativeTo(null);
    }

    frmChat(MovieFrame owner, MovieClient client, String username, String endpoint,
            Runnable expired, IntConsumer notifyUnread) {
        this.owner = owner;
        this.endpoint = endpoint;
        this.notifyUnread = notifyUnread;
        this.chat = new ChatPanel(client, expired, notifyUnread);
        initComponents();
        setName("chat-window");
        String displayUser = username.length() <= 32 ? username : username.substring(0, 29) + "…";
        styleShell(displayUser + "  ·  " + endpoint, "Về kho phim");
        accountLabel.setToolTipText(username + "  ·  " + endpoint);
        contentPanel.add(chat, BorderLayout.CENTER);
        backButton.addActionListener(e -> closeWindow());
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { closeWindow(); }
            @Override public void windowIconified(WindowEvent event) { chat.setOpen(false); }
            @Override public void windowDeiconified(WindowEvent event) {
                if (isVisible()) {
                    notifyUnread.accept(0);
                    chat.setOpen(true);
                }
            }
        });
    }

    private void styleShell(String subtitle, String actionText) {
        UIManager.put("Button.disabledText", MUTED);
        rootPanel.setBackground(BG);
        rootPanel.setBorder(new EmptyBorder(18, 22, 18, 22));
        logoLabel.setIcon(new FilmIcon());
        logoLabel.setPreferredSize(new Dimension(42, 54));
        brandLabel.putClientProperty("html.disable", true);
        brandLabel.setFont(new Font("Segoe UI", Font.BOLD, 22));
        brandLabel.setForeground(TEXT);
        accountLabel.putClientProperty("html.disable", true);
        accountLabel.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        accountLabel.setForeground(CYAN);
        accountLabel.setText(subtitle);
        backButton.setName("chat-back");
        backButton.setText(actionText);
        backButton.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        backButton.setBackground(SELECT);
        backButton.setForeground(CYAN);
        backButton.setFont(new Font("Segoe UI", Font.BOLD, 14));
        backButton.setBorder(new EmptyBorder(9, 18, 9, 18));
        backButton.setFocusPainted(false);
        backButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setMinimumSize(new Dimension(720, 540));
        setSize(860, 620);
    }

    private JPanel standalonePrompt() {
        JLabel state = label("Chưa kết nối", 14, MUTED, false);
        JPanel card = card("Chat với Server", state);
        JPanel box = panel(new GridBagLayout());
        JPanel content = panel(new GridLayout(3, 1, 0, 10));
        JLabel heading = label("Chưa đăng nhập phiên CineVault", 20, TEXT, true);
        heading.setHorizontalAlignment(SwingConstants.CENTER);
        JLabel detail = label("Đăng nhập để mở cuộc trò chuyện với Server.", 15, MUTED, false);
        detail.setHorizontalAlignment(SwingConstants.CENTER);
        JButton login = button("Đăng nhập để chat", true);
        login.setName("chat-login");
        login.addActionListener(e -> openLogin());
        JPanel buttonRow = panel(new FlowLayout(FlowLayout.CENTER, 0, 6));
        buttonRow.add(login);
        content.add(heading);
        content.add(detail);
        content.add(buttonRow);
        box.add(content);
        card.add(box, BorderLayout.CENTER);
        return card;
    }

    private void openLogin() {
        dispose();
        new frmDangNhap(endpoint, "", "Đăng nhập để mở chat với Server.", true).setVisible(true);
    }

    void start() {
        if (chat != null) chat.start();
    }

    void openWindow() {
        if (chat == null) return;
        if (!positioned) {
            positioned = true;
            setLocationRelativeTo(owner);
        }
        int state = getExtendedState();
        if ((state & Frame.ICONIFIED) != 0) {
            setExtendedState(state & ~Frame.ICONIFIED);
        }
        setVisible(true);
        toFront();
        requestFocus();
        notifyUnread.accept(0);
        chat.setOpen(true);
    }

    void closeWindow() {
        if (chat == null) {
            dispose();
            return;
        }
        setVisible(false);
        chat.setOpen(false);
        if (owner != null && owner.isDisplayable()) {
            owner.toFront();
            owner.requestFocus();
        }
    }

    void shutdown() {
        if (chat != null) chat.stop();
        dispose();
    }

    public static void main(String[] args) {
        String address = args.length == 0 ? DEFAULT_ENDPOINT : args[0];
        SwingUtilities.invokeLater(() -> new frmChat(address).setVisible(true));
    }

    @SuppressWarnings("unchecked")
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {

        rootPanel = new javax.swing.JPanel();
        headerPanel = new javax.swing.JPanel();
        logoLabel = new javax.swing.JLabel();
        brandPanel = new javax.swing.JPanel();
        brandLabel = new javax.swing.JLabel();
        accountLabel = new javax.swing.JLabel();
        actionPanel = new javax.swing.JPanel();
        backButton = new javax.swing.JButton();
        contentPanel = new javax.swing.JPanel();

        setDefaultCloseOperation(javax.swing.WindowConstants.DO_NOTHING_ON_CLOSE);
        setTitle("CineVault  |  Chat với Server • Nhóm 5");

        rootPanel.setLayout(new java.awt.BorderLayout(0, 16));

        headerPanel.setOpaque(false);
        headerPanel.setLayout(new java.awt.BorderLayout(12, 0));
        headerPanel.add(logoLabel, java.awt.BorderLayout.WEST);

        brandPanel.setOpaque(false);
        brandPanel.setLayout(new java.awt.GridLayout(2, 1));

        brandLabel.setText("CineVault");
        brandPanel.add(brandLabel);

        accountLabel.setText("Chưa đăng nhập");
        brandPanel.add(accountLabel);

        headerPanel.add(brandPanel, java.awt.BorderLayout.CENTER);

        actionPanel.setOpaque(false);
        actionPanel.setLayout(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 0, 7));

        backButton.setText("Về kho phim");
        actionPanel.add(backButton);

        headerPanel.add(actionPanel, java.awt.BorderLayout.EAST);

        rootPanel.add(headerPanel, java.awt.BorderLayout.NORTH);

        contentPanel.setOpaque(false);
        contentPanel.setLayout(new java.awt.BorderLayout());
        rootPanel.add(contentPanel, java.awt.BorderLayout.CENTER);

        getContentPane().add(rootPanel, java.awt.BorderLayout.CENTER);

        pack();
    }// </editor-fold>//GEN-END:initComponents

    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JLabel accountLabel;
    private javax.swing.JPanel actionPanel;
    private javax.swing.JButton backButton;
    private javax.swing.JLabel brandLabel;
    private javax.swing.JPanel brandPanel;
    private javax.swing.JPanel contentPanel;
    private javax.swing.JPanel headerPanel;
    private javax.swing.JLabel logoLabel;
    private javax.swing.JPanel rootPanel;
    // End of variables declaration//GEN-END:variables
}
