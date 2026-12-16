import javax.swing.*;
import java.awt.*;

final class DatabaseNotice extends JComponent {
    private final Timer timer;
    private String title = "", detail = "";
    private Color accent = new Color(60, 190, 130);
    private int y;
    private int targetY;
    private long shownAt;

    DatabaseNotice() {
        setVisible(false);
        timer = new Timer(16, e -> animate());
    }

    void showStatus(boolean connected) {
        title = connected ? "DATABASE CONNECTED" : "DATABASE NOT CONNECTED";
        detail = connected
                ? ""
                : "Offline; session-only changes. Auto-retrying.";
        accent = connected ? new Color(60, 205, 145) : new Color(245, 175, 70);
        y = getParent() == null ? 720 : getParent().getHeight();
        shownAt = System.nanoTime();
        setVisible(true);
        timer.restart();
        repaint();
    }

    void layoutAt(int parentWidth, int parentHeight) {
        int height = detail.isEmpty() ? 46 : 58;
        targetY = Math.max(16, parentHeight - height - 16);
        setBounds(16, y, 320, height);
    }

    private void animate() {
        int parentHeight = getParent() == null ? 0 : getParent().getHeight();
        if (System.nanoTime() - shownAt < 3_500_000_000L) y = Math.max(targetY, y - 8);
        else y += 8;

        if (y > parentHeight) {
            timer.stop();
            setVisible(false);
        }
        if (getParent() != null) layoutAt(getParent().getWidth(), parentHeight);
        repaint();
    }

    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(5, 11, 23, 248));
        g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
        g.setColor(new Color(105, 135, 175, 150));
        g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
        g.setColor(accent);
        g.fillRoundRect(12, 12, 4, getHeight() - 24, 4, 4);
        g.setFont(new Font("SansSerif", Font.BOLD, 12));
        g.drawString(title, 26, detail.isEmpty() ? 29 : 24);
        if (!detail.isEmpty()) {
            g.setFont(new Font("SansSerif", Font.PLAIN, 11));
            g.setColor(new Color(205, 215, 230));
            g.drawString(detail, 26, 43);
        }
        g.dispose();
    }
}
