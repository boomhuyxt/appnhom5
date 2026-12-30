package nhóm5.app;

import com.cinevault.net.MovieClient;
import java.awt.*;
import java.io.IOException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Arrays;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import static nhóm5.app.View.*;

/** Form đầu tiên khi chạy F6 trong NetBeans. Giao diện nằm trong frmDangNhap.form. */
public class frmDangNhap extends JFrame {
    private static final long serialVersionUID = 1L;
    private final boolean openChatAfterLogin;

    public frmDangNhap() {
        this("http://localhost:3060/", "", "", false);
    }

    frmDangNhap(String address, String user, String message) {
        this(address, user, message, false);
    }

    frmDangNhap(String address, String user, String message, boolean openChatAfterLogin) {
        this.openChatAfterLogin = openChatAfterLogin;
        initComponents();
        getContentPane().setBackground(PANEL);
        for (Component component : getContentPane().getComponents()) {
            component.setFont(new Font("Segoe UI", Font.PLAIN, 14));
            component.setForeground(TEXT);
            if (component instanceof JTextField field) {
                styleField(field);
                field.setPreferredSize(new Dimension(365, 41));
            }
        }
        brand.setFont(new Font("Segoe UI", Font.BOLD, 21));
        brand.setIconTextGap(10);
        brand.setIcon(new FilmIcon());
        heading.setFont(new Font("Segoe UI", Font.BOLD, 30));
        intro.setForeground(MUTED);
        hint.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        hint.setForeground(MUTED);
        userLabel.setLabelFor(username);
        passwordLabel.setLabelFor(password);
        hostLabel.setLabelFor(server);
        username.setText(user);
        server.setText(address);
        showPassword.setOpaque(false);
        showPassword.setForeground(MUTED);
        showPassword.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        char hidden = password.getEchoChar();
        showPassword.addActionListener(e -> password.setEchoChar(showPassword.isSelected() ? (char) 0 : hidden));
        submit.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        submit.setBackground(GOLD);
        submit.setForeground(BG);
        submit.setFont(new Font("Segoe UI", Font.BOLD, 16));
        submit.setBorder(new EmptyBorder(11, 10, 12, 10));
        submit.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        submit.addActionListener(e -> signIn());
        username.addActionListener(e -> password.requestFocusInWindow());
        getRootPane().setDefaultButton(submit);
        status.putClientProperty("html.disable", true);
        status.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        status.setPreferredSize(new Dimension(385, 23));
        note(message, RED);
        pack();
        setMinimumSize(new Dimension(490, getHeight()));
        setSize(490, getHeight());
        setLocationRelativeTo(null);
        SwingUtilities.invokeLater(() -> {
            if (user.isEmpty()) username.requestFocusInWindow();
            else password.requestFocusInWindow();
        });
    }

    static MovieClient connectTo(String address) {
        if (address.contains("://")) return MovieClient.online(address);
        String[] parts = address.split(":", -1);
        int port = parts.length == 2 ? Integer.parseInt(parts[1]) : 9999;
        if (parts.length > 2 || !parts[0].matches("[A-Za-z0-9_.-]+") || port < 1 || port > 65535) {
            throw new IllegalArgumentException();
        }
        return new MovieClient(parts[0], port);
    }

    private void signIn() {
        if (!submit.isEnabled()) return;
        String account = username.getText().strip();
        String address = server.getText().strip();
        MovieClient client;
        try {
            client = connectTo(address);
        } catch (IllegalArgumentException ex) {
            note("Địa chỉ máy chủ hoặc cổng kết nối chưa đúng.", RED);
            server.requestFocusInWindow();
            return;
        }
        char[] secret = password.getPassword();
        if (account.isEmpty() || secret.length == 0) {
            Arrays.fill(secret, '\0');
            note("Hãy nhập đủ tên đăng nhập và mật khẩu.", RED);
            (account.isEmpty() ? username : password).requestFocusInWindow();
            return;
        }
        busy(true);
        note("Đang kiểm tra tài khoản…", CYAN);
        // Bài 8. Chỉ cập nhật Swing trên EDT, không chặn giao diện khi chờ máy chủ.
        new Thread(() -> {
            try {
                client.login(account, secret);
                SwingUtilities.invokeLater(() -> {
                    password.setText("");
                    MovieFrame window = new MovieFrame(client, account, address);
                    dispose();
                    window.setVisible(true);
                    window.connect();
                    if (openChatAfterLogin) window.openChat();
                });
            } catch (IOException | RuntimeException ex) {
                String text = ex instanceof SocketException || ex instanceof UnknownHostException ||
                        ex instanceof SocketTimeoutException ? "Không kết nối được. Hãy kiểm tra máy chủ và Docker."
                        : ex instanceof IOException ? ex.getMessage() : "Máy chủ trả về dữ liệu không hợp lệ.";
                SwingUtilities.invokeLater(() -> {
                    busy(false);
                    note(text, RED);
                    password.setText("");
                    password.requestFocusInWindow();
                });
            } finally {
                Arrays.fill(secret, '\0');
            }
        }, "CineVault-DangNhap").start();
    }

