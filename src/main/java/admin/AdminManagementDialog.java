import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutionException;

final class AdminManagementDialog extends JDialog {
    private final Runnable onMoviesChanged;
    private final Runnable onPricesChanged;
    private final List<MovieShowing> showings = new ArrayList<>();
    private final DefaultTableModel movieModel = new DefaultTableModel(
            new String[]{"Status", "Cinema Room", "Movie Title", "Date", "Start - End", "Showing ID"}, 0) {
        public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable movieTable = new JTable(movieModel);
    private final JTabbedPane tabs = new JTabbedPane();
    private final JLabel headerTitle = new JLabel("ADMIN MANAGEMENT");
    private final JLabel movieStatus = new JLabel("Loading movie schedules...");
    private final SeatPriceEditor priceEditor;
    private final BookingManagementPanel bookingPanel;
    private final StatisticsPanel statisticsPanel;
    private final JToggleButton onShowFilter = new JToggleButton("ON SHOW");
    private final JToggleButton endedFilter = new JToggleButton("ENDED");
    private final JToggleButton allFilter = new JToggleButton("ALL SHOWINGS");
    private final List<MovieShowing> visibleShowings = new ArrayList<>();
    private final JToggleButton themeToggle = new JToggleButton();
    private final int defaultTooltipInitialDelay = ToolTipManager.sharedInstance().getInitialDelay();
    private final int defaultTooltipReshowDelay = ToolTipManager.sharedInstance().getReshowDelay();

    AdminManagementDialog(Frame owner, Runnable onMoviesChanged, Runnable onPricesChanged,
                          MySqlBookingRepository bookingRepository, Runnable onBookingsChanged) {
        super(owner, "Admin Management", true);
        this.onMoviesChanged = onMoviesChanged;
        this.onPricesChanged = onPricesChanged;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        WindowSizing.fit(this, owner, new Dimension(1120, 780), new Dimension(900, 680));

        tabs.addTab("MOVIES", moviesPanel());
        tabs.setTabComponentAt(0, tabLabel("MOVIES"));
        priceEditor = new SeatPriceEditor(onPricesChanged);
        tabs.addTab("SEAT PRICES", priceEditor);
        tabs.setTabComponentAt(1, tabLabel("SEAT PRICES"));
        statisticsPanel = new StatisticsPanel(bookingRepository);
        bookingPanel = new BookingManagementPanel(this, bookingRepository, () -> {
            onBookingsChanged.run();
            if (statisticsPanel != null) statisticsPanel.reload();
        });
        tabs.addTab("MANAGE BOOKINGS", bookingPanel);
        tabs.setTabComponentAt(2, tabLabel("MANAGE BOOKINGS"));
        tabs.addTab("STATISTICS", statisticsPanel);
        JButton statisticsTab = tabLabel("STATISTICS");
        statisticsTab.setToolTipText("<html><b>Statistics formulas</b><br>"
                + "Net sales = gross ticket sales - refunds.<br>"
                + "Occupancy = active tickets / available seats.<br>"
                + "Cash variance = counted cash - expected closing cash.</html>");
        tabs.setTabComponentAt(3, statisticsTab);
        tabs.addChangeListener(e -> {
            styleTabLabels();
            boolean statisticsSelected = tabs.getSelectedComponent() == statisticsPanel;
            setStatisticsTooltipSpeed(statisticsSelected);
            if (statisticsSelected) statisticsPanel.reload();
        });
        JPanel header = new JPanel(new BorderLayout());
        header.add(headerTitle, BorderLayout.WEST);
        themeToggle.addActionListener(e -> setDarkMode(themeToggle.isSelected()));
        header.add(themeToggle, BorderLayout.EAST);
        header.setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 14));
        add(header, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);

