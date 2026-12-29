package nhóm5.app;

import javax.swing.SwingUtilities;

public class Nhóm5App {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            MovieFrame window = new MovieFrame();
            window.setVisible(true);
            window.connect();
        });
    }
}
