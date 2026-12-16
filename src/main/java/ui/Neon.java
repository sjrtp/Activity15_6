import javax.swing.*;
import java.awt.*;
import java.awt.font.GlyphVector;
import java.awt.font.TextAttribute;
import java.awt.geom.*;
import java.util.HashMap;
import java.util.Map;

// floating neon text
class Neon extends JComponent {
    String text = "", sub = "";

    public boolean contains(int x, int y) { return false; }

    void line(Graphics2D g, String s, int size, int y, boolean bold, Color face, Color edge, int depth) {
        Map<TextAttribute, Object> a = new HashMap<>();
        a.put(TextAttribute.TRACKING, 0.025f);
        Font f = new Font(bold ? "Serif" : "SansSerif", bold ? Font.BOLD : Font.PLAIN, size).deriveFont(a);
        GlyphVector gv = f.createGlyphVector(g.getFontRenderContext(), s);
        Rectangle2D r = gv.getVisualBounds();
        Shape shape = AffineTransform.getTranslateInstance((getWidth() - r.getWidth()) / 2 - r.getX(), y).createTransformedShape(gv.getOutline());
        for (int i = depth; i >= 1; i--) {
            g.translate(i * 0.6, i * 0.9);
            g.setColor(new Color(18, 14, 12, 150));
            g.fill(shape);
            g.translate(-i * 0.6, -i * 0.9);
        }
        g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(edge.getRed(), edge.getGreen(), edge.getBlue(), 45));
        g.draw(shape);
        g.setColor(face);
        g.fill(shape);
        g.setStroke(new BasicStroke(0.8f));
        g.setColor(edge);
        g.draw(shape);
    }

    int textWidth(Graphics2D g, String s, int size, boolean bold) {
        Map<TextAttribute, Object> a = new HashMap<>();
        a.put(TextAttribute.TRACKING, 0.025f);
        Font f = new Font(bold ? "Serif" : "SansSerif", bold ? Font.BOLD : Font.PLAIN, size).deriveFont(a);
        return (int) Math.ceil(f.createGlyphVector(g.getFontRenderContext(), s).getVisualBounds().getWidth());
    }

    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        if (text.isEmpty()) { g.dispose(); return; }
        String[] subLines = sub.isEmpty() ? new String[0] : sub.split("\n");
        int subSize = sub.startsWith("BASE ") ? 15 : 14;
        Font subFont = new Font("SansSerif", Font.BOLD, subSize);
        Font totalFont = new Font("SansSerif", Font.BOLD, 20);
        int availableWidth = Math.max(0, getWidth() - 32);
        int subAvailableWidth = Math.max(160,
                Math.min(Math.min(availableWidth, 560), getWidth() - 728));
        String[] displaySubLines = new String[subLines.length];
        int textWidth = textWidth(g, text, 34, true);
        for (int i = 0; i < subLines.length; i++) {
            String line = subLines[i];
            Font lineFont = line.startsWith("TOTAL ") ? totalFont : subFont;
            displaySubLines[i] = fitLine(line, g.getFontMetrics(lineFont), subAvailableWidth);
            textWidth = Math.max(textWidth,
                    g.getFontMetrics(lineFont).stringWidth(displaySubLines[i]));
        }
        int preferredWidth = Math.max(128, textWidth + 40);
        int panelW = subLines.length >= 3
                ? Math.min(availableWidth, Math.max(540, preferredWidth))
                : Math.min(availableWidth, preferredWidth);
        int panelX = (getWidth() - panelW) / 2;
        boolean compact = subLines.length >= 3;
        int panelHeight = subLines.length <= 1 ? 80
                : compact ? 108 + (subLines.length - 3) * 20 : 104;
        int titleY = subLines.length == 0 ? 59
                : compact ? 40 : 43 - (subLines.length - 1) * 5;
        g.setColor(new Color(7, 13, 25, 185)); g.fillRoundRect(panelX, 8, panelW, panelHeight, 20, 20);
        g.setColor(new Color(220, 179, 112, 80)); g.drawRoundRect(panelX, 8, panelW - 1, panelHeight - 1, 20, 20);
        line(g, text, 34, titleY, true, new Color(255, 246, 228), new Color(220, 179, 112), 2);
        if (subLines.length > 0) {
            g.setFont(subFont);
            g.setColor(new Color(228, 224, 214));
            for (int i = 0; i < subLines.length; i++) {
                String subLine = displaySubLines[i];
                boolean totalLine = subLine.startsWith("TOTAL ");
                g.setFont(totalLine ? totalFont : subFont);
                g.setColor(totalLine ? new Color(255, 220, 150) : new Color(228, 224, 214));
                int y = compact
                        ? (i == 2 ? 104 : 62 + i * 15)
                        : 70 - (subLines.length - 1) * 6 + i * 18;
                g.drawString(subLine, (getWidth() - g.getFontMetrics().stringWidth(subLine)) / 2, y);
            }
        }
        g.dispose();
    }

    private String fitLine(String text, FontMetrics metrics, int maxWidth) {
        if (metrics.stringWidth(text) <= maxWidth) return text;
        String ellipsis = "...";
        int end = text.length();
        while (end > 0 && metrics.stringWidth(text.substring(0, end) + ellipsis) > maxWidth) {
            end--;
        }
        return text.substring(0, end).stripTrailing() + ellipsis;
    }
}