        Btn close = new Btn("CLOSE", new Color(90, 90, 120));
        close.addActionListener(e -> dispose());
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 10));
        footer.add(close);
        add(footer, BorderLayout.SOUTH);
        addWindowListener(new java.awt.event.WindowAdapter() {
            public void windowClosed(java.awt.event.WindowEvent e) {
                priceEditor.stop();
                setStatisticsTooltipSpeed(false);
            }
        });
        setDarkMode(AdminTheme.isDark());
        reloadMovies();
    }

    void setDarkMode(boolean dark) {
        AdminTheme.setDark(dark);
        themeToggle.setSelected(dark);
        themeToggle.setText(dark ? "DARK MODE" : "LIGHT MODE");
        AdminTheme.apply(this);
        styleTabLabels();
        statisticsPanel.applyTheme();
    }

    private JButton tabLabel(String text) {
        JButton button = new JButton(text);
        button.setFocusable(false);
        button.addActionListener(event -> {
            int index = tabs.indexOfTabComponent(button);
            if (index >= 0) tabs.setSelectedIndex(index);
        });
        return button;
    }

    private void setStatisticsTooltipSpeed(boolean instant) {
        ToolTipManager manager = ToolTipManager.sharedInstance();
        manager.setInitialDelay(instant ? 0 : defaultTooltipInitialDelay);
        manager.setReshowDelay(instant ? 0 : defaultTooltipReshowDelay);
    }

    private void styleTabLabels() {
        boolean dark = AdminTheme.isDark();
        headerTitle.setForeground(dark ? new Color(111, 190, 255) : new Color(38, 91, 145));
        headerTitle.setFont(headerTitle.getFont().deriveFont(Font.BOLD, 13f));
        for (int i = 0; i < tabs.getTabCount(); i++) {
            Component component = tabs.getTabComponentAt(i);
            if (!(component instanceof JButton button)) continue;
            boolean selected = i == tabs.getSelectedIndex();
            button.setForeground(selected || dark ? Color.WHITE : unselectedTabText(i));
            button.setBackground(tabColor(i, selected, dark));
            button.setFont(button.getFont().deriveFont(Font.BOLD, 14f));
            button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            button.setContentAreaFilled(true);
            button.setOpaque(true);
            button.setBorderPainted(false);
            button.setFocusPainted(false);
            button.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
        }
    }

    private static Color tabColor(int index, boolean selected, boolean dark) {
        return switch (index) {
            case 0 -> selected ? new Color(43, 119, 190)
                    : dark ? new Color(27, 55, 80) : new Color(228, 241, 253);
            case 1 -> selected ? new Color(39, 137, 99)
                    : dark ? new Color(25, 62, 49) : new Color(226, 244, 235);
            case 2 -> selected ? new Color(126, 84, 177)
                    : dark ? new Color(54, 39, 76) : new Color(239, 231, 249);
            default -> selected ? new Color(45, 137, 153)
                    : dark ? new Color(28, 62, 69) : new Color(226, 243, 244);
        };
    }

    private static Color unselectedTabText(int index) {
        return switch (index) {
            case 0 -> new Color(32, 77, 116);
            case 1 -> new Color(32, 92, 63);
            case 2 -> new Color(83, 54, 119);
            default -> new Color(29, 86, 93);
        };
    }

    private JPanel moviesPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(18, 18, 18, 18));
        JPanel movieTop = new JPanel(new BorderLayout(10, 0));
        movieTop.add(new JLabel("Click a column header to sort. Double-click a schedule to edit it."),
                BorderLayout.WEST);
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        for (JToggleButton filter : new JToggleButton[]{allFilter, onShowFilter, endedFilter}) {
            filter.setFocusable(false);
            filters.add(filter);
        }
        allFilter.setSelected(false);
        onShowFilter.setSelected(true);
        allFilter.addActionListener(e -> selectMovieFilter(allFilter));
        onShowFilter.addActionListener(e -> selectMovieFilter(onShowFilter));
        endedFilter.addActionListener(e -> selectMovieFilter(endedFilter));
        movieTop.add(filters, BorderLayout.EAST);
        panel.add(movieTop, BorderLayout.NORTH);
        movieTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        movieTable.setFillsViewportHeight(true);
        movieTable.removeColumn(movieTable.getColumnModel().getColumn(5));
        TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(movieModel);
        sorter.setComparator(3, (first, second) ->
                ((DateRangeValue) first).compareTo((DateRangeValue) second));
        sorter.setComparator(4, (first, second) ->
                ((TimeRangeValue) first).compareTo((TimeRangeValue) second));
        movieTable.setRowSorter(sorter);
        movieTable.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent event) {
                int row = movieTable.rowAtPoint(event.getPoint());
                if (event.getClickCount() == 2 && row >= 0) {
                    movieTable.setRowSelectionInterval(row, row);
                    editMovie(selectedMovie());
                }
            }
        });
        JScrollPane scroll = new JScrollPane(movieTable);
        panel.add(scroll, BorderLayout.CENTER);

        Btn add = new Btn("ADD MOVIE", new Color(40, 145, 95));
        Btn edit = new Btn("EDIT SELECTED", new Color(60, 110, 190));
        Btn remove = new Btn("REMOVE SELECTED", new Color(180, 65, 75));
        Btn refresh = new Btn("REFRESH", new Color(90, 90, 120));
        add.addActionListener(e -> addMovie());
        edit.addActionListener(e -> editMovie(selectedMovie()));
        remove.addActionListener(e -> removeMovie());
        refresh.addActionListener(e -> reloadMovies());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.add(add);
        actions.add(edit);
        actions.add(remove);
        actions.add(refresh);
        JPanel bottom = new JPanel(new BorderLayout(0, 8));
        bottom.add(actions, BorderLayout.NORTH);
        bottom.add(movieStatus, BorderLayout.SOUTH);
        panel.add(bottom, BorderLayout.SOUTH);
        return panel;
    }

    private MovieShowing selectedMovie() {
        int row = movieTable.getSelectedRow();
        if (row < 0) return null;
        int modelRow = movieTable.convertRowIndexToModel(row);
        Object idValue = movieModel.getValueAt(modelRow, 5);
        if (!(idValue instanceof Long) && !(idValue instanceof Integer)) return null;
        long id = ((Number) idValue).longValue();
        for (MovieShowing movie : showings) {
            if (movie.id() == id) return movie;
        }
        return null;
    }

    private void selectMovieFilter(JToggleButton selected) {
        allFilter.setSelected(selected == allFilter);
        onShowFilter.setSelected(selected == onShowFilter);
        endedFilter.setSelected(selected == endedFilter);
        renderMovieList();
    }

    private void editMovie(MovieShowing movie) {
        if (movie == null) {
            movieStatus.setText("Select a movie schedule first.");
            return;
        }
        if (movie.archived()) {
            movieStatus.setText("Archived showings are kept unchanged for booking history.");
            return;
        }
        if (movie.endAt() != null && !movie.endAt().isAfter(LocalDateTime.now())) {
            int answer = JOptionPane.showConfirmDialog(this,
                    "This showing has ended. Are you sure you want to edit it?",
                    "Edit ended showing", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (answer != JOptionPane.YES_OPTION) return;
        }
        java.util.List<MovieShowing> group = new java.util.ArrayList<>();
        for (MovieShowing item : showings) {
            if (!item.archived() && item.title().equalsIgnoreCase(movie.title())
                    && item.room().equalsIgnoreCase(movie.room())) group.add(item);
        }
        new MovieEditDialog(this, movie, group, this::movieSaved, this::openBookingsFor).setVisible(true);
    }

    private void addMovie() {
        new MovieEditDialog(this, null, List.of(), this::movieSaved, this::openBookingsFor).setVisible(true);
    }

    private void openBookingsFor(MovieShowing showing) {
        tabs.setSelectedComponent(bookingPanel);
        bookingPanel.showShowing(showing);
    }

    private void movieSaved() {
        onMoviesChanged.run();
        reloadMovies();
    }

    private void reloadMovies() {
        movieStatus.setText("Loading movie schedules...");
        new SwingWorker<List<MovieShowing>, Void>() {
            protected List<MovieShowing> doInBackground() throws Exception {
                return MovieRepository.all();
            }

            protected void done() {
                try {
                    showings.clear();
                    showings.addAll(get());
                    bookingPanel.setMovies(showings.stream().filter(showing -> !showing.archived()).toList());
                    renderMovieList();
                    movieStatus.setText(showings.size() + " schedules loaded.");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    movieStatus.setText("Movie schedule loading was interrupted.");
                } catch (ExecutionException e) {
                    movieStatus.setText("Could not load schedules: " + errorMessage(e));
                }
            }
        }.execute();
    }

    private void renderMovieList() {
        movieModel.setRowCount(0);
        visibleShowings.clear();
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        java.util.LinkedHashMap<String, List<MovieShowing>> groups = new java.util.LinkedHashMap<>();
        for (MovieShowing movie : showings) {
            String key = movie.title().trim().toLowerCase(java.util.Locale.ROOT)
                    + "|" + movie.room().trim().toLowerCase(java.util.Locale.ROOT);
            groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(movie);
        }
        for (List<MovieShowing> group : groups.values()) {
            MovieShowing movie = group.get(0);
            boolean onShow = false;
            boolean allArchived = true;
            for (MovieShowing item : group) {
                if (!item.archived()) {
                    allArchived = false;
                    if (item.endAt() != null && item.endAt().isAfter(now)) onShow = true;
                }
            }
            if (!allFilter.isSelected()) {
                if (onShowFilter.isSelected() && !onShow) continue;
                if (endedFilter.isSelected() && onShow) continue;
            }
            MovieShowing representative = group.stream().filter(item -> !item.archived())
                    .findFirst().orElse(movie);
            visibleShowings.add(representative);
            String end = DateTimeFormatter.ofPattern("h:mm a").format(movie.endAt().toLocalTime());
            if (!movie.endAt().toLocalDate().equals(movie.date())) end += " (+1 day)";
            java.util.List<MovieShowing> sorted = new ArrayList<>(group);
            sorted.sort((a, b) -> {
                int date = a.date().compareTo(b.date());
                if (date != 0) return date;
                return a.time().compareTo(b.time());
            });
            MovieShowing first = sorted.get(0);
            MovieShowing last = sorted.get(sorted.size() - 1);
            String dateText = sorted.size() == 1
                    ? first.date().toString()
                    : first.date() + " - " + last.date();
            String timeText = sorted.size() == 1
                    ? DateTimeFormatter.ofPattern("h:mm a").format(first.time()) + " - "
                            + DateTimeFormatter.ofPattern("h:mm a").format(first.endAt().toLocalTime())
                    : sorted.size() + " times";
            movieModel.addRow(new Object[]{onShow ? "ON SHOW" : allArchived ? "ARCHIVED" : "ENDED",
                    representative.room(), representative.title(),
                    new DateRangeValue(first.date(), last.date(), dateText),
                    new TimeRangeValue(first.time(), last.endAt().toLocalTime(),
                            last.endAt().toLocalDate().isAfter(last.date()), timeText),
                    representative.id()});
        }
    }

    private record DateRangeValue(LocalDate start, LocalDate end, String label)
            implements Comparable<DateRangeValue> {
        public int compareTo(DateRangeValue other) {
            int startComparison = start.compareTo(other.start);
            return startComparison != 0 ? startComparison : end.compareTo(other.end);
        }

        public String toString() { return label; }
    }

    private record TimeRangeValue(LocalTime start, LocalTime end, boolean endsNextDay, String label)
            implements Comparable<TimeRangeValue> {
        public int compareTo(TimeRangeValue other) {
            int startComparison = start.compareTo(other.start);
            if (startComparison != 0) return startComparison;
            int endComparison = end.compareTo(other.end);
            return endComparison != 0 ? endComparison : Boolean.compare(endsNextDay, other.endsNextDay);
        }

        public String toString() { return label; }
    }

    private void removeMovie() {
        MovieShowing movie = selectedMovie();
        if (movie == null) {
            movieStatus.setText("Select a movie schedule first.");
            return;
        }
        if (movie.archived()) {
            movieStatus.setText("Archived showings are kept unchanged for booking history.");
            return;
        }
        int answer = JOptionPane.showConfirmDialog(this,
                (movie.endAt() != null && !movie.endAt().isAfter(LocalDateTime.now())
                        ? "This showing has ended. Are you sure you want to remove it?\n" : "")
                        + "Remove \"" + movie.title() + "\" from the schedule?\n"
                        + "Showings with booking history are archived so statistics are kept.",
                "Remove movie", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) return;

        movieStatus.setText("Removing movie schedule...");
        new SwingWorker<Void, Void>() {
            protected Void doInBackground() throws Exception {
                MovieRepository.delete(movie.id());
                return null;
            }

            protected void done() {
                try {
                    get();
                    onMoviesChanged.run();
                    reloadMovies();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    movieStatus.setText("Movie removal was interrupted.");
                } catch (ExecutionException e) {
                    movieStatus.setText("Could not remove movie: " + errorMessage(e));
                }
            }
        }.execute();
    }

    private String errorMessage(ExecutionException error) {
        Throwable cause = error.getCause();
        String message = cause == null ? error.getMessage() : cause.getMessage();
        if (message == null || message.isBlank()) return "Check the database connection.";
        return message.length() > 100 ? message.substring(0, 97) + "..." : message;
    }
}
