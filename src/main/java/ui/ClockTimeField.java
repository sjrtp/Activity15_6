import javax.swing.*;
import java.awt.*;
import java.awt.geom.Line2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

final class ClockTimeField extends JPanel {
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("h:mm a");
    private final JButton chooseTime = new JButton();
    private Runnable onChange;
    private LocalTime time;

    ClockTimeField(LocalTime initialTime, Runnable onChange) {
        super(new BorderLayout());
        this.time = initialTime;
        this.onChange = onChange;
        setHandCursor(chooseTime);
        chooseTime.setHorizontalAlignment(SwingConstants.LEFT);
        chooseTime.setIcon(new ClockIcon());
        chooseTime.setToolTipText("Click to choose a time using the clock.");
        chooseTime.addActionListener(e -> chooseTime());
        add(chooseTime, BorderLayout.CENTER);
        updateTimeButton();
    }

    LocalTime getTime() {
        return time;
    }

    void setTime(LocalTime value) {
        time = value;
        updateTimeButton();
    }

    void setOnChange(Runnable callback) {
        onChange = callback;
    }

    private void updateTimeButton() {
        chooseTime.setText(FORMAT.format(time) + "   OPEN CLOCK");
    }

    private void chooseTime() {
        Window owner = SwingUtilities.getWindowAncestor(this);
        ClockDialog picker = new ClockDialog(owner, time);
        picker.setVisible(true);
        if (picker.getTime() != null) {
            setTime(picker.getTime());
            if (onChange != null) onChange.run();
        }
    }

