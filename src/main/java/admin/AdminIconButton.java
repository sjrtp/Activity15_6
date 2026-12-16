import javax.swing.*;
import java.awt.*;
import java.net.URL;

final class AdminIconButton extends JButton {
    AdminIconButton() {
        URL image = getClass().getResource("/icons/admin.png");
        if (image == null) throw new IllegalStateException("Missing admin icon resource: /icons/admin.png");
        Image scaled = new ImageIcon(image).getImage().getScaledInstance(32, 32, Image.SCALE_SMOOTH);
        setIcon(new ImageIcon(scaled));
        setPreferredSize(new Dimension(44, 44));
        setToolTipText("Admin tools");
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    protected void paintComponent(Graphics g0) {
        if (getModel().isRollover()) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(24, 35, 54, 220));
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
            g.dispose();
        }
        super.paintComponent(g0);
    }
}
