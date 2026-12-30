package nhóm5.app;

import java.awt.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/** Màu và các thành phần Swing dùng chung, theo giao diện CineVault trên web. */
final class View {
    static final Color BG = new Color(0x090E1A), PANEL = new Color(0x11192B),
            LINE = new Color(0x2A3851), SELECT = new Color(0x233654),
            TEXT = new Color(0xF1F5F9), MUTED = new Color(0xA0B1CB),
            GOLD = new Color(0xFFB333), CYAN = new Color(0x68CEFA),
            GREEN = new Color(0x48D9AA), RED = new Color(0xFF8799);

    static JPanel panel(LayoutManager layout) {
        JPanel p = new JPanel(layout);
        p.setOpaque(false);
        return p;
    }

    static JLabel label(String text, int size, Color color, boolean bold) {
        JLabel l = new JLabel(text);
        l.putClientProperty("html.disable", true);
        l.setFont(new Font("Segoe UI", bold ? Font.BOLD : Font.PLAIN, size));
        l.setForeground(color);
        return l;
    }

    static JTextField field(String text, int columns) {
        JTextField f = new JTextField(text, columns);
        styleField(f);
        return f;
    }

    static void styleField(JTextField f) {
        f.setFont(new Font("Segoe UI", Font.PLAIN, 15));
        f.setCaretColor(TEXT);
        f.setForeground(TEXT);
        f.setDisabledTextColor(MUTED);
        f.setBackground(BG);
        f.setSelectionColor(SELECT);
        f.setSelectedTextColor(TEXT);
        f.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE),
                new EmptyBorder(7, 11, 7, 11)));
    }

    static JButton button(String text, boolean primary) {
        JButton button = new JButton(text) {
            @Override protected void paintComponent(Graphics g) {
                Color bg = primary ? GOLD : SELECT;
                if (!isEnabled()) bg = LINE;
                else if (getModel().isPressed()) bg = bg.darker();
                else if (getModel().isRollover()) bg = primary ? new Color(0xFFC45A) : new Color(0x304C70);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(bg);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                if (isFocusOwner()) {
                    g2.setColor(TEXT);
                    g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 12, 12);
                }
                g2.dispose();
                super.paintComponent(g);
            }
        };
        button.setOpaque(false);
        button.setFocusPainted(false);
        button.setContentAreaFilled(false);
        button.setRolloverEnabled(true);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setForeground(primary ? BG : TEXT);
        button.setFont(new Font("Segoe UI", Font.BOLD, 15));
        button.setBorder(new EmptyBorder(9, 18, 9, 18));
        return button;
    }

    static JPanel card(String title, JLabel count) {
        JPanel card = new JPanel(new BorderLayout(0, 14));
        card.setBackground(PANEL);
        card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE),
                new EmptyBorder(18, 20, 20, 20)));
        JPanel heading = panel(new BorderLayout());
        heading.add(label(title, 21, TEXT, true), BorderLayout.WEST);
        heading.add(count, BorderLayout.EAST);
        card.add(heading, BorderLayout.NORTH);
        return card;
    }

    static JScrollPane scroll(JList<?> list) {
        list.setOpaque(true);
        list.setBackground(PANEL);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFixedCellHeight(70);
        list.setFixedCellWidth(1);
        ToolTipManager.sharedInstance().registerComponent(list);
        list.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        JScrollPane pane = new JScrollPane(list);
        pane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        pane.setBorder(null);
        pane.getViewport().setBackground(PANEL);
        pane.getVerticalScrollBar().setPreferredSize(new Dimension(10, 0));
        return pane;
    }

    static JPanel row(String icon, String name, String info, boolean selected) {
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setBackground(selected ? SELECT : PANEL);
        row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 3, 1, 0, selected ? GOLD : LINE),
                new EmptyBorder(9, 12, 9, 12)));
        JLabel mark = label(icon, 19, selected ? GOLD : CYAN, false);
        mark.setFont(new Font("Segoe UI Symbol", Font.PLAIN, 19));
        row.add(mark, BorderLayout.WEST);
        JPanel content = panel(new GridLayout(2, 1));
        String title = name.length() > 35 ? name.substring(0, 21) + "…" + name.substring(name.length() - 10) : name;
        content.add(label(title, 16, TEXT, true));
        content.add(label(info, 13, MUTED, false));
        row.add(content);
        row.setToolTipText(name);
        return row;
    }

    static final class FilmIcon implements Icon {
        public int getIconHeight() { return 36; }
        public int getIconWidth() { return 36; }
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D pen = (Graphics2D) g.create();
            pen.translate(x, y);
            pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            pen.setColor(GOLD);
            pen.fillRoundRect(0, 0, 36, 36, 10, 10);
            pen.setColor(BG);
            pen.fillPolygon(new int[]{13, 13, 25}, new int[]{10, 26, 18}, 3);
            for (int i = 6; i < 32; i += 7) {
                pen.fillRect(i, 4, 3, 3);
                pen.fillRect(i, 29, 3, 3);
            }
            pen.dispose();
        }
    }
}