    private static void setHandCursor(AbstractButton button) {
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    private static final class ClockDialog extends JDialog {
        private final JComboBox<String> hour = new JComboBox<>(values(1, 12));
        private final JComboBox<String> minute = new JComboBox<>(values(0, 59));
        private final JComboBox<String> period = new JComboBox<>(new String[]{"AM", "PM"});
        private final JLabel digitalTime = new JLabel("", SwingConstants.CENTER);
        private final JLabel clockHelp = new JLabel("", SwingConstants.CENTER);
        private final JToggleButton hourMode = new JToggleButton("PICK HOUR", true);
        private final JToggleButton minuteMode = new JToggleButton("PICK MINUTE");
        private final ClockFace clockFace = new ClockFace();
        private LocalTime result;

        ClockDialog(Window owner, LocalTime initialTime) {
            super(owner, "Choose showing time", Dialog.ModalityType.APPLICATION_MODAL);
            setDefaultCloseOperation(DISPOSE_ON_CLOSE);

            int hour12 = initialTime.getHour() % 12;
            hour.setSelectedItem(String.format("%02d", hour12 == 0 ? 12 : hour12));
            minute.setSelectedItem(String.format("%02d", initialTime.getMinute()));
            period.setSelectedItem(initialTime.getHour() < 12 ? "AM" : "PM");

            digitalTime.setFont(digitalTime.getFont().deriveFont(Font.BOLD, 28f));
            JPanel selectors = new JPanel(new GridLayout(1, 3, 10, 0));
            selectors.add(labeled("HOUR", hour));
            selectors.add(labeled("MINUTE", minute));
            selectors.add(labeled("AM / PM", period));

            ButtonGroup modes = new ButtonGroup();
            modes.add(hourMode);
            modes.add(minuteMode);
            JPanel modeButtons = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
            modeButtons.add(hourMode);
            modeButtons.add(minuteMode);
            JPanel clockControls = new JPanel(new BorderLayout(0, 5));
            clockControls.add(clockHelp, BorderLayout.NORTH);
            clockControls.add(modeButtons, BorderLayout.CENTER);

            JButton cancel = new JButton("CANCEL");
            JButton apply = new JButton("SET TIME");
            setHandCursor(cancel);
            setHandCursor(apply);
            setHandCursor(hourMode);
            setHandCursor(minuteMode);
            cancel.addActionListener(e -> dispose());
            apply.addActionListener(e -> {
                result = selectedTime();
                dispose();
            });
            JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
            actions.add(cancel);
            actions.add(apply);

            JPanel content = new JPanel(new BorderLayout(0, 12));
            content.setBorder(BorderFactory.createEmptyBorder(16, 20, 12, 20));
            content.add(digitalTime, BorderLayout.NORTH);
            content.add(clockFace, BorderLayout.CENTER);
            JPanel bottom = new JPanel(new BorderLayout(0, 10));
            bottom.add(clockControls, BorderLayout.NORTH);
            bottom.add(selectors, BorderLayout.CENTER);
            bottom.add(actions, BorderLayout.SOUTH);
            content.add(bottom, BorderLayout.SOUTH);
            setContentPane(content);

            hour.addActionListener(e -> updateClock());
            minute.addActionListener(e -> updateClock());
            period.addActionListener(e -> updateClock());
            hourMode.addActionListener(e -> updateClockMode());
            minuteMode.addActionListener(e -> updateClockMode());
            clockFace.addMouseListener(new MouseAdapter() {
                public void mousePressed(MouseEvent event) {
                    int hand = clockFace.handAt(event.getX(), event.getY());
                    if (hand != 0) selectMinuteMode(hand == 2);
                    selectFromClock(event.getX(), event.getY());
                }
            });
            clockFace.addMouseMotionListener(new MouseAdapter() {
                public void mouseDragged(MouseEvent event) {
                    selectFromClock(event.getX(), event.getY());
                }
            });
            AdminTheme.apply(this);
            updateClockMode();
            updateClock();
            pack();
            WindowSizing.fit(this, owner, getSize(), new Dimension(400, 400));
            getRootPane().setDefaultButton(apply);
        }

        LocalTime getTime() {
            return result;
        }

        private LocalTime selectedTime() {
            int hourValue = Integer.parseInt((String) hour.getSelectedItem());
            int minuteValue = Integer.parseInt((String) minute.getSelectedItem());
            if ("AM".equals(period.getSelectedItem())) {
                if (hourValue == 12) hourValue = 0;
            } else if (hourValue != 12) {
                hourValue += 12;
            }
            return LocalTime.of(hourValue, minuteValue);
        }

        private void updateClock() {
            LocalTime value = selectedTime();
            digitalTime.setText(FORMAT.format(value));
            clockFace.setTime(value);
        }

        private void updateClockMode() {
            clockHelp.setText(minuteMode.isSelected()
                    ? "Drag minute hand or click dial."
                    : "Drag hour hand or click dial.");
            Color active = AdminTheme.isDark() ? new Color(39, 93, 154) : new Color(45, 105, 170);
            Color inactive = AdminTheme.isDark() ? new Color(21, 31, 48) : new Color(228, 235, 243);
            hourMode.setOpaque(true);
            minuteMode.setOpaque(true);
            hourMode.setBackground(hourMode.isSelected() ? active : inactive);
            minuteMode.setBackground(minuteMode.isSelected() ? active : inactive);
            hourMode.setForeground(AdminTheme.isDark() || hourMode.isSelected()
                    ? new Color(245, 248, 255) : new Color(31, 42, 58));
            minuteMode.setForeground(AdminTheme.isDark() || minuteMode.isSelected()
                    ? new Color(245, 248, 255) : new Color(31, 42, 58));
        }

        private void selectMinuteMode(boolean minutes) {
            minuteMode.setSelected(minutes);
            hourMode.setSelected(!minutes);
            updateClockMode();
        }

        private void selectFromClock(int x, int y) {
            int selected = clockFace.valueAt(x, y, minuteMode.isSelected());
            if (selected < 0) return;
            if (minuteMode.isSelected()) minute.setSelectedItem(String.format("%02d", selected));
            else hour.setSelectedItem(String.format("%02d", selected));
            updateClock();
        }

        private static JPanel labeled(String label, JComponent control) {
            JPanel panel = new JPanel(new BorderLayout(0, 4));
            panel.add(new JLabel(label, SwingConstants.CENTER), BorderLayout.NORTH);
            panel.add(control, BorderLayout.CENTER);
            return panel;
        }

        private static String[] values(int first, int last) {
            List<String> values = new ArrayList<>();
            for (int value = first; value <= last; value++) {
                values.add(String.format("%02d", value));
            }
            return values.toArray(new String[0]);
        }

    }

    private static final class ClockFace extends JComponent {
        private LocalTime time = LocalTime.NOON;

        ClockFace() {
            setPreferredSize(new Dimension(230, 230));
            setOpaque(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        void setTime(LocalTime value) {
            time = value;
            repaint();
        }

        int valueAt(int x, int y, boolean minuteMode) {
            int centerX = getWidth() / 2;
            int centerY = getHeight() / 2;
            int dx = x - centerX;
            int dy = y - centerY;
            int radius = Math.min(getWidth(), getHeight()) / 2 - 7;
            if (dx * dx + dy * dy > radius * radius) return -1;
            double angle = Math.atan2(dy, dx) + Math.PI / 2;
            if (angle < 0) angle += Math.PI * 2;
            if (minuteMode) return (int) Math.round(angle * 60 / (Math.PI * 2)) % 60;
            int hour = (int) Math.round(angle * 12 / (Math.PI * 2)) % 12;
            return hour == 0 ? 12 : hour;
        }

        int handAt(int x, int y) {
            int centerX = getWidth() / 2;
            int centerY = getHeight() / 2;
            int radius = Math.min(getWidth(), getHeight()) / 2 - 7;
            double minuteAngle = Math.PI * 2 * time.getMinute() / 60 - Math.PI / 2;
            double hourAngle = Math.PI * 2 * ((time.getHour() % 12 + time.getMinute() / 60.0) / 12)
                    - Math.PI / 2;
            double minuteDistance = distanceToHand(x, y, centerX, centerY,
                    pointX(centerX, radius - 20, minuteAngle), pointY(centerY, radius - 20, minuteAngle));
            double hourDistance = distanceToHand(x, y, centerX, centerY,
                    pointX(centerX, radius - 46, hourAngle), pointY(centerY, radius - 46, hourAngle));
            if (Math.min(minuteDistance, hourDistance) > 14) return 0;
            return minuteDistance < hourDistance ? 2 : 1;
        }

        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(AdminTheme.isDark() ? new Color(9, 15, 29) : new Color(244, 247, 251));
            g.fillRect(0, 0, getWidth(), getHeight());
            int diameter = Math.min(getWidth(), getHeight()) - 14;
            int radius = diameter / 2;
            int centerX = getWidth() / 2;
            int centerY = getHeight() / 2;
            Color face = AdminTheme.isDark() ? new Color(21, 31, 48) : Color.WHITE;
            Color text = AdminTheme.isDark() ? new Color(238, 244, 252) : new Color(31, 42, 58);
            g.setColor(face);
            g.fillOval(centerX - radius, centerY - radius, diameter, diameter);
            g.setColor(AdminTheme.isDark() ? new Color(95, 125, 160) : new Color(120, 140, 165));
            g.setStroke(new BasicStroke(2f));
            g.drawOval(centerX - radius, centerY - radius, diameter, diameter);

            for (int tick = 0; tick < 60; tick++) {
                double angle = Math.PI * 2 * tick / 60 - Math.PI / 2;
                int outer = radius - 8;
                int inner = outer - (tick % 5 == 0 ? 9 : 4);
                g.setColor(tick % 5 == 0 ? text : new Color(110, 125, 145));
                g.setStroke(new BasicStroke(tick % 5 == 0 ? 2f : 1f));
                g.drawLine(pointX(centerX, outer, angle), pointY(centerY, outer, angle),
                        pointX(centerX, inner, angle), pointY(centerY, inner, angle));
            }

            g.setColor(text);
            g.setFont(getFont().deriveFont(Font.BOLD, 15f));
            for (int number = 1; number <= 12; number++) {
                double angle = Math.PI * 2 * number / 12 - Math.PI / 2;
                int x = pointX(centerX, radius - 30, angle);
                int y = pointY(centerY, radius - 30, angle);
                String label = Integer.toString(number);
                FontMetrics metrics = g.getFontMetrics();
                g.drawString(label, x - metrics.stringWidth(label) / 2,
                        y + metrics.getAscent() / 3);
            }

            double minuteAngle = Math.PI * 2 * time.getMinute() / 60 - Math.PI / 2;
            double hourAngle = Math.PI * 2 * ((time.getHour() % 12 + time.getMinute() / 60.0) / 12)
                    - Math.PI / 2;
            Color accent = AdminTheme.isDark() ? new Color(112, 184, 255) : new Color(32, 104, 178);
            g.setColor(text);
            g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Double(centerX, centerY,
                    pointX(centerX, radius - 46, hourAngle), pointY(centerY, radius - 46, hourAngle)));
            g.setColor(accent);
            g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Double(centerX, centerY,
                    pointX(centerX, radius - 20, minuteAngle), pointY(centerY, radius - 20, minuteAngle)));
            g.fillOval(centerX - 5, centerY - 5, 10, 10);
            g.dispose();
        }

        private static int pointX(int center, int radius, double angle) {
            return center + (int) Math.round(Math.cos(angle) * radius);
        }

        private static int pointY(int center, int radius, double angle) {
            return center + (int) Math.round(Math.sin(angle) * radius);
        }

        private static double distanceToHand(int x, int y, int x1, int y1, int x2, int y2) {
            double dx = x2 - x1;
            double dy = y2 - y1;
            double lengthSquared = dx * dx + dy * dy;
            double position = lengthSquared == 0 ? 0
                    : Math.max(0, Math.min(1, ((x - x1) * dx + (y - y1) * dy) / lengthSquared));
            return Point.distance(x, y, x1 + position * dx, y1 + position * dy);
        }
    }

    private static final class ClockIcon implements Icon {
        public int getIconWidth() { return 16; }
        public int getIconHeight() { return 16; }

        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setColor(component.getForeground());
            g.drawOval(x + 2, y + 2, 12, 12);
            g.drawLine(x + 8, y + 4, x + 8, y + 8);
            g.drawLine(x + 8, y + 8, x + 11, y + 10);
            g.dispose();
        }
    }
}