    private void busy(boolean active) {
        for (Component c : new Component[] {username, password, showPassword, server, submit}) c.setEnabled(!active);
        submit.setText(active ? "Đang đăng nhập…" : "Đăng nhập");
    }

    private void note(String message, Color color) {
        status.setText(message == null || message.isBlank() ? " " : message);
        status.setToolTipText(message);
        status.setForeground(color);
    }

    @SuppressWarnings("unchecked")
    // <editor-fold defaultstate="collapsed" desc="Generated Code">//GEN-BEGIN:initComponents
    private void initComponents() {
        java.awt.GridBagConstraints gridBagConstraints;
        brand = new javax.swing.JLabel();
        heading = new javax.swing.JLabel();
        intro = new javax.swing.JLabel();
        userLabel = new javax.swing.JLabel();
        username = new javax.swing.JTextField();
        passwordLabel = new javax.swing.JLabel();
        password = new javax.swing.JPasswordField();
        showPassword = new javax.swing.JCheckBox();
        hostLabel = new javax.swing.JLabel();
        server = new javax.swing.JTextField();
        hint = new javax.swing.JLabel();
        submit = new javax.swing.JButton();
        status = new javax.swing.JLabel();

        setDefaultCloseOperation(javax.swing.WindowConstants.EXIT_ON_CLOSE);
        setTitle("CineVault | Đăng nhập");
        getContentPane().setLayout(new java.awt.GridBagLayout());

        brand.setText("CineVault");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 0;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(30, 38, 0, 38);
        getContentPane().add(brand, gridBagConstraints);

        heading.setText("Đăng nhập");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 1;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(19, 38, 0, 38);
        getContentPane().add(heading, gridBagConstraints);

        intro.setText("Đăng nhập để xem phim và chat với Server.");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 2;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(4, 38, 0, 38);
        getContentPane().add(intro, gridBagConstraints);

        userLabel.setText("Tên đăng nhập");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 3;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(22, 38, 0, 38);
        getContentPane().add(userLabel, gridBagConstraints);

        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 4;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(6, 38, 0, 38);
        getContentPane().add(username, gridBagConstraints);

        passwordLabel.setText("Mật khẩu");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 5;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(14, 38, 0, 38);
        getContentPane().add(passwordLabel, gridBagConstraints);

        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 6;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(6, 38, 0, 38);
        getContentPane().add(password, gridBagConstraints);

        showPassword.setText("Hiện mật khẩu");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 7;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(7, 38, 0, 38);
        getContentPane().add(showPassword, gridBagConstraints);

        hostLabel.setText("Máy chủ");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 8;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(14, 38, 0, 38);
        getContentPane().add(hostLabel, gridBagConstraints);

        server.setText("http://localhost:3060/");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 9;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(6, 38, 0, 38);
        getContentPane().add(server, gridBagConstraints);

        hint.setText("Nhập địa chỉ web hoặc TCP dạng 127.0.0.1:9999");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 10;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(5, 38, 0, 38);
        getContentPane().add(hint, gridBagConstraints);

        submit.setText("Đăng nhập");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 11;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(20, 38, 0, 38);
        getContentPane().add(submit, gridBagConstraints);

        status.setText(" ");
        gridBagConstraints = new java.awt.GridBagConstraints();
        gridBagConstraints.gridx = 0;
        gridBagConstraints.gridy = 12;
        gridBagConstraints.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gridBagConstraints.anchor = java.awt.GridBagConstraints.WEST;
        gridBagConstraints.weightx = 1.0;
        gridBagConstraints.insets = new java.awt.Insets(10, 38, 19, 38);
        getContentPane().add(status, gridBagConstraints);
        pack();
    }// </editor-fold>//GEN-END:initComponents

    // Variables declaration - do not modify//GEN-BEGIN:variables
    private javax.swing.JLabel brand;
    private javax.swing.JLabel heading;
    private javax.swing.JLabel intro;
    private javax.swing.JLabel userLabel;
    private javax.swing.JTextField username;
    private javax.swing.JLabel passwordLabel;
    private javax.swing.JPasswordField password;
    private javax.swing.JCheckBox showPassword;
    private javax.swing.JLabel hostLabel;
    private javax.swing.JTextField server;
    private javax.swing.JLabel hint;
    private javax.swing.JButton submit;
    private javax.swing.JLabel status;
    // End of variables declaration//GEN-END:variables
}
