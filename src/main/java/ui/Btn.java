import javax.swing.*;
import java.awt.*;

// modern button
class Btn extends JButton {
    Color base;

    Btn(String text, Color base) {
        super(text);
        this.base = base;
        setForeground(Color.WHITE); setFont(new Font("SansSerif", Font.BOLD, 13));
        setContentAreaFilled(false); setBorderPainted(false); setFocusPainted(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int w = getWidth(), h = getHeight();
        boolean enabled = isEnabled(), pressed = getModel().isPressed(), hover = getModel().isRollover();
        Color c = enabled ? base : new Color(54, 60, 74);
        if (enabled && hover) c = c.brighter();
        if (enabled && pressed) c = c.darker();
        g.setColor(new Color(0, 0, 0, 90)); g.fillRoundRect(0, 4, w, h - 4, 14, 14);
        g.setColor(c); g.fillRoundRect(0, 0, w - 1, h - 5, 14, 14);
        g.setColor(enabled ? new Color(255, 255, 255, hover ? 90 : 42) : new Color(255, 255, 255, 24));
        g.drawRoundRect(0, 0, w - 1, h - 6, 14, 14);
        g.setColor(enabled ? getForeground() : new Color(145, 150, 164)); g.setFont(getFont());
        FontMetrics fm = g.getFontMetrics();
        g.drawString(getText(), (w - fm.stringWidth(getText())) / 2, (h - 5 + fm.getAscent() - fm.getDescent()) / 2);
    }
}
