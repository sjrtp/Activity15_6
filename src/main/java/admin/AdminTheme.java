import javax.swing.*;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.time.format.DateTimeFormatter;

final class AdminTheme {
    static final String BOOKING_SEAT_BUTTON = "bookingSeatButton";
    private static boolean dark = true;

    private AdminTheme() {}

    static boolean isDark() { return dark; }

    static void setDark(boolean value) { dark = value; }

    static void apply(Component component) {
        Color background = dark ? new Color(9, 15, 29) : new Color(244, 247, 251);
        Color panel = dark ? new Color(14, 23, 39) : Color.WHITE;
        Color foreground = dark ? new Color(225, 235, 248) : new Color(31, 42, 58);
        Color field = dark ? new Color(21, 31, 48) : Color.WHITE;
        Color fieldText = dark ? new Color(238, 244, 252) : new Color(31, 42, 58);

        if (component instanceof Btn) {
            component.setForeground(Color.WHITE);
        } else if (component instanceof JTable table) {
            table.setBackground(field);
            table.setForeground(fieldText);
            table.setSelectionBackground(dark ? new Color(45, 93, 145) : new Color(190, 218, 247));
            table.setSelectionForeground(fieldText);
            table.setGridColor(dark ? new Color(55, 70, 91) : new Color(205, 213, 224));
            table.getTableHeader().setBackground(panel);
            table.getTableHeader().setForeground(foreground);
        } else if (component instanceof JTextComponent text) {
            text.setBackground(field);
            text.setForeground(fieldText);
            text.setCaretColor(fieldText);
            text.setSelectionColor(dark ? new Color(45, 93, 145) : new Color(190, 218, 247));
        } else if (component instanceof JComboBox<?> combo) {
            component.setBackground(field);
            component.setForeground(fieldText);
            combo.setOpaque(true);
            combo.setRenderer(new DefaultListCellRenderer() {
                public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                               boolean selected, boolean focused) {
                    super.getListCellRendererComponent(list, value, index, selected, focused);
                    if (value instanceof MovieShowing movie) {
                        String date = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy").format(movie.date());
                        String time = DateTimeFormatter.ofPattern("h:mm a").format(movie.time());
                        setText(movie.title() + "  |  " + date + "  |  " + time + "  |  " + movie.room());
                    }
                    setOpaque(true);
                    setBackground(selected
                            ? dark ? new Color(45, 93, 145) : new Color(190, 218, 247)
                            : field);
                    setForeground(fieldText);
                    return this;
                }
            });
        } else if (component instanceof JSpinner) {
            component.setBackground(field);
            component.setForeground(fieldText);
        } else if (component instanceof JLabel) {
            component.setForeground(foreground);
        } else if (component instanceof AbstractButton button) {
            button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            if (!Boolean.TRUE.equals(button.getClientProperty(BOOKING_SEAT_BUTTON))) {
                button.setBackground(panel);
                button.setForeground(foreground);
                button.setOpaque(true);
            }
        } else if (component instanceof JTabbedPane tabs) {
            tabs.setBackground(background);
            tabs.setForeground(foreground);
            tabs.setOpaque(true);
            for (int i = 0; i < tabs.getTabCount(); i++) {
                boolean selected = i == tabs.getSelectedIndex();
                tabs.setBackgroundAt(i, dark
                        ? selected ? new Color(39, 93, 154) : new Color(21, 31, 48)
                        : selected ? new Color(45, 105, 170) : new Color(228, 235, 243));
                tabs.setForegroundAt(i, dark || selected
                        ? new Color(245, 248, 255) : new Color(31, 42, 58));
            }
        } else if (component instanceof JPanel || component instanceof JScrollPane
                || component instanceof JViewport || component instanceof JDialog) {
            component.setBackground(background);
            component.setForeground(foreground);
            if (component instanceof JComponent swing) swing.setOpaque(true);
        }

        if (component instanceof JScrollPane scroll && scroll.getViewport() != null) {
            scroll.getViewport().setBackground(background);
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) apply(child);
        }
        if (component instanceof CalendarDateField dateField) dateField.applyTheme(dark);
    }
}
