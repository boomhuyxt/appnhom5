package nhóm5.app;

import javax.swing.SwingUtilities;

public class Nhóm5App {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            frmDangNhap form = args.length == 0 ? new frmDangNhap() : new frmDangNhap(args[0], "", "");
            form.setVisible(true);
        });
    }
}
