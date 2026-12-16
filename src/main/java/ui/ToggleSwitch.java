import javax.swing.*;
import java.awt.*;

class ToggleSwitch extends JToggleButton {
    final String label;

    ToggleSwitch(String label) {
        super(label);
        this.label = label;
        setOpaque(false);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setFont(new Font("SansSerif", Font.BOLD, 11));
        setForeground(new Color(230, 240, 250));
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText("Hide seat numbers except hovered or selected seats");
        setPreferredSize(new Dimension(250, 46));
    }

    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = getWidth(), h = getHeight(), trackW = 40, trackH = 20;
        boolean on = isSelected();
        g.setColor(new Color(0, 0, 0, 75));
        g.fillRoundRect(0, 4, w, h - 4, 14, 14);
        g.setColor(getModel().isRollover() ? new Color(40, 54, 75) : new Color(24, 35, 54));
        g.fillRoundRect(0, 0, w - 1, h - 5, 14, 14);
        g.setColor(new Color(255, 255, 255, 42));
        g.drawRoundRect(0, 0, w - 1, h - 6, 14, 14);
        g.setFont(getFont());
        g.setColor(getForeground());
        g.drawString(label, 12, (h - 5 + g.getFontMetrics().getAscent() - g.getFontMetrics().getDescent()) / 2);

        int trackX = w - trackW - 12, trackY = (h - trackH - 5) / 2;
        g.setFont(new Font("SansSerif", Font.BOLD, 9));
        g.setColor(on ? new Color(97, 221, 193) : new Color(160, 173, 191));
        String state = on ? "ON" : "OFF";
        g.drawString(state, trackX - g.getFontMetrics().stringWidth(state) - 7, (h - 5 + g.getFontMetrics().getAscent() - g.getFontMetrics().getDescent()) / 2);
        g.setColor(on ? new Color(39, 170, 143) : new Color(75, 88, 108));
        g.fillRoundRect(trackX, trackY, trackW, trackH, trackH, trackH);
        int knob = 14;
        g.setColor(Color.WHITE);
        g.fillOval(on ? trackX + trackW - knob - 3 : trackX + 3, trackY + 3, knob, knob);
        g.dispose();
    }
}
