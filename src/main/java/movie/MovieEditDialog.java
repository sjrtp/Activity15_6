import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

final class MovieEditDialog extends JDialog {
    private static final int POSTER_PREVIEW_WIDTH = 220;
    private static final int POSTER_PREVIEW_HEIGHT = 308;
    private static final int POSTER_NAME_LIMIT = 36;
    private final MovieShowing existing;
    private final List<MovieShowing> groupShowings = new ArrayList<>();
    private final Map<LocalDate, LinkedHashSet<TimeSlot>> dateTimeSlots = new LinkedHashMap<>();
    private final Map<LocalDate, LinkedHashSet<TimeSlot>> rangeDateTimeSlots = new LinkedHashMap<>();
    private final Runnable onSaved;
    private final Consumer<MovieShowing> onViewBookings;
    private final JTextField title = new JTextField();
    private final CalendarDateField date;
    private final ClockTimeField startTime;
    private final ClockTimeField endTime;
    private final JTextField room = new JTextField();
    private final JToggleButton oneDate = new JToggleButton("ONE DATE");
    private final JToggleButton dateRange = new JToggleButton("DATE RANGE");
    private final JToggleButton customDates = new JToggleButton("CUSTOM DATES");
    private final CalendarDateField rangeStart;
    private final CalendarDateField rangeEnd;
    private final DefaultListModel<LocalDate> customDateModel = new DefaultListModel<>();
    private final JList<LocalDate> customDateList = new JList<>(customDateModel);
    private final DefaultListModel<LocalDate> rangeDateModel = new DefaultListModel<>();
    private final JList<LocalDate> rangeDateList = new JList<>(rangeDateModel);
    private final DefaultListModel<TimeSlot> timeSlotModel = new DefaultListModel<>();
    private final JList<TimeSlot> timeSlotList = new JList<>(timeSlotModel);
    private final JLabel timeSlotScope = new JLabel("Time slots apply only to the chosen date.");
    private final JButton rangeApplyToAllButton = new JButton("APPLY TO ALL DATES");
    private final CardLayout bulkDateCards = new CardLayout();
    private final JPanel bulkDateCardContainer = new JPanel(bulkDateCards);
    private final JTextArea description = new JTextArea(4, 24);
    private final JLabel posterName = new JLabel("No new poster selected");
    private final JLabel posterPreview = new JLabel("NO POSTER", SwingConstants.CENTER);
    private final JLabel duration = new JLabel(" ");
    private final JLabel status = new JLabel(" ");
    private final Btn save = new Btn("SAVE MOVIE", new Color(40, 145, 95));
    private final JToggleButton themeToggle = new JToggleButton();
    private boolean updatingRangeDates;
    private File posterFile;

    MovieEditDialog(Dialog owner, MovieShowing existing, List<MovieShowing> group,
                    Runnable onSaved, Consumer<MovieShowing> onViewBookings) {
        super(owner, existing == null ? "Add Movie" : "Edit Movie", true);
        this.existing = existing;
        this.onSaved = onSaved;
        this.onViewBookings = onViewBookings;
        groupShowings.clear();
        groupShowings.addAll(group);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        LocalDate movieDate = existing == null ? LocalDate.now() : existing.date();
        LocalDate minimumDate = existing == null ? LocalDate.now() : null;
        LocalTime currentPeriod = LocalTime.now();
        LocalTime initialStart = existing == null
                ? withPeriod(LocalTime.of(13, 0), currentPeriod) : existing.time();
        LocalTime initialEnd = existing == null ? initialStart.plusHours(2) : existing.endAt().toLocalTime();
        date = new CalendarDateField(movieDate, minimumDate);
        rangeStart = new CalendarDateField(movieDate, minimumDate);
        rangeEnd = new CalendarDateField(movieDate, minimumDate);
        startTime = new ClockTimeField(initialStart, this::startTimeChanged);
        endTime = new ClockTimeField(initialEnd, this::updateDuration);
        title.setColumns(36);
        if (existing == null) {
            oneDate.setSelected(true);
        }

        JPanel fields = new JPanel(new GridBagLayout());
        fields.setBorder(BorderFactory.createEmptyBorder(18, 20, 12, 20));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 5, 5, 5);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.anchor = GridBagConstraints.NORTHWEST;
        addField(fields, c, 0, "Movie title", title);
        if (existing == null) addField(fields, c, 1, "Showing dates", bulkDatePanel());
        else addField(fields, c, 1, "Showing dates", editDatePanel());

