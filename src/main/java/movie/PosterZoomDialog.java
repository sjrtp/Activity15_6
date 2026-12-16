import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;

final class PosterZoomDialog extends JDialog {
    private final BufferedImage poster;
    private final JLabel image = new JLabel("", SwingConstants.CENTER);
    private final JLabel status = new JLabel(" ", SwingConstants.CENTER);
    private final JLabel zoomValue = new JLabel("100%");
    private final ZoomSlider zoom = new ZoomSlider();
    private final JButton zoomOut = new JButton("-");
    private final JButton zoomIn = new JButton("+");

    PosterZoomDialog(Window owner, File selectedFile, String savedPath) {
        super(owner, "Poster preview", Dialog.ModalityType.APPLICATION_MODAL);
        BufferedImage loaded;
        try {
            loaded = selectedFile != null
                    ? MoviePosterStorage.readPoster(selectedFile)
                    : MoviePosterStorage.readSaved(savedPath);
        } catch (IOException e) {
            loaded = null;
            status.setText("Could not load poster: " + e.getMessage());
        }
        poster = loaded;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        image.setOpaque(true);
        image.setBackground(AdminTheme.isDark() ? new Color(9, 15, 29) : new Color(244, 247, 251));
        image.setToolTipText("Use the scroll wheel to zoom.");
        JScrollPane scroll = new JScrollPane(image);
        scroll.getViewport().setBackground(image.getBackground());
        java.awt.event.MouseWheelListener wheel = e -> {
            if (poster == null) return;
            zoom.setValue(zoom.getValue() - e.getWheelRotation() * 10);
            e.consume();
        };
        image.addMouseWheelListener(wheel);
        scroll.getViewport().addMouseWheelListener(wheel);
        scroll.addMouseWheelListener(wheel);

        zoom.setToolTipText("Adjust poster zoom from 50% to 200%.");
        zoomOut.setToolTipText("Zoom out");
        zoomIn.setToolTipText("Zoom in");
        zoomOut.addActionListener(e -> zoom.setValue(zoom.getValue() - 25));
        zoomIn.addActionListener(e -> zoom.setValue(zoom.getValue() + 25));
        zoom.addChangeListener(this::showZoomedPoster);

        JPanel controls = new JPanel(new BorderLayout(8, 0));
        controls.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        controls.add(zoomOut, BorderLayout.WEST);
        controls.add(zoom, BorderLayout.CENTER);
        controls.add(zoomValue, BorderLayout.EAST);
        JButton fit = new JButton("FIT");
        fit.setToolTipText("Fit the poster to the preview.");
        fit.addActionListener(e -> zoom.setValue(100));
        JButton close = new JButton("CLOSE");
        close.addActionListener(e -> dispose());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        actions.add(fit);
        actions.add(close);

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(controls, BorderLayout.NORTH);
        bottom.add(actions, BorderLayout.SOUTH);
        JPanel content = new JPanel(new BorderLayout(0, 6));
        content.add(status, BorderLayout.NORTH);
        content.add(scroll, BorderLayout.CENTER);
        content.add(bottom, BorderLayout.SOUTH);
        setContentPane(content);

        AdminTheme.apply(this);
        zoom.setBackground(AdminTheme.isDark() ? new Color(14, 23, 39) : Color.WHITE);
        zoom.setForeground(AdminTheme.isDark() ? new Color(225, 235, 248) : new Color(31, 42, 58));
        if (poster == null) {
            if (status.getText().isBlank()) status.setText("Poster is unavailable.");
            zoom.setEnabled(false);
            zoomOut.setEnabled(false);
            zoomIn.setEnabled(false);
        } else {
            showZoomedPoster();
        }

        WindowSizing.fit(this, owner, new Dimension(680, 800), new Dimension(400, 480));
    }

    private void showZoomedPoster() {
        int percent = zoom.getValue();
        zoomValue.setText(percent + "%");
        image.setIcon(MoviePosterStorage.preview(poster, 440 * percent / 100, 560 * percent / 100));
        image.revalidate();
    }

    private static final class ZoomSlider extends JComponent {
        private int value = 100;
        private boolean dragging;
        private Runnable onChange = () -> {};

        ZoomSlider() {
            setOpaque(true);
            setPreferredSize(new Dimension(360, 36));
            setMinimumSize(new Dimension(120, 30));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter mouse = new MouseAdapter() {
                public void mousePressed(MouseEvent e) {
                    if (!isEnabled()) return;
                    dragging = true;
                    updateValue(e.getX());
                }

                public void mouseDragged(MouseEvent e) {
                    if (dragging && isEnabled()) updateValue(e.getX());
                }

                public void mouseReleased(MouseEvent e) {
                    dragging = false;
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
        }

        int getValue() {
            return value;
        }

        void setValue(int next) {
            int bounded = Math.max(50, Math.min(200, next));
            if (value == bounded) return;
            value = bounded;
            repaint();
            onChange.run();
        }

        void addChangeListener(Runnable listener) {
            onChange = listener;
        }

        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int start = 14;
            int end = getWidth() - 14;
            int centerY = getHeight() / 2;
            if (end <= start) {
                g.dispose();
                return;
            }

            int thumbX = start + (value - 50) * (end - start) / 150;
            Color track = AdminTheme.isDark() ? new Color(75, 91, 112) : new Color(175, 188, 204);
            Color accent = AdminTheme.isDark() ? new Color(112, 184, 255) : new Color(32, 104, 178);
            Color thumb = AdminTheme.isDark() ? new Color(238, 244, 252) : new Color(31, 42, 58);
            g.setColor(getBackground());
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(track);
            g.drawLine(start, centerY, end, centerY);
            g.setColor(accent);
            g.drawLine(start, centerY, thumbX, centerY);

            g.setStroke(new BasicStroke(1f));
            for (int tick = 50; tick <= 200; tick += 25) {
                int x = start + (tick - 50) * (end - start) / 150;
                g.setColor(track);
                g.drawLine(x, centerY + 7, x, centerY + 12);
            }
            g.setColor(accent);
            g.fillOval(thumbX - 9, centerY - 9, 18, 18);
            g.setColor(thumb);
            g.setStroke(new BasicStroke(2f));
            g.drawOval(thumbX - 9, centerY - 9, 18, 18);
            g.dispose();
        }

        private void updateValue(int x) {
            int start = 14;
            int end = getWidth() - 14;
            if (end <= start) return;
            double position = Math.max(0, Math.min(1, (x - start) / (double) (end - start)));
            setValue(50 + (int) Math.round(position * 150));
        }
    }
}
