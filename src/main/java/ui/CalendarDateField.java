import javax.swing.*;
import java.awt.*;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;

final class CalendarDateField extends JPanel {
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("MMM d, yyyy");
    private static final DateTimeFormatter FULL_FORMAT = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy");
    private LocalDate date;
    private final JButton chooseDate = new JButton();
    private final JButton previous = new JButton("- 1 DAY");
    private final JButton next = new JButton("+ 1 DAY");
    private LocalDate highlightFrom;
    private LocalDate highlightTo;
    private Runnable onChanged;
    private final LocalDate minimumDate;

    CalendarDateField(LocalDate initialDate) {
        this(initialDate, null);
    }

    CalendarDateField(LocalDate initialDate, LocalDate minimumDate) {
        super(new BorderLayout(6, 0));
        date = initialDate;
        this.minimumDate = minimumDate;
        setHandCursor(chooseDate);
        setHandCursor(previous);
        setHandCursor(next);
        chooseDate.setHorizontalAlignment(SwingConstants.LEFT);
        chooseDate.setMargin(new Insets(2, 6, 2, 6));
        chooseDate.setIcon(new CalendarIcon());
        chooseDate.setToolTipText("Open the calendar to choose a date.");
        previous.addActionListener(e -> setDate(date.minusDays(1)));
        next.addActionListener(e -> setDate(date.plusDays(1)));
        chooseDate.addActionListener(e -> chooseDate());
        add(previous, BorderLayout.WEST);
        add(chooseDate, BorderLayout.CENTER);
        add(next, BorderLayout.EAST);
        updateDateButton();
    }

    void applyTheme(boolean dark) {
        Color secondary = dark ? new Color(31, 48, 69) : new Color(221, 234, 249);
        Color secondaryText = dark ? new Color(222, 235, 250) : new Color(35, 67, 102);
        Color accent = dark ? new Color(43, 111, 178) : new Color(45, 105, 170);
        Color border = dark ? new Color(75, 135, 195) : new Color(45, 105, 170);
        styleButton(previous, secondary, secondaryText, border);
        styleButton(next, accent, Color.WHITE, border);
        styleButton(chooseDate, dark ? new Color(35, 83, 132) : new Color(54, 117, 184),
                Color.WHITE, border);
    }