        if (existing == null) {
            addField(fields, c, 2, "Time slots", timeSlotPanel());
            addField(fields, c, 3, "Cinema / room", room);
            addField(fields, c, 4, "Description", descriptionScroll());
        } else {
            addField(fields, c, 2, "Time slots", timeSlotPanel());
            addField(fields, c, 3, "Duration", duration);
            addField(fields, c, 4, "Cinema / room", room);
            addField(fields, c, 5, "Description", descriptionScroll());
        }
        fields.setPreferredSize(new Dimension(760, fields.getPreferredSize().height));
        JPanel editor = new JPanel(new GridBagLayout());
        GridBagConstraints editorConstraints = new GridBagConstraints();
        editorConstraints.gridy = 0;
        editorConstraints.anchor = GridBagConstraints.NORTH;
        editorConstraints.weighty = 1;
        editorConstraints.insets = new Insets(0, 0, 0, 20);
        editor.add(fields, editorConstraints);
        editorConstraints.gridx = 1;
        editorConstraints.insets = new Insets(0, 0, 0, 0);
        editor.add(posterPanel(), editorConstraints);
        JScrollPane editorScroll = new JScrollPane(editor,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        editorScroll.setBorder(BorderFactory.createEmptyBorder());

        status.setForeground(new Color(190, 65, 65));
        JPanel topBar = new JPanel(new BorderLayout(12, 0));
        topBar.setBorder(BorderFactory.createEmptyBorder(8, 12, 4, 12));
        themeToggle.setSelected(AdminTheme.isDark());
        updateThemeText();
        themeToggle.addActionListener(e -> changeTheme(themeToggle.isSelected()));
        topBar.add(status, BorderLayout.CENTER);
        topBar.add(themeToggle, BorderLayout.EAST);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 10));
        Btn cancel = new Btn("CANCEL", new Color(90, 90, 120));
        cancel.addActionListener(e -> dispose());
        save.addActionListener(e -> saveMovie());
        actions.add(cancel);
        actions.add(save);

        add(topBar, BorderLayout.NORTH);
        add(editorScroll, BorderLayout.CENTER);
        add(actions, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(save);
        loadExisting();
        updateDuration();
        pack();
        WindowSizing.fitAspectRatio(this, owner, 1280, 1280, 16, 9);
        AdminTheme.apply(this);
        applyHandCursors(getContentPane());
    }

    private static void applyHandCursors(Component component) {
        if (component instanceof AbstractButton) {
            component.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) applyHandCursors(child);
        }
    }

    private JScrollPane descriptionScroll() {
        description.setLineWrap(true);
        description.setWrapStyleWord(true);
        return new JScrollPane(description);
    }

    private JPanel editDatePanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 0));
        customDateList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        customDateList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) refreshEditTimeSlots();
        });
        customDateList.setVisibleRowCount(4);
        customDateList.setCellRenderer(new DefaultListCellRenderer() {
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                           boolean selected, boolean focused) {
                LocalDate day = (LocalDate) value;
                JLabel label = (JLabel) super.getListCellRendererComponent(
                        list, java.time.format.DateTimeFormatter
                                .ofPattern("EEEE, MMMM d, yyyy").format(day),
                        index, selected, focused);
                label.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
                return label;
            }
        });
        JScrollPane scroll = new JScrollPane(customDateList);
        scroll.setPreferredSize(new Dimension(300, 96));
        panel.add(scroll, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        JButton addDate = new JButton("ADD DATE");
        JButton removeDate = new JButton("REMOVE DATE");
        addDate.addActionListener(e -> addCustomDate());
        removeDate.addActionListener(e -> removeSelectedDate());
        actions.add(addDate);
        actions.add(removeDate);
        panel.add(actions, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel bulkDatePanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        Runnable updateRangeHighlight = () -> {
            rangeStart.setHighlightRange(rangeStart.getDate(), rangeEnd.getDate());
            rangeEnd.setHighlightRange(rangeStart.getDate(), rangeEnd.getDate());
            refreshRangeDateList();
        };
        rangeStart.setOnChanged(updateRangeHighlight);
        rangeEnd.setOnChanged(updateRangeHighlight);
        JPanel modes = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        for (JToggleButton mode : new JToggleButton[]{oneDate, dateRange, customDates}) {
            mode.setFocusPainted(false);
            modes.add(mode);
        }
        oneDate.addActionListener(e -> selectDateMode(oneDate));
        dateRange.addActionListener(e -> selectDateMode(dateRange));
        customDates.addActionListener(e -> selectDateMode(customDates));

        bulkDateCardContainer.removeAll();
        date.setPreferredSize(new Dimension(500, 44));
        bulkDateCardContainer.setPreferredSize(new Dimension(500, 72));
        bulkDateCardContainer.add(date, "ONE");

        JPanel rangeFields = new JPanel(new GridLayout(1, 2, 10, 0));
        rangeStart.setPreferredSize(new Dimension(230, 44));
        rangeEnd.setPreferredSize(new Dimension(230, 44));
        rangeFields.add(labeledControl("FROM", rangeStart));
        rangeFields.add(labeledControl("TO", rangeEnd));

        rangeDateList.setVisibleRowCount(3);
        rangeDateList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        rangeDateList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) refreshNewRangeTimeSlots();
        });
        rangeDateList.setCellRenderer(new DefaultListCellRenderer() {
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                           boolean selected, boolean focused) {
                LocalDate day = (LocalDate) value;
                JLabel label = (JLabel) super.getListCellRendererComponent(
                        list, java.time.format.DateTimeFormatter.ofPattern("EEE, MMM d, yyyy").format(day),
                        index, selected, focused);
                label.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
                return label;
            }
        });
        JScrollPane rangeDateScroll = new JScrollPane(rangeDateList);
        rangeDateScroll.setPreferredSize(new Dimension(500, 60));
        JLabel rangeHint = new JLabel("Select a date to edit only its times; clear selection to apply to all.");
        JPanel range = new JPanel(new BorderLayout(6, 6));
        range.add(rangeFields, BorderLayout.NORTH);
        range.add(rangeDateScroll, BorderLayout.CENTER);
        range.add(rangeHint, BorderLayout.SOUTH);
        range.setPreferredSize(new Dimension(500, 142));
        bulkDateCardContainer.add(range, "RANGE");

        customDateList.setVisibleRowCount(4);
        customDateList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        customDateList.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) refreshNewCustomTimeSlots();
        });
        customDateList.setCellRenderer(new DefaultListCellRenderer() {
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                           boolean selected, boolean focused) {
                LocalDate day = (LocalDate) value;
                JLabel label = (JLabel) super.getListCellRendererComponent(
                        list, java.time.format.DateTimeFormatter.ofPattern("EEE, MMM d, yyyy").format(day),
                        index, selected, focused);
                label.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
                return label;
            }
        });
        JScrollPane customScroll = new JScrollPane(customDateList);
        customScroll.setPreferredSize(new Dimension(300, 54));
        bulkDateCardContainer.setPreferredSize(new Dimension(500, 142));
        JPanel custom = new JPanel(new BorderLayout(8, 0));
        custom.add(customScroll, BorderLayout.CENTER);
        JPanel customActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        JButton addDate = new JButton("ADD DATE");
        JButton removeDate = new JButton("REMOVE");
        addDate.addActionListener(e -> addCustomDate());
        removeDate.addActionListener(e -> removeSelectedDate());
        customActions.add(addDate);
        customActions.add(removeDate);
        custom.add(customActions, BorderLayout.SOUTH);
        bulkDateCardContainer.add(custom, "CUSTOM");

        panel.add(modes, BorderLayout.NORTH);
        panel.add(bulkDateCardContainer, BorderLayout.CENTER);
        selectDateMode(oneDate);
        return panel;
    }

    private void selectDateMode(JToggleButton selected) {
        oneDate.setSelected(selected == oneDate);
        dateRange.setSelected(selected == dateRange);
        customDates.setSelected(selected == customDates);
        rangeStart.setHighlightRange(rangeStart.getDate(), rangeEnd.getDate());
        rangeEnd.setHighlightRange(rangeStart.getDate(), rangeEnd.getDate());
        bulkDateCards.show(bulkDateCardContainer, selected == oneDate ? "ONE"
                : selected == dateRange ? "RANGE" : "CUSTOM");
        if (existing == null) {
            rangeApplyToAllButton.setVisible(selected == dateRange);
            if (selected == oneDate) {
                timeSlotScope.setText("Time slots apply only to the chosen date.");
            } else if (selected == dateRange) {
                refreshRangeDateList();
            } else {
                LinkedHashSet<TimeSlot> initialSlots = new LinkedHashSet<>(timeSlots());
                for (LocalDate customDate : dateList()) {
                    dateTimeSlots.putIfAbsent(customDate, new LinkedHashSet<>(initialSlots));
                }
                if (customDateModel.isEmpty()) {
                    refreshNewCustomTimeSlots();
                } else {
                    if (customDateList.getSelectedIndex() < 0) customDateList.setSelectedIndex(0);
                    else refreshNewCustomTimeSlots();
                }
            }
        }
    }

    private List<LocalDate> rangeDates() {
        LocalDate start = rangeStart.getDate();
        LocalDate end = rangeEnd.getDate();
        if (end.isBefore(start)) return new ArrayList<>();
        List<LocalDate> dates = new ArrayList<>();
        long days = ChronoUnit.DAYS.between(start, end);
        for (long offset = 0; offset <= days; offset++) dates.add(start.plusDays(offset));
        return dates;
    }

    private void refreshRangeDateList() {
        if (existing != null || !dateRange.isSelected()) return;

        List<LocalDate> dates = rangeDates();
        LocalDate previousSelection = rangeDateList.getSelectedValue();
        List<LocalDate> previousDates = new ArrayList<>();
        for (int i = 0; i < rangeDateModel.size(); i++) previousDates.add(rangeDateModel.get(i));
        LinkedHashSet<TimeSlot> inherited = commonRangeTimeSlots(previousDates);
        if (inherited == null) inherited = new LinkedHashSet<>(timeSlots());

        updatingRangeDates = true;
        rangeDateModel.clear();
        if (!dates.isEmpty()) {
            rangeDateTimeSlots.keySet().retainAll(new LinkedHashSet<>(dates));
            for (LocalDate day : dates) {
                rangeDateTimeSlots.putIfAbsent(day, new LinkedHashSet<>(inherited));
                rangeDateModel.addElement(day);
            }
            if (previousSelection != null && dates.contains(previousSelection)) {
                rangeDateList.setSelectedValue(previousSelection, true);
            }
        }
        updatingRangeDates = false;
        refreshNewRangeTimeSlots();
    }

    private LinkedHashSet<TimeSlot> commonRangeTimeSlots(List<LocalDate> dates) {
        LinkedHashSet<TimeSlot> common = null;
        for (LocalDate day : dates) {
            LinkedHashSet<TimeSlot> slots = rangeDateTimeSlots.get(day);
            if (slots == null) continue;
            if (common == null) common = new LinkedHashSet<>(slots);
            else common.retainAll(slots);
        }
        return common;
    }

    private void refreshNewRangeTimeSlots() {
        if (existing != null || !dateRange.isSelected() || updatingRangeDates) return;

        LocalDate selectedDate = rangeDateList.getSelectedValue();
        List<LocalDate> dates = rangeDates();
        LinkedHashSet<TimeSlot> slots = selectedDate == null
                ? commonRangeTimeSlots(dates)
                : rangeDateTimeSlots.get(selectedDate);
        timeSlotModel.clear();
        timeSlotList.clearSelection();
        if (slots != null) {
            List<TimeSlot> sorted = new ArrayList<>(slots);
            sorted.sort((a, b) -> a.start().compareTo(b.start()));
            for (TimeSlot slot : sorted) timeSlotModel.addElement(slot);
        }

        if (selectedDate == null) {
            timeSlotScope.setText("Shared times; edits apply to all dates in this range.");
        } else {
            String dateText = java.time.format.DateTimeFormatter
                    .ofPattern("EEE, MMM d, yyyy").format(selectedDate);
            timeSlotScope.setText("Selected: " + dateText + ". Edits apply to this date only.");
        }
    }

    private void addCustomDate() {
        JDialog picker = new JDialog(this, "Choose showing dates", true);
        LocalDate todayDate = LocalDate.now();
        LinkedHashSet<LocalDate> selectedDates = new LinkedHashSet<>();
        for (int i = 0; i < customDateModel.size(); i++) selectedDates.add(customDateModel.get(i));
        LocalDate initialDate = selectedDates.stream()
                .filter(day -> !day.isBefore(todayDate))
                .min(LocalDate::compareTo)
                .orElse(todayDate);
        YearMonth[] month = {YearMonth.from(initialDate)};
        boolean[] syncingMonth = {false};

        JComboBox<java.time.Month> monthSelect = new JComboBox<>();
        monthSelect.setRenderer(new DefaultListCellRenderer() {
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                           boolean selected, boolean focused) {
                String text = value instanceof java.time.Month selectedMonth
                        ? selectedMonth.getDisplayName(TextStyle.FULL, Locale.ENGLISH) : "";
                return super.getListCellRendererComponent(list, text, index, selected, focused);
            }
        });
        JComboBox<Integer> yearSelect = new JComboBox<>();
        for (int year = todayDate.getYear(); year <= 2100; year++) yearSelect.addItem(year);
        yearSelect.setSelectedItem(month[0].getYear());
        Runnable populateMonths = () -> {
            syncingMonth[0] = true;
            monthSelect.removeAllItems();
            int year = (Integer) yearSelect.getSelectedItem();
            int firstMonth = year == todayDate.getYear() ? todayDate.getMonthValue() : 1;
            for (int monthNumber = firstMonth; monthNumber <= 12; monthNumber++) {
                monthSelect.addItem(java.time.Month.of(monthNumber));
            }
            java.time.Month selectedMonth = month[0].getYear() == year
                    && month[0].getMonthValue() >= firstMonth
                    ? month[0].getMonth() : java.time.Month.of(firstMonth);
            monthSelect.setSelectedItem(selectedMonth);
            month[0] = YearMonth.of(year, selectedMonth);
            syncingMonth[0] = false;
        };
        populateMonths.run();

        JPanel days = new JPanel(new GridLayout(0, 7, 4, 4));
        JButton previous = new JButton("<");
        JButton next = new JButton(">");
        JButton today = new JButton("TODAY");
        JButton cancel = new JButton("CANCEL");
        JButton add = new JButton("ADD DATES");

        Runnable render = new Runnable() {
            public void run() {
                days.removeAll();
                previous.setEnabled(month[0].isAfter(YearMonth.from(todayDate)));
                next.setEnabled(month[0].isBefore(YearMonth.of(2100, 12)));
                String[] weekdays = {"SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"};
                for (String weekday : weekdays) {
                    JLabel label = new JLabel(weekday, SwingConstants.CENTER);
                    label.setFont(label.getFont().deriveFont(Font.BOLD, 11f));
                    days.add(label);
                }
                int firstDay = month[0].atDay(1).getDayOfWeek().getValue() % 7;
                for (int i = 0; i < firstDay; i++) days.add(new JLabel());
                for (int day = 1; day <= month[0].lengthOfMonth(); day++) {
                    LocalDate value = month[0].atDay(day);
                    JButton button = new JButton(Integer.toString(day));
                    button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                    boolean selected = selectedDates.contains(value);
                    boolean past = value.isBefore(todayDate);
                    button.setOpaque(true);
                    button.setBackground(past
                            ? (AdminTheme.isDark() ? new Color(50, 56, 68) : new Color(220, 224, 230))
                            : selected
                            ? (AdminTheme.isDark() ? new Color(39, 93, 154) : new Color(45, 105, 170))
                            : (AdminTheme.isDark() ? new Color(21, 31, 48) : Color.WHITE));
                    button.setForeground(past
                            ? (AdminTheme.isDark() ? new Color(126, 135, 150) : new Color(137, 145, 155))
                            : selected ? Color.WHITE
                            : (AdminTheme.isDark() ? new Color(238, 244, 252) : new Color(31, 42, 58)));
                    button.setEnabled(!past);
                    button.addActionListener(e -> {
                        if (selectedDates.contains(value)) selectedDates.remove(value);
                        else selectedDates.add(value);
                        run();
                    });
                    days.add(button);
                }
                days.revalidate();
                days.repaint();
            }
        };

        previous.addActionListener(e -> {
            if (!month[0].isAfter(YearMonth.from(todayDate))) return;
            month[0] = month[0].minusMonths(1);
            syncingMonth[0] = true;
            yearSelect.setSelectedItem(month[0].getYear());
            syncingMonth[0] = false;
            populateMonths.run();
            render.run();
        });
        next.addActionListener(e -> {
            if (!month[0].isBefore(YearMonth.of(2100, 12))) return;
            month[0] = month[0].plusMonths(1);
            syncingMonth[0] = true;
            yearSelect.setSelectedItem(month[0].getYear());
            syncingMonth[0] = false;
            populateMonths.run();
            render.run();
        });
        monthSelect.addActionListener(e -> {
            if (syncingMonth[0] || yearSelect.getSelectedItem() == null
                    || monthSelect.getSelectedItem() == null) return;
            month[0] = YearMonth.of((Integer) yearSelect.getSelectedItem(),
                    (java.time.Month) monthSelect.getSelectedItem());
            render.run();
        });
        yearSelect.addActionListener(e -> {
            if (syncingMonth[0] || yearSelect.getSelectedItem() == null) return;
            int year = (Integer) yearSelect.getSelectedItem();
            int monthNumber = year == todayDate.getYear() ? todayDate.getMonthValue() : 1;
            month[0] = YearMonth.of(year, monthNumber);
            populateMonths.run();
            render.run();
        });
        today.addActionListener(e -> {
            month[0] = YearMonth.from(todayDate);
            syncingMonth[0] = true;
            yearSelect.setSelectedItem(todayDate.getYear());
            syncingMonth[0] = false;
            populateMonths.run();
            selectedDates.add(todayDate);
            render.run();
        });
        cancel.addActionListener(e -> picker.dispose());
        add.addActionListener(e -> {
            LocalDate previousSelection = customDateList.getSelectedValue();
            LinkedHashSet<TimeSlot> newDateTemplate = existing == null
                    ? customDateTimeTemplate() : new LinkedHashSet<>();
            customDateModel.clear();
            selectedDates.stream().sorted().forEach(customDateModel::addElement);
            if (existing != null) {
                syncEditDateSlots();
            } else {
                dateTimeSlots.keySet().retainAll(selectedDates);
                for (LocalDate selectedDate : selectedDates) {
                    dateTimeSlots.putIfAbsent(selectedDate, new LinkedHashSet<>(newDateTemplate));
                }
                if (customDates.isSelected()) {
                    int selectedIndex = previousSelection != null && selectedDates.contains(previousSelection)
                            ? customDateModel.indexOf(previousSelection) : 0;
                    if (!customDateModel.isEmpty()) customDateList.setSelectedIndex(selectedIndex);
                    else refreshNewCustomTimeSlots();
                }
            }
            picker.dispose();
        });

        JPanel heading = new JPanel(new BorderLayout(8, 0));
        JPanel monthYear = new JPanel(new GridLayout(1, 2, 6, 0));
        monthYear.add(monthSelect);
        monthYear.add(yearSelect);
        heading.add(previous, BorderLayout.WEST);
        heading.add(monthYear, BorderLayout.CENTER);
        heading.add(next, BorderLayout.EAST);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        actions.add(today);
        actions.add(cancel);
        actions.add(add);
        JPanel content = new JPanel(new BorderLayout(8, 8));
        content.setBorder(BorderFactory.createEmptyBorder(12, 12, 10, 12));
        content.add(heading, BorderLayout.NORTH);
        content.add(days, BorderLayout.CENTER);
        content.add(actions, BorderLayout.SOUTH);
        picker.setContentPane(content);
        AdminTheme.apply(picker);
        applyHandCursors(picker.getContentPane());
        render.run();
        picker.pack();
        Dimension datePickerSize = picker.getSize();
        WindowSizing.fit(picker, this,
                new Dimension(Math.max(420, datePickerSize.width), Math.max(420, datePickerSize.height)),
                new Dimension(420, 420));
        picker.setVisible(true);
    }

    private List<LocalDate> dateList() {
        List<LocalDate> dates = new ArrayList<>();
        for (int i = 0; i < customDateModel.size(); i++) dates.add(customDateModel.get(i));
        return dates;
    }

    private LinkedHashSet<TimeSlot> customDateTimeTemplate() {
        LocalDate selectedDate = customDateList.getSelectedValue();
        LinkedHashSet<TimeSlot> selectedSlots = selectedDate == null ? null : dateTimeSlots.get(selectedDate);
        return selectedSlots == null ? new LinkedHashSet<>(timeSlots())
                : new LinkedHashSet<>(selectedSlots);
    }

    private void refreshNewCustomTimeSlots() {
        if (existing != null || !customDates.isSelected()) return;

        LocalDate selectedDate = customDateList.getSelectedValue();
        if (selectedDate == null) {
            if (!customDateModel.isEmpty()) {
                timeSlotModel.clear();
                timeSlotList.clearSelection();
            }
            timeSlotScope.setText(customDateModel.isEmpty()
                    ? "Add custom dates, then select a date to edit its time slots."
                    : "Select a custom date to view and edit its time slots.");
            return;
        }

        timeSlotModel.clear();
        timeSlotList.clearSelection();
        LinkedHashSet<TimeSlot> slots = dateTimeSlots.computeIfAbsent(
                selectedDate, ignored -> new LinkedHashSet<>());
        List<TimeSlot> sorted = new ArrayList<>(slots);
        sorted.sort((a, b) -> a.start().compareTo(b.start()));
        for (TimeSlot slot : sorted) timeSlotModel.addElement(slot);

        String dateText = java.time.format.DateTimeFormatter
                .ofPattern("EEE, MMM d, yyyy").format(selectedDate);
        timeSlotScope.setText("Selected: " + dateText + ". Edits apply to this date only.");
    }

    private void removeSelectedDate() {
        LocalDate selected = customDateList.getSelectedValue();
        if (selected == null) return;
        dateTimeSlots.remove(selected);
        customDateModel.removeElement(selected);
        if (existing == null) refreshNewCustomTimeSlots();
        else refreshEditTimeSlots();
    }

    private void syncEditDateSlots() {
        List<LocalDate> dates = dateList();
        LinkedHashSet<TimeSlot> inherited = commonTimeSlots(dates);
        if (inherited == null) {
            inherited = new LinkedHashSet<>();
            boolean first = true;
            for (LinkedHashSet<TimeSlot> slots : dateTimeSlots.values()) {
                if (first) {
                    inherited.addAll(slots);
                    first = false;
                }
                else inherited.retainAll(slots);
            }
        }
        dateTimeSlots.keySet().retainAll(dates);
        for (LocalDate day : dates) {
            dateTimeSlots.putIfAbsent(day, new LinkedHashSet<>(inherited));
        }
        refreshEditTimeSlots();
    }

    private LinkedHashSet<TimeSlot> commonTimeSlots(List<LocalDate> dates) {
        LinkedHashSet<TimeSlot> common = null;
        for (LocalDate day : dates) {
            LinkedHashSet<TimeSlot> slots = dateTimeSlots.get(day);
            if (slots == null) continue;
            if (common == null) common = new LinkedHashSet<>(slots);
            else common.retainAll(slots);
        }
        return common;
    }

    private void refreshEditTimeSlots() {
        if (existing == null) return;
        timeSlotModel.clear();
        LocalDate selectedDate = customDateList.getSelectedValue();
        LinkedHashSet<TimeSlot> slots = selectedDate == null
                ? commonTimeSlots(dateList())
                : dateTimeSlots.getOrDefault(selectedDate, new LinkedHashSet<>());
        if (slots != null) {
            List<TimeSlot> sorted = new ArrayList<>(slots);
            sorted.sort((a, b) -> a.start().compareTo(b.start()));
            for (TimeSlot slot : sorted) timeSlotModel.addElement(slot);
        }
        if (selectedDate == null) {
            timeSlotScope.setText("Shared times are shown; changes apply to all dates.");
        } else {
            timeSlotScope.setText("Times for " + java.time.format.DateTimeFormatter
                    .ofPattern("EEE, MMM d, yyyy").format(selectedDate) + " only.");
        }
    }

    private void removeTimeSlot() {
        TimeSlot selected = timeSlotList.getSelectedValue();
        if (selected == null) return;
        if (existing == null) {
            if (customDates.isSelected()) {
                LocalDate selectedDate = customDateList.getSelectedValue();
                if (selectedDate == null) return;
                LinkedHashSet<TimeSlot> slots = dateTimeSlots.get(selectedDate);
                if (slots != null) slots.remove(selected);
                refreshNewCustomTimeSlots();
            } else if (dateRange.isSelected()) {
                LocalDate selectedDate = rangeDateList.getSelectedValue();
                List<LocalDate> targetDates = selectedDate == null
                        ? rangeDates() : List.of(selectedDate);
                for (LocalDate day : targetDates) {
                    LinkedHashSet<TimeSlot> slots = rangeDateTimeSlots.get(day);
                    if (slots != null) slots.remove(selected);
                }
                refreshNewRangeTimeSlots();
            } else {
                timeSlotModel.removeElement(selected);
            }
            return;
        }
        LocalDate selectedDate = customDateList.getSelectedValue();
        if (selectedDate == null) {
            for (LinkedHashSet<TimeSlot> slots : dateTimeSlots.values()) slots.remove(selected);
        } else {
            LinkedHashSet<TimeSlot> slots = dateTimeSlots.get(selectedDate);
            if (slots != null) slots.remove(selected);
        }
        refreshEditTimeSlots();
    }

    private JPanel timeSlotPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 0));
        timeSlotList.setVisibleRowCount(3);
        timeSlotList.setFixedCellHeight(42);
        timeSlotList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        timeSlotList.setToolTipText("Select a time-slot card, then choose REMOVE to delete it.");
        timeSlotList.setBackground(AdminTheme.isDark()
                ? new Color(9, 15, 29) : new Color(244, 247, 251));
        timeSlotList.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent event) {
                int index = timeSlotList.locationToIndex(event.getPoint());
                if (index < 0) {
                    timeSlotList.clearSelection();
                    return;
                }
                Rectangle cell = timeSlotList.getCellBounds(index, index);
                Rectangle card = cell == null ? null
                        : new Rectangle(cell.x + 4, cell.y + 3,
                        Math.max(0, cell.width - 8), Math.max(0, cell.height - 6));
                if (card == null || !card.contains(event.getPoint())) {
                    timeSlotList.clearSelection();
                }
            }
        });
        timeSlotList.setCellRenderer((list, value, index, selected, focused) -> {
            TimeSlot slot = (TimeSlot) value;
            boolean dark = AdminTheme.isDark();
            Color accent = dark ? new Color(39, 93, 154) : new Color(45, 105, 170);
            Color cardBackground = selected ? accent
                    : dark ? new Color(21, 31, 48) : Color.WHITE;
            Color textColor = selected || !dark ? new Color(31, 42, 58)
                    : new Color(238, 244, 252);
            if (selected) textColor = Color.WHITE;
            Color badgeColor = selected ? Color.WHITE
                    : dark ? new Color(137, 190, 255) : accent;

            JPanel card = new JPanel(new BorderLayout(10, 0));
            card.setOpaque(true);
            card.setBackground(cardBackground);
            Color outline = selected ? accent
                    : dark ? new Color(67, 87, 112) : new Color(195, 205, 218);
            card.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createEmptyBorder(3, 4, 3, 4),
                    BorderFactory.createCompoundBorder(
                            BorderFactory.createLineBorder(outline, selected ? 2 : 1, true),
                            BorderFactory.createEmptyBorder(4, 10, 4, 10))));

            JLabel badge = new JLabel("TIME SLOT");
            badge.setFont(badge.getFont().deriveFont(Font.BOLD, 9f));
            badge.setForeground(badgeColor);
            JLabel times = new JLabel(slot.toString());
            times.setFont(times.getFont().deriveFont(Font.BOLD, 13f));
            times.setForeground(textColor);
            card.add(badge, BorderLayout.WEST);
            card.add(times, BorderLayout.CENTER);
            return card;
        });
        JScrollPane scroll = new JScrollPane(timeSlotList);
        scroll.setPreferredSize(new Dimension(300, 136));
        scroll.getViewport().addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent event) {
                timeSlotList.clearSelection();
            }
        });
        panel.add(timeSlotScope, BorderLayout.NORTH);
        panel.add(scroll, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        JButton add = new JButton("ADD TIME");
        JButton remove = new JButton("REMOVE");
        add.addActionListener(e -> addTimeSlot());
        remove.addActionListener(e -> removeTimeSlot());
        actions.add(add);
        actions.add(remove);
        if (existing != null) {
            JButton allDates = new JButton("CLEAR DATE SELECTION");
            allDates.setToolTipText("Clear the selected date so time changes apply to all dates.");
            allDates.addActionListener(e -> customDateList.clearSelection());
            actions.add(allDates);
        } else {
            rangeApplyToAllButton.setToolTipText("Clear the selected date so time changes apply to the whole range.");
            rangeApplyToAllButton.addActionListener(e -> rangeDateList.clearSelection());
            rangeApplyToAllButton.setVisible(dateRange.isSelected());
            actions.add(rangeApplyToAllButton);
        }
        panel.add(actions, BorderLayout.SOUTH);
        return panel;
    }

    private void addTimeSlot() {
        JDialog picker = new JDialog(this, "Add time slot", true);
        LocalTime currentPeriod = LocalTime.now();
        ClockTimeField start = new ClockTimeField(withPeriod(LocalTime.of(13, 30), currentPeriod), null);
        ClockTimeField end = new ClockTimeField(withPeriod(LocalTime.of(15, 30), currentPeriod), null);
        start.setOnChange(() -> end.setTime(withPeriod(end.getTime(), start.getTime())));
        JPanel fields = new JPanel(new GridLayout(1, 2, 10, 0));
        fields.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        fields.add(labeledControl("START TIME", start));
        fields.add(labeledControl("END TIME", end));
        picker.setLayout(new BorderLayout());
        picker.add(fields, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton cancel = new JButton("CANCEL");
        JButton add = new JButton("ADD");
        cancel.addActionListener(e -> picker.dispose());
        add.addActionListener(e -> {
            LocalTime startValue = start.getTime();
            LocalTime endValue = end.getTime();
            if (startValue.equals(endValue)) {
                JOptionPane.showMessageDialog(picker, "Start and end time must be different.");
                return;
            }
            TimeSlot slot = new TimeSlot(startValue, endValue);
            if (existing == null) {
                if (customDates.isSelected()) {
                    LocalDate selectedDate = customDateList.getSelectedValue();
                    if (selectedDate == null) {
                        showError("Select a custom date before adding a time slot.");
                        return;
                    }
                    boolean added = dateTimeSlots.computeIfAbsent(
                            selectedDate, ignored -> new LinkedHashSet<>()).add(slot);
                    refreshNewCustomTimeSlots();
                    if (!added) showError("That time already exists for the selected date.");
                } else if (dateRange.isSelected()) {
                    LocalDate selectedDate = rangeDateList.getSelectedValue();
                    List<LocalDate> targetDates = selectedDate == null
                            ? rangeDates() : List.of(selectedDate);
                    if (targetDates.isEmpty()) {
                        showError("Choose a valid date range before adding a time.");
                        return;
                    }
                    boolean added = false;
                    for (LocalDate targetDate : targetDates) {
                        added |= rangeDateTimeSlots.computeIfAbsent(
                                targetDate, ignored -> new LinkedHashSet<>()).add(slot);
                    }
                    refreshNewRangeTimeSlots();
                    if (!added) showError("That time already exists for the selected date scope.");
                } else if (!timeSlotModel.contains(slot)) {
                    timeSlotModel.addElement(slot);
                }
            } else {
                List<LocalDate> targetDates = customDateList.getSelectedValue() == null
                        ? dateList() : List.of(customDateList.getSelectedValue());
                if (targetDates.isEmpty()) {
                    showError("Add at least one showing date before adding a time.");
                    return;
                }
                boolean added = false;
                for (LocalDate targetDate : targetDates) {
                    added |= dateTimeSlots.computeIfAbsent(targetDate,
                            ignored -> new LinkedHashSet<>()).add(slot);
                }
                refreshEditTimeSlots();
                if (!added) showError("That time already exists for the selected date scope.");
            }
            picker.dispose();
        });
        actions.add(cancel);
        actions.add(add);
        picker.add(actions, BorderLayout.SOUTH);
        picker.pack();
        Dimension timePickerSize = picker.getSize();
        WindowSizing.fit(picker, this,
                new Dimension(Math.max(460, timePickerSize.width), Math.max(180, timePickerSize.height)),
                new Dimension(460, 180));
        applyHandCursors(picker.getContentPane());
        picker.setVisible(true);
    }

    private JPanel posterPanel() {
        posterPreview.setPreferredSize(new Dimension(POSTER_PREVIEW_WIDTH, POSTER_PREVIEW_HEIGHT));
        posterPreview.setBorder(BorderFactory.createLineBorder(new Color(90, 110, 140)));
        posterPreview.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                openPosterZoom();
            }
        });
        JButton choose = new JButton("CHOOSE POSTER");
        choose.setToolTipText("Choose an image and preview it before saving.");
        choose.addActionListener(e -> choosePoster());
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBorder(BorderFactory.createEmptyBorder(18, 12, 12, 12));
        panel.setPreferredSize(new Dimension(290, 410));
        choose.setAlignmentX(Component.CENTER_ALIGNMENT);
        posterPreview.setAlignmentX(Component.CENTER_ALIGNMENT);
        posterName.setAlignmentX(Component.CENTER_ALIGNMENT);
        panel.add(choose);
        panel.add(Box.createVerticalStrut(12));
        panel.add(posterPreview);
        panel.add(Box.createVerticalStrut(8));
        panel.add(posterName);
        updatePosterPreviewHelp();
        return panel;
    }

    private void updatePosterPreviewHelp() {
        boolean available = posterPreview.getIcon() != null;
        posterPreview.setCursor(available ? zoomCursor()
                : Cursor.getPredefinedCursor(Cursor.DEFAULT_CURSOR));
        posterPreview.setToolTipText(available ? "Zoom" : "Choose a poster to preview it.");
    }

    private void openPosterZoom() {
        if (posterPreview.getIcon() == null) return;
        new PosterZoomDialog(this, posterFile,
                existing == null ? null : existing.coverPath()).setVisible(true);
    }

    private static Cursor zoomCursor() {
        try {
            Toolkit toolkit = Toolkit.getDefaultToolkit();
            Dimension size = toolkit.getBestCursorSize(32, 32);
            if (size.width == 0 || size.height == 0) return Cursor.getPredefinedCursor(Cursor.HAND_CURSOR);
            BufferedImage image = new BufferedImage(size.width, size.height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = image.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int lens = Math.min(size.width, size.height) - 14;
            g.setColor(Color.BLACK);
            g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawOval(2, 2, lens, lens);
            g.drawLine(lens, lens, size.width - 2, size.height - 2);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.drawOval(2, 2, lens, lens);
            g.drawLine(lens, lens, size.width - 2, size.height - 2);
            g.dispose();
            return toolkit.createCustomCursor(image, new Point(9, 9), "poster zoom");
        } catch (HeadlessException | IndexOutOfBoundsException e) {
            return Cursor.getPredefinedCursor(Cursor.HAND_CURSOR);
        }
    }

    private JPanel labeledControl(String label, Component input) {
        JPanel panel = new JPanel(new BorderLayout(0, 4));
        panel.add(new JLabel(label), BorderLayout.NORTH);
        panel.add(input, BorderLayout.CENTER);
        return panel;
    }

    private void addField(JPanel panel, GridBagConstraints c, int row, String label, Component input) {
        c.gridy = row;
        c.gridx = 0;
        c.weightx = 0;
        panel.add(new JLabel(label), c);
        c.gridx = 1;
        c.weightx = 1;
        panel.add(input, c);
    }

    private void updateDuration() {
        LocalTime start = startTime.getTime();
        LocalTime end = endTime.getTime();
        if (start.equals(end)) {
            duration.setText("End time must differ from start time.");
            return;
        }
        Duration length = Duration.between(start, end);
        if (length.isNegative()) length = length.plusDays(1);
        long minutes = length.toMinutes();
        String nextDay = end.isBefore(start) ? " · ends next day" : "";
        duration.setText("Showing duration: " + minutes / 60 + "h " + minutes % 60 + "m" + nextDay);
    }

    private void startTimeChanged() {
        endTime.setTime(withPeriod(endTime.getTime(), startTime.getTime()));
        updateDuration();
    }

    private static LocalTime withPeriod(LocalTime time, LocalTime reference) {
        int hour = time.getHour() % 12 + (reference.getHour() >= 12 ? 12 : 0);
        return LocalTime.of(hour, time.getMinute());
    }

    private void loadExisting() {
        if (existing == null) {
            room.setText("Cinema 1");
            posterPreview.setToolTipText("The selected poster will appear here.");
            return;
        }
        title.setText(existing.title());
        date.setDate(existing.date());
        startTime.setTime(existing.time());
        endTime.setTime(existing.endAt().toLocalTime());
        room.setText(existing.room());
        description.setText(existing.description() == null ? "" : existing.description());
        dateTimeSlots.clear();
        for (MovieShowing showing : groupShowings) {
            dateTimeSlots.computeIfAbsent(showing.date(), ignored -> new LinkedHashSet<>())
                    .add(new TimeSlot(showing.time(), showing.endAt().toLocalTime()));
        }
        customDateModel.clear();
        dateTimeSlots.keySet().stream().sorted().forEach(customDateModel::addElement);
        refreshEditTimeSlots();
        posterName.setText(existing.coverPath() == null
                ? "No existing poster" : compactPosterName(existing.coverPath()));
        posterName.setToolTipText(existing.coverPath());
        try {
            ImageIcon icon = MoviePosterStorage.load(existing.coverPath(),
                    POSTER_PREVIEW_WIDTH, POSTER_PREVIEW_HEIGHT);
            if (icon == null) posterPreview.setText(existing.coverPath() == null ? "NO POSTER" : "POSTER UNAVAILABLE");
            else {
                posterPreview.setText("");
                posterPreview.setIcon(icon);
            }
        } catch (IOException e) {
            posterPreview.setText("POSTER ERROR");
            posterPreview.setToolTipText(e.getMessage());
        }
        updatePosterPreviewHelp();
    }

    private void choosePoster() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("Image files (PNG, JPG, GIF, BMP)",
                "png", "jpg", "jpeg", "gif", "bmp"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File selected = chooser.getSelectedFile();
        try {
            ImageIcon preview = MoviePosterStorage.preview(selected,
                    POSTER_PREVIEW_WIDTH, POSTER_PREVIEW_HEIGHT);
            posterFile = selected;
            posterName.setText(compactPosterName(selected.getName()));
            posterName.setToolTipText(selected.getAbsolutePath());
            posterPreview.setText("");
            posterPreview.setIcon(preview);
            updatePosterPreviewHelp();
            status.setText("Poster preview ready.");
        } catch (java.io.IOException e) {
            showError(e.getMessage());
        }
    }

    private static String compactPosterName(String fileName) {
        if (fileName == null || fileName.length() <= POSTER_NAME_LIMIT) return fileName;
        return fileName.substring(0, POSTER_NAME_LIMIT - 3) + "...";
    }

    private void changeTheme(boolean dark) {
        AdminTheme.setDark(dark);
        updateThemeText();
        AdminTheme.apply(this);
        if (getOwner() instanceof AdminManagementDialog admin) admin.setDarkMode(dark);
    }

    private void updateThemeText() {
        themeToggle.setText(AdminTheme.isDark() ? "DARK MODE" : "LIGHT MODE");
    }

    private List<LocalDate> bulkDates() {
        LinkedHashSet<LocalDate> dates = new LinkedHashSet<>();
        if (oneDate.isSelected()) {
            dates.add(date.getDate());
        } else if (dateRange.isSelected()) {
            LocalDate start = rangeStart.getDate();
            LocalDate end = rangeEnd.getDate();
            if (end.isBefore(start)) {
                showError("Date range end must be on or after the start date.");
                return new ArrayList<>();
            }
            long days = ChronoUnit.DAYS.between(start, end);
            for (long offset = 0; offset <= days; offset++) dates.add(start.plusDays(offset));
        } else {
            for (int i = 0; i < customDateModel.size(); i++) {
                dates.add(customDateModel.get(i));
            }
        }
        return new ArrayList<>(dates);
    }

    private List<TimeSlot> timeSlots() {
        LinkedHashSet<TimeSlot> slots = new LinkedHashSet<>();
        for (int i = 0; i < timeSlotModel.size(); i++) {
            TimeSlot slot = timeSlotModel.get(i);
            if (slot.start().equals(slot.end())) continue;
            slots.add(slot);
        }
        return new ArrayList<>(slots);
    }

    private void saveMovie() {
        String movieTitle = title.getText().trim();
        String movieRoom = room.getText().trim();
        String movieDescription = description.getText().trim();
        if (movieTitle.isEmpty() || movieTitle.length() > 200) {
            showError("Enter a movie title (up to 200 characters).");
            return;
        }
        if (movieRoom.isEmpty() || movieRoom.length() > 80) {
            showError("Enter a cinema or room name (up to 80 characters).");
            return;
        }

        List<LocalDate> dates = existing == null ? bulkDates() : new ArrayList<>();
        if (existing != null) {
            for (int i = 0; i < customDateModel.size(); i++) dates.add(customDateModel.get(i));
        }
        if (dates.isEmpty()) {
            showError("Choose at least one showing date.");
            return;
        }

        boolean perDateSlots = existing == null
                && (customDates.isSelected() || dateRange.isSelected());
        List<TimeSlot> allDateSlots = existing == null && !perDateSlots
                ? timeSlots() : List.of();
        if (existing == null && !perDateSlots && allDateSlots.isEmpty()) {
            showError("Choose at least one time slot.");
            return;
        }
        Map<LocalDate, List<TimeSlot>> scheduleByDate = new LinkedHashMap<>();
        for (LocalDate day : dates) {
            LinkedHashSet<TimeSlot> daySlots;
            if (existing != null || customDates.isSelected()) {
                daySlots = dateTimeSlots.getOrDefault(day, new LinkedHashSet<>());
            } else if (dateRange.isSelected()) {
                daySlots = rangeDateTimeSlots.getOrDefault(day, new LinkedHashSet<>());
            } else {
                daySlots = new LinkedHashSet<>(allDateSlots);
            }
            if (daySlots.isEmpty()) {
                handleMissingTime(day);
                return;
            }
            scheduleByDate.put(day, new ArrayList<>(daySlots));
        }

        List<ScheduledShowing> schedule;
        try {
            schedule = buildSchedule(scheduleByDate);
        } catch (IllegalArgumentException e) {
            showError(e.getMessage());
            return;
        }
        LocalDate today = LocalDate.now();
        for (ScheduledShowing planned : schedule) {
            if (planned.date().isBefore(today)
                    && (existing == null || findMatch(planned) == null)) {
                showError("New showing dates cannot be earlier than today.");
                return;
            }
        }

        File selectedPoster = posterFile;
        save.setEnabled(false);
        status.setText("Saving movie schedule...");
        new SwingWorker<Void, Void>() {
            protected Void doInBackground() throws Exception {
                List<Long> replacedIds = new ArrayList<>();
                Map<Long, Boolean> activeShowings = new HashMap<>();
                Map<Long, Boolean> showingsWithHistory = new HashMap<>();
                if (existing != null) {
                    for (MovieShowing oldShowing : groupShowings) {
                        replacedIds.add(oldShowing.id());
                        boolean hasActiveBookings = MovieRepository.hasActiveBookings(oldShowing.id());
                        boolean hasHistory = MovieRepository.hasBookingHistory(oldShowing.id());
                        activeShowings.put(oldShowing.id(), hasActiveBookings);
                        showingsWithHistory.put(oldShowing.id(), hasHistory);
                        if (hasActiveBookings && (!containsSchedule(schedule, oldShowing)
                                || !oldShowing.room().equalsIgnoreCase(movieRoom))) {
                            throw new BookedShowingException(oldShowing);
                        }
                    }
                }

                for (ScheduledShowing showing : schedule) {
                    String conflict = MovieRepository.findConflict(movieRoom, showing.date(),
                            showing.slot().start(), showing.endAt(), replacedIds);
                    if (conflict != null) {
                        throw new IllegalArgumentException("Cinema room is already in use on "
                                + showing.date() + " at " + conflict + ".");
                    }
                }

                String coverPath = existing == null ? null : existing.coverPath();
                if (selectedPoster != null) coverPath = MoviePosterStorage.store(selectedPoster);

                if (existing != null) {
                    for (MovieShowing oldShowing : groupShowings) {
                        boolean remainsScheduled = containsSchedule(schedule, oldShowing);
                        boolean roomChanged = !oldShowing.room().equalsIgnoreCase(movieRoom);
                        if (!remainsScheduled || roomChanged) {
                            if (Boolean.TRUE.equals(showingsWithHistory.get(oldShowing.id()))) {
                                MovieRepository.archive(oldShowing.id());
                            } else {
                                MovieRepository.deleteIfUnbooked(oldShowing.id());
                            }
                        }
                    }
                }
                for (ScheduledShowing planned : schedule) {
                    MovieShowing match = findMatch(planned);
                    if (match != null && Boolean.TRUE.equals(showingsWithHistory.get(match.id()))
                            && !match.room().equalsIgnoreCase(movieRoom)) {
                        match = null;
                    }
                    if (match != null && Boolean.TRUE.equals(activeShowings.get(match.id()))) continue;
                    if (match != null && Boolean.TRUE.equals(showingsWithHistory.get(match.id()))) continue;
                    MovieRepository.save(new MovieShowing(match == null ? 0 : match.id(),
                            movieTitle, movieDescription.isEmpty() ? null : movieDescription,
                            planned.date(), planned.slot().start(), planned.endAt(),
                            movieRoom, coverPath, false));
                }
                return null;
            }

            protected void done() {
                save.setEnabled(true);
                try {
                    get();
                    onSaved.run();
                    dispose();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    showError("Saving the movie was interrupted.");
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof BookedShowingException booked) {
                        showBookedShowingPrompt(booked.showing);
                        return;
                    }
                    String message = cause == null ? e.getMessage() : cause.getMessage();
                    showError("Could not save the movie schedule: "
                            + (message == null ? "check the database connection." : message));
                }
            }
        }.execute();
    }

    private List<ScheduledShowing> buildSchedule(Map<LocalDate, List<TimeSlot>> scheduleByDate) {
        List<ScheduledShowing> schedule = new ArrayList<>();
        for (Map.Entry<LocalDate, List<TimeSlot>> entry : scheduleByDate.entrySet()) {
            for (TimeSlot slot : entry.getValue()) {
                if (slot.start().equals(slot.end())) {
                    throw new IllegalArgumentException("Start and end time must be different.");
                }
                LocalDateTime startAt = LocalDateTime.of(entry.getKey(), slot.start());
                LocalDateTime endAt = LocalDateTime.of(entry.getKey(), slot.end());
                if (!endAt.isAfter(startAt)) endAt = endAt.plusDays(1);
                schedule.add(new ScheduledShowing(entry.getKey(), slot, endAt));
            }
        }

        for (int i = 0; i < schedule.size(); i++) {
            ScheduledShowing first = schedule.get(i);
            for (int j = i + 1; j < schedule.size(); j++) {
                ScheduledShowing second = schedule.get(j);
                if (first.startAt().isBefore(second.endAt())
                        && second.startAt().isBefore(first.endAt())) {
                    throw new IllegalArgumentException("Showings overlap: " + first.slot()
                            + " on " + first.date() + " conflicts with " + second.slot()
                            + " on " + second.date() + ".");
                }
            }
        }
        return schedule;
    }

    private boolean containsSchedule(List<ScheduledShowing> schedule, MovieShowing showing) {
        for (ScheduledShowing planned : schedule) {
            if (planned.date().equals(showing.date())
                    && planned.slot().start().equals(showing.time())
                    && planned.endAt().equals(showing.endAt())) return true;
        }
        return false;
    }

    private MovieShowing findMatch(ScheduledShowing planned) {
        if (existing == null) return null;
        for (MovieShowing showing : groupShowings) {
            if (planned.date().equals(showing.date())
                    && planned.slot().start().equals(showing.time())
                    && planned.endAt().equals(showing.endAt())) return showing;
        }
        return null;
    }

    private void showError(String message) {
        status.setForeground(new Color(220, 100, 100));
        status.setText(message == null ? "Could not complete the request." :
                message.length() > 120 ? message.substring(0, 117) + "..." : message);
    }

    private void handleMissingTime(LocalDate day) {
        if (existing == null || groupShowings.stream().noneMatch(showing -> showing.date().equals(day))) {
            showMissingTimeNotification(day);
            return;
        }

        save.setEnabled(false);
        status.setText("Checking bookings for " + day + "...");
        new SwingWorker<MovieShowing, Void>() {
            protected MovieShowing doInBackground() throws Exception {
                for (MovieShowing showing : groupShowings) {
                    if (showing.date().equals(day) && MovieRepository.hasActiveBookings(showing.id())) {
                        return showing;
                    }
                }
                return null;
            }

            protected void done() {
                save.setEnabled(true);
                try {
                    MovieShowing booked = get();
                    if (booked == null) showMissingTimeNotification(day);
                    else showBookedShowingPrompt(booked);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    showError("Checking bookings was interrupted.");
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    showError("Could not check bookings: "
                            + (cause == null || cause.getMessage() == null
                            ? "check the database connection." : cause.getMessage()));
                }
            }
        }.execute();
    }

    private void showMissingTimeNotification(LocalDate day) {
        String dateText = java.time.format.DateTimeFormatter
                .ofPattern("MMMM d, yyyy").format(day);
        JOptionPane.showMessageDialog(this,
                notificationPanel("TIME SLOT REQUIRED",
                        "Choose at least one time for " + dateText
                                + ", or remove that date from the schedule."),
                "Schedule needs a time", JOptionPane.WARNING_MESSAGE);
    }

    private void showBookedShowingPrompt(MovieShowing showing) {
        String dateText = java.time.format.DateTimeFormatter
                .ofPattern("MMMM d, yyyy").format(showing.date());
        String timeText = java.time.format.DateTimeFormatter
                .ofPattern("h:mm a").format(showing.time());
        int answer = JOptionPane.showConfirmDialog(this,
                notificationPanel("SHOWING ALREADY BOOKED",
                        "This showing on " + dateText + " at " + timeText
                                + " cannot be edited or removed because it has bookings.\n\n"
                                + "Would you like to open Manage Bookings for this showing?"),
                "Showing has bookings", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer == JOptionPane.YES_OPTION) {
            dispose();
            onViewBookings.accept(showing);
        }
    }

    private JPanel notificationPanel(String heading, String message) {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        JLabel title = new JLabel(heading);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 16f));
        JTextArea detail = new JTextArea(message, 4, 42);
        detail.setEditable(false);
        detail.setFocusable(false);
        detail.setLineWrap(true);
        detail.setWrapStyleWord(true);
        detail.setOpaque(false);
        detail.setBorder(null);
        panel.add(title, BorderLayout.NORTH);
        panel.add(detail, BorderLayout.CENTER);
        panel.setPreferredSize(new Dimension(410, 112));
        return panel;
    }

    private record TimeSlot(LocalTime start, LocalTime end) {
        public String toString() {
            java.time.format.DateTimeFormatter time =
                    java.time.format.DateTimeFormatter.ofPattern("h:mm a");
            return time.format(start) + " - " + time.format(end);
        }
    }

    private record ScheduledShowing(LocalDate date, TimeSlot slot, LocalDateTime endAt) {
        private LocalDateTime startAt() {
            return LocalDateTime.of(date, slot.start());
        }
    }

    private static final class BookedShowingException extends Exception {
        private final MovieShowing showing;

        private BookedShowingException(MovieShowing showing) {
            this.showing = showing;
        }
    }
}
