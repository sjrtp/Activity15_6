import javax.swing.*;
import javax.swing.Timer;
import java.awt.*;

// slides a menu into view
class Drawer extends JPanel {
    final int w, h;
    final Menu content;
    final boolean fromBottom;
    double open;
    int panelX, panelY, panelW, panelH;
    int target;
    Timer timer;
    final Runnable tick;

    Drawer(Menu content, int w, int h, boolean fromBottom, Runnable tick) {
        super(null);
        this.content = content; this.fromBottom = fromBottom;
        this.w = w; this.h = h; this.tick = tick;
        setOpaque(false);
        add(content);
        setVisible(false);
    }

    boolean shown() { return target == 1; }

    void place(int pw, int ph) {
        setBounds(0, 0, pw, ph);
        panelW = Math.min(w, Math.max(280, pw - 32));
        panelH = Math.min(h, Math.max(220, ph - 32));
        if (fromBottom) {
            panelX = (pw - panelW) / 2;
            panelY = ph + 16 - (int) ((panelH + 32) * open);
        } else {
            panelX = pw + 16 - (int) ((panelW + 32) * open);
            panelY = (ph - panelH) / 2;
        }
        content.setBounds(panelX + 24, panelY + 24, panelW - 48, panelH - 48);
    }

    void slide(boolean show) {
        target = show ? 1 : 0;
        if (show) setVisible(true);
        if (timer != null) timer.stop();
        double from = open, to = target;
        long start = System.nanoTime();
        long duration = Math.max(1, (long) (260_000_000L * Math.abs(to - from)));
        Timer animation = new Timer(16, null);
        animation.addActionListener(e -> {
            if (timer != animation) return;
            double progress = Math.min(1, (System.nanoTime() - start) / (double) duration);
            double eased = progress * progress * (3 - 2 * progress);
            open = from + (to - from) * eased;
            if (progress >= 1) { open = to; animation.stop(); if (target == 0) setVisible(false); }
            tick.run();
        });
        timer = animation;
        animation.setInitialDelay(0);
        animation.start();
    }

    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(3, 7, 18, (int) (155 * open)));
        g.fillRect(0, 0, getWidth(), getHeight());
        g.setColor(new Color(0, 0, 0, 80));
        g.fillRoundRect(panelX - 6, panelY + 6, panelW, panelH, 26, 26);
        g.setPaint(new GradientPaint(panelX, panelY, new Color(19, 27, 45, 250),
                panelX + panelW, panelY + panelH, new Color(9, 14, 27, 250)));
        g.fillRoundRect(panelX, panelY, panelW, panelH, 24, 24);
        g.setStroke(new BasicStroke(1.2f));
        g.setColor(new Color(160, 205, 230, 75));
        g.drawRoundRect(panelX, panelY, panelW - 1, panelH - 1, 24, 24);
        g.setColor(new Color(57, 204, 220, 180));
        g.fillRoundRect(panelX + 1, panelY + 24, 3, panelH - 48, 3, 3);
        g.dispose();
    }
}