    private static void styleButton(JButton button, Color background, Color foreground, Color border) {
        button.setBackground(button.isEnabled() ? background : new Color(105, 115, 128));
        button.setForeground(button.isEnabled() ? foreground : new Color(225, 228, 233));
        button.setOpaque(true);
        button.setContentAreaFilled(true);
        button.setFocusPainted(false);
        button.setBorderPainted(true);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(border),
                BorderFactory.createEmptyBorder(3, 7, 3, 7)));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    LocalDate getDate() {
        return date;
    }

    void setDate(LocalDate value) {
        if (minimumDate != null && value.isBefore(minimumDate)) return;
        date = value;
        updateDateButton();
        if (onChanged != null) onChanged.run();
    }

    void setOnChanged(Runnable callback) {
        onChanged = callback;
    }

    void setHighlightRange(LocalDate from, LocalDate to) {
        highlightFrom = from;
        highlightTo = to;
    }

    private void updateDateButton() {
        chooseDate.setText(FORMAT.format(date) + "   OPEN CALENDAR");
        chooseDate.setToolTipText("Current date: " + FULL_FORMAT.format(date)
                + ". Click to open the calendar.");
        previous.setEnabled(minimumDate == null || date.isAfter(minimumDate));
        applyTheme(AdminTheme.isDark());
    }

    private void chooseDate() {
        Window owner = SwingUtilities.getWindowAncestor(this);
        CalendarDialog picker = new CalendarDialog(owner, date, highlightFrom, highlightTo, minimumDate);
        picker.setVisible(true);
        if (picker.getDate() != null) setDate(picker.getDate());
    }

    private static final class CalendarDialog extends JDialog {
        private final JComboBox<String> monthSelect = new JComboBox<>(monthNames());
        private final JComboBox<Integer> yearSelect = new JComboBox<>();
        private final JPanel days = new JPanel(new GridLayout(0, 7, 4, 4));
        private YearMonth month;
        private LocalDate selectedDate;
        private LocalDate result;
        private boolean syncingMonth;
        private final LocalDate highlightFrom;
        private final LocalDate highlightTo;
        private final LocalDate minimumDate;

        CalendarDialog(Window owner, LocalDate initialDate) {
            this(owner, initialDate, null, null, null);
        }

        CalendarDialog(Window owner, LocalDate initialDate, LocalDate highlightFrom,
                       LocalDate highlightTo, LocalDate minimumDate) {
            super(owner, "Choose showing date", Dialog.ModalityType.APPLICATION_MODAL);
            this.highlightFrom = highlightFrom;
            this.highlightTo = highlightTo;
            this.minimumDate = minimumDate;
            month = YearMonth.from(initialDate);
            selectedDate = initialDate;
            setDefaultCloseOperation(DISPOSE_ON_CLOSE);
            for (int year = 1900; year <= 2100; year++) yearSelect.addItem(year);
            if (initialDate.getYear() < 1900 || initialDate.getYear() > 2100) {
                yearSelect.addItem(initialDate.getYear());
            }
            yearSelect.setMaximumRowCount(12);
            monthSelect.setMaximumRowCount(12);
            monthSelect.setToolTipText("Choose a month.");
            yearSelect.setToolTipText("Choose a year.");
            syncMonthControls();
            monthSelect.addActionListener(e -> changeMonthFromControls());
            yearSelect.addActionListener(e -> changeMonthFromControls());

            JButton previous = new JButton("<");
            JButton next = new JButton(">");
            setHandCursor(previous);
            setHandCursor(next);
            previous.setToolTipText("Previous month");
            next.setToolTipText("Next month");
            previous.addActionListener(e -> changeMonth(-1));
            next.addActionListener(e -> changeMonth(1));
            JPanel monthYear = new JPanel(new GridLayout(1, 2, 6, 0));
            monthYear.add(monthSelect);
            monthYear.add(yearSelect);
            JPanel heading = new JPanel(new BorderLayout(8, 0));
            heading.add(previous, BorderLayout.WEST);
            heading.add(monthYear, BorderLayout.CENTER);
            heading.add(next, BorderLayout.EAST);

            days.setBorder(BorderFactory.createEmptyBorder(8, 0, 8, 0));
            JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
            JButton today = new JButton("TODAY");
            JButton cancel = new JButton("CANCEL");
            setHandCursor(today);
            setHandCursor(cancel);
            today.addActionListener(e -> {
                result = LocalDate.now();
                dispose();
            });
            cancel.addActionListener(e -> dispose());
            actions.add(today);
            actions.add(cancel);

            JPanel content = new JPanel(new BorderLayout(0, 8));
            content.setBorder(BorderFactory.createEmptyBorder(14, 14, 10, 14));
            content.add(heading, BorderLayout.NORTH);
            content.add(days, BorderLayout.CENTER);
            content.add(actions, BorderLayout.SOUTH);
            setContentPane(content);
            AdminTheme.apply(this);
            boolean dark = AdminTheme.isDark();
            Color secondary = dark ? new Color(31, 48, 69) : new Color(221, 234, 249);
            Color secondaryText = dark ? new Color(222, 235, 250) : new Color(35, 67, 102);
            Color accent = dark ? new Color(43, 111, 178) : new Color(45, 105, 170);
            Color border = dark ? new Color(75, 135, 195) : new Color(45, 105, 170);
            styleButton(previous, secondary, secondaryText, border);
            styleButton(next, secondary, secondaryText, border);
            styleButton(today, accent, Color.WHITE, border);
            styleButton(cancel, secondary, secondaryText, border);
            renderMonth();
            pack();
            WindowSizing.fit(this, owner, getSize(), new Dimension(360, 360));
        }

        LocalDate getDate() {
            return result;
        }

        private void changeMonth(int amount) {
            month = month.plusMonths(amount);
            syncMonthControls();
            renderMonth();
        }

        private void changeMonthFromControls() {
            if (syncingMonth || yearSelect.getSelectedItem() == null) return;
            month = YearMonth.of((Integer) yearSelect.getSelectedItem(), monthSelect.getSelectedIndex() + 1);
            renderMonth();
        }

        private void syncMonthControls() {
            syncingMonth = true;
            monthSelect.setSelectedIndex(month.getMonthValue() - 1);
            yearSelect.setSelectedItem(month.getYear());
            syncingMonth = false;
        }

        private void renderMonth() {
            days.removeAll();
            Color text = AdminTheme.isDark()
                    ? new Color(238, 244, 252) : new Color(31, 42, 58);
            String[] weekdays = {"SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"};
            for (String weekday : weekdays) {
                JLabel label = new JLabel(weekday, SwingConstants.CENTER);
                label.setFont(label.getFont().deriveFont(Font.BOLD, 11f));
                label.setForeground(text);
                days.add(label);
            }

            int firstDay = month.atDay(1).getDayOfWeek().getValue() % 7;
            for (int i = 0; i < firstDay; i++) days.add(new JLabel());
            for (int day = 1; day <= month.lengthOfMonth(); day++) {
                LocalDate value = month.atDay(day);
                JButton button = new JButton(Integer.toString(day));
                setHandCursor(button);
                boolean selected = value.equals(selectedDate);
                boolean highlighted = highlightFrom != null && highlightTo != null
                        && !value.isBefore(highlightFrom) && !value.isAfter(highlightTo);
                button.setOpaque(true);
                button.setBackground(selected
                        ? (AdminTheme.isDark() ? new Color(39, 93, 154) : new Color(45, 105, 170))
                        : highlighted
                        ? (AdminTheme.isDark() ? new Color(48, 82, 120) : new Color(190, 218, 247))
                        : (AdminTheme.isDark() ? new Color(21, 31, 48) : Color.WHITE));
                button.setForeground(selected ? Color.WHITE
                        : AdminTheme.isDark() ? new Color(238, 244, 252) : new Color(31, 42, 58));
                button.setBorder(BorderFactory.createEmptyBorder(6, 4, 6, 4));
                if (minimumDate != null && value.isBefore(minimumDate)) {
                    button.setEnabled(false);
                }
                button.addActionListener(e -> {
                    result = value;
                    dispose();
                });
                days.add(button);
            }
            days.revalidate();
            days.repaint();
        }

        private static String[] monthNames() {
            String[] names = new String[12];
            for (Month month : Month.values()) {
                names[month.getValue() - 1] = month.getDisplayName(TextStyle.FULL, Locale.ENGLISH);
            }
            return names;
        }
    }

    private static void setHandCursor(AbstractButton button) {
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    private static final class CalendarIcon implements Icon {
        public int getIconWidth() { return 16; }
        public int getIconHeight() { return 16; }

        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setColor(component.getForeground());
            g.drawRoundRect(x + 1, y + 3, 13, 12, 2, 2);
            g.drawLine(x + 1, y + 6, x + 14, y + 6);
            g.drawLine(x + 5, y + 1, x + 5, y + 5);
            g.drawLine(x + 10, y + 1, x + 10, y + 5);
            g.dispose();
        }
    }
}
