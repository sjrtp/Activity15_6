import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.filechooser.FileNameExtensionFilter;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.text.ParseException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.concurrent.ExecutionException;

final class StatisticsPanel extends JPanel {
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("EEE, MMM d, yyyy");
    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("h:mm a");
    private static final String ALL_ROOMS = "ALL ROOMS";

    private final MySqlBookingRepository repo;
    private final CashReconciliationRepository cashRepo = new CashReconciliationRepository();
    private final JLabel status = new JLabel(" ");
    private final JLabel headerTitle = new JLabel("FINANCE & SHOW PERFORMANCE");
    private final JButton refresh = new JButton("REFRESH");
    private final JButton exportExcel = new JButton("EXPORT EXCEL");
    private final JComboBox<String> rangePreset = new JComboBox<>(
            new String[]{"TODAY", "LAST 7 DAYS", "THIS MONTH", "YEAR TO DATE",
                    "THIS YEAR", "LAST YEAR", "CUSTOM YEARS", "ALL DATES", "CUSTOM RANGE"});
    private final CalendarDateField fromDate = new CalendarDateField(LocalDate.now());
    private final CalendarDateField toDate = new CalendarDateField(LocalDate.now());
    private final JTextField movieSearch = new JTextField(16);
    private final JButton browseMovies = new JButton("LIST");
    private final JButton clearMovieSearch = new JButton("CLEAR SEARCH");
    private final JButton resetFiltersButton = new JButton("RESET");
    private final Timer movieSearchTimer = new Timer(250, event -> refreshReports());
    private final DefaultTableModel movieGalleryModel = new DefaultTableModel(
            new String[]{"", "", ""}, 0) {
        public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable movieGallery = new JTable(movieGalleryModel);
    private final JPopupMenu movieChoicesPopup = new JPopupMenu();
    private final JLabel galleryCountLabel = new JLabel("0 movies");
    private final JComboBox<String> roomFilter = new JComboBox<>();
    private final JTabbedPane reportTabs = new JTabbedPane();
    private final JPanel trendBox = new JPanel(new BorderLayout(6, 6));
    private final List<StatCard> overviewCards = new ArrayList<>();
    private final List<StatCard> cashCards = new ArrayList<>();
    private final List<JButton> reportTabButtons = new ArrayList<>();
    private final DefaultTableModel performanceModel = new DefaultTableModel(
            new String[]{"Date", "Time", "Room", "Movie", "Status", "Tickets sold",
                    "Canceled", "Occupancy", "Cancel rate", "Canceled <24h", "Avg lead time",
                    "Gross sales", "Discounts", "Refunds", "Net sales", "Net cash"}, 0) {
        public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable performanceTable = new JTable(performanceModel);
    private final DefaultTableModel mixModel = new DefaultTableModel(
            new String[]{"Ticket type", "Active tickets", "Canceled tickets", "Current discount value"}, 0) {
        public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable mixTable = new JTable(mixModel);
    private final DefaultTableModel ledgerModel = new DefaultTableModel(
            new String[]{"Time", "Booking", "Movie", "Showing", "Transaction", "Cash flow", "Amount"}, 0) {
        public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable ledgerTable = new JTable(ledgerModel);
    private final SalesTrendChart salesTrendChart = new SalesTrendChart();
    private final JLabel comparisonLabel = new JLabel(" ");
    private final JLabel cashDateStatus = new JLabel(" ");
    private final JLabel expectedCloseLabel = new JLabel("Expected close: —");
    private final JLabel varianceLabel = new JLabel("Cash variance: —");
    private final CalendarDateField cashDate = new CalendarDateField(LocalDate.now());
    private final JTextField openingFloatField = new JTextField("0.00", 10);
    private final JTextField expensesField = new JTextField("0.00", 10);
    private final JTextField countedCashField = new JTextField("", 10);
    private final JTextField closeNotesField = new JTextField(32);
    private final JButton saveCloseButton = new JButton("SAVE DAILY CLOSE");

    private List<MovieShowing> loadedShowings = List.of();
    private List<Booking> loadedBookings = List.of();
    private List<String> movieTitles = List.of();
    private Map<String, String> moviePosterPaths = Map.of();
    private final Map<String, ImageIcon> posterCache = new LinkedHashMap<>();
    private final Map<String, String> posterErrors = new LinkedHashMap<>();
    private final java.util.Set<String> loadedPosters = new java.util.HashSet<>();
    private Map<Long, MovieShowing> showingById = Map.of();
    private String selectedMovieTitle;
    private int hoveredMovieRow = -1;
    private int hoveredMovieColumn = -1;
    private boolean syncingRange;
    private boolean syncingFilters;
    private boolean syncingMovieSearch;
    private boolean movieSuggestionsDismissed;
    private boolean syncingCashClose;
    private boolean loading;
    private boolean reportWarning;
    private String lastRangePreset = "TODAY";

    StatisticsPanel(MySqlBookingRepository repo) {
        super(new BorderLayout(0, 10));
        this.repo = repo;
        setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

        JPanel header = new JPanel(new BorderLayout(8, 8));
        headerTitle.setFont(headerTitle.getFont().deriveFont(Font.BOLD, 18f));
        refresh.setToolTipText("Reload showings and saved booking/payment history.");
        refresh.addActionListener(event -> reload());
        exportExcel.setToolTipText("Export the selected Statistics tab and active filters as an Excel workbook.");
        exportExcel.addActionListener(event -> exportSelectedReport());
        JPanel headerActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        headerActions.add(exportExcel);
        headerActions.add(refresh);
        JPanel titleBar = new JPanel(new BorderLayout(8, 0));
        titleBar.add(headerTitle, BorderLayout.WEST);
        titleBar.add(headerActions, BorderLayout.EAST);
        header.add(titleBar, BorderLayout.NORTH);
        header.add(filters(), BorderLayout.CENTER);

        reportTabs.addTab("OVERVIEW", overviewPage());
        reportTabs.addTab("SHOW PERFORMANCE", performancePage());
        reportTabs.addTab("CASH & RECONCILIATION", cashPage());
        setTabLabel(0, "OVERVIEW",
                "Showing-date totals: ticket sales, refunds, occupancy, cancellations and ticket mix.");
        setTabLabel(1, "SHOW PERFORMANCE",
                "Per-showing formulas: occupancy = active tickets / 264 seats; cancellation rate = canceled tickets / all tickets reserved.");
        setTabLabel(2, "CASH & RECONCILIATION",
                "Cash movement = receipts + additional collections - change - refunds. Expected close = opening float + cash movement - expenses. Variance = counted close - expected close.");
        reportTabs.addChangeListener(event -> styleReportTabLabels());

        add(header, BorderLayout.NORTH);
        add(reportTabs, BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);

        installDateListeners();
        movieSearch.setToolTipText("Type any part of a movie title to filter the statistics.");
        clearMovieSearch.setToolTipText("Clear only the movie title search.");
        resetFiltersButton.setToolTipText("Restore today's dates, all rooms, and clear the movie search.");
        browseMovies.setToolTipText("Open the scrollable movie list. Click any title to filter.");
        movieSearchTimer.setRepeats(false);
        clearMovieSearch.setEnabled(false);
        prepareMovieChoicesPopup();
        movieSearch.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent event) { movieSearchChanged(); }
            public void removeUpdate(DocumentEvent event) { movieSearchChanged(); }
            public void changedUpdate(DocumentEvent event) { movieSearchChanged(); }
        });
        movieSearch.addActionListener(event -> {
            movieSearchTimer.stop();
            selectExactSearchIfMatched();
        });
        browseMovies.addActionListener(event -> toggleMovieChoices());
        clearMovieSearch.addActionListener(event -> movieSearch.setText(""));
        resetFiltersButton.addActionListener(event -> resetFiltersToDefaults());
        roomFilter.addActionListener(event -> {
            if (!syncingFilters) refreshReports();
        });
        saveCloseButton.addActionListener(event -> saveCashClose());
        installCashFieldListeners();
        performanceTable.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() != 2) return;
                int row = performanceTable.rowAtPoint(event.getPoint());
                if (row < 0) return;
                MovieShowing showing = filteredShowings().get(
                        performanceTable.convertRowIndexToModel(row));
                new HistoricalShowingDialog(SwingUtilities.getWindowAncestor(StatisticsPanel.this),
                        showing, repo, loadedBookings).setVisible(true);
            }
        });
        reload();
    }

    private JPanel filters() {
        JPanel filters = new JPanel(new GridLayout(2, 1, 0, 3));
        JPanel quickFilters = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 2));
        quickFilters.add(new JLabel("SHOW DATES"));
        rangePreset.setToolTipText("Choose a quick date range or select CUSTOM RANGE and set dates or years.");
        quickFilters.add(rangePreset);
        quickFilters.add(new JLabel("MOVIE SEARCH"));
        movieSearch.setPreferredSize(new Dimension(220, 28));
        quickFilters.add(movieSearch);
        browseMovies.setPreferredSize(new Dimension(88, 28));
        quickFilters.add(browseMovies);
        quickFilters.add(clearMovieSearch);
        quickFilters.add(new JLabel("ROOM"));
        roomFilter.setPreferredSize(new Dimension(125, 28));
        quickFilters.add(roomFilter);
        quickFilters.add(resetFiltersButton);
        JPanel dateFilters = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 2));
        dateFilters.add(new JLabel("FROM"));
        fromDate.setPreferredSize(new Dimension(385, 30));
        dateFilters.add(fromDate);
        dateFilters.add(new JLabel("TO"));
        toDate.setPreferredSize(new Dimension(385, 30));
        dateFilters.add(toDate);
        filters.add(quickFilters);
        filters.add(dateFilters);
        return filters;
    }

    private JComponent overviewPage() {
        JPanel page = new JPanel(new BorderLayout(10, 10));
        JPanel content = new JPanel();
        content.setBorder(BorderFactory.createEmptyBorder(10, 4, 10, 4));
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        JPanel cards = new JPanel(new GridLayout(2, 5, 8, 8));
        addOverviewCard(cards, "TICKETS SOLD", "Active tickets for selected show dates.",
                "Active tickets = seats in non-canceled bookings.");
        addOverviewCard(cards, "OCCUPANCY", "Share of all available seats occupied by active bookings.",
                "Occupancy = active tickets / (filtered showings × 264 seats).");
        addOverviewCard(cards, "CANCELLATION RATE", "Share of reserved tickets that were canceled.",
                "Cancellation rate = canceled tickets / (active tickets + canceled tickets).");
        addOverviewCard(cards, "GROSS TICKET SALES", "Cash value applied to ticket charges before refunds.",
                "Gross = cash received + additional payments - change given.");
        addOverviewCard(cards, "DISCOUNT VALUE*", "Discount based on the ticket types and prices currently saved.",
                "Sum of Ticket.discount(current seat price). Historical ticket edits are not separately versioned.");
        addOverviewCard(cards, "REFUNDS", "Refund and cancellation-refund payment events for these showings.",
                "Refunds = REFUND + CANCELLATION REFUND payment events.");
        addOverviewCard(cards, "NET TICKET SALES", "Gross ticket sales after refunds.",
                "Net ticket sales = gross ticket sales - refunds.");
        addOverviewCard(cards, "AVERAGE NET / TICKET", "Net ticket sales divided by active tickets.",
                "Average = net ticket sales / active tickets.");
        addOverviewCard(cards, "REVENUE / AVAILABLE SEAT", "Net ticket sales divided by all seats in filtered showings.",
                "Revenue per available seat = net ticket sales / (filtered showings × 264 seats).");
        addOverviewCard(cards, "NET CASH MOVEMENT", "Net cash retained from booking transactions.",
                "Net cash = receipts + additional payments - change - refunds. This excludes opening float and expenses.");
        cards.setMaximumSize(new Dimension(Integer.MAX_VALUE, 178));
        content.add(cards);
        comparisonLabel.setBorder(BorderFactory.createEmptyBorder(8, 2, 2, 2));
        content.add(comparisonLabel);

        trendBox.setBorder(BorderFactory.createTitledBorder("NET SALES BY SHOW DATE"));
        salesTrendChart.setPreferredSize(new Dimension(900, 215));
        salesTrendChart.setToolTipText("Daily net sales = gross ticket sales - refunds for showings on that date.");
        trendBox.add(salesTrendChart, BorderLayout.CENTER);
        trendBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 265));
        content.add(trendBox);

        JPanel mixBox = new JPanel(new BorderLayout(6, 6));
        mixBox.setBorder(BorderFactory.createTitledBorder("TICKET TYPE MIX"));
        styleTable(mixTable);
        mixBox.add(new JScrollPane(mixTable), BorderLayout.CENTER);
        mixBox.setPreferredSize(new Dimension(900, 150));
        mixBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 190));
        content.add(mixBox);

        page.add(new JScrollPane(content), BorderLayout.CENTER);
        return page;
    }

    private void addOverviewCard(JPanel cards, String title, String valueTooltip, String formula) {
        StatCard card = new StatCard(title, valueTooltip + "<br><br><b>Formula:</b> " + formula,
                metricAccent(title));
        overviewCards.add(card);
        cards.add(card);
    }

    private JComponent performancePage() {
        JPanel page = new JPanel(new BorderLayout(8, 8));
        JLabel hint = new JLabel("Double-click a showing to open its seat history and booking details.");
        hint.setBorder(BorderFactory.createEmptyBorder(8, 4, 0, 4));
        page.add(hint, BorderLayout.NORTH);
        styleTable(performanceTable);
        stylePerformanceTable();
        performanceTable.setAutoCreateRowSorter(true);
        performanceTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        int[] widths = {105, 92, 82, 200, 82, 82, 82, 86, 90, 105, 105, 112, 100, 100, 112, 112};
        for (int i = 0; i < widths.length; i++) {
            performanceTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        performanceTable.setToolTipText("Double-click a row to inspect this exact showing.");
        page.add(new JScrollPane(performanceTable), BorderLayout.CENTER);
        return page;
    }

    private JComponent cashPage() {
        JPanel page = new JPanel(new BorderLayout(10, 10));
        JPanel content = new JPanel();
        content.setBorder(BorderFactory.createEmptyBorder(10, 4, 10, 4));
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));

        JPanel dateRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        dateRow.add(new JLabel("TRANSACTION DATE"));
        cashDate.setPreferredSize(new Dimension(385, 30));
        dateRow.add(cashDate);
        dateRow.add(cashDateStatus);
        content.add(dateRow);

        JPanel movementCards = new JPanel(new GridLayout(1, 5, 8, 8));
        addCashCard(movementCards, "CASH RECEIVED", "CASH RECEIVED payment events for the selected transaction date.");
        addCashCard(movementCards, "ADDITIONAL", "ADDITIONAL PAYMENT events for the selected transaction date.");
        addCashCard(movementCards, "CHANGE GIVEN", "CHANGE GIVEN payment events for the selected transaction date.");
        addCashCard(movementCards, "REFUNDS", "REFUND and CANCELLATION REFUND events for the selected transaction date.");
        addCashCard(movementCards, "NET CASH", "Cash received + additional payments - change - refunds.");
        movementCards.setMaximumSize(new Dimension(Integer.MAX_VALUE, 94));
        content.add(movementCards);

        JPanel closeBox = new JPanel(new GridBagLayout());
        closeBox.setBorder(BorderFactory.createTitledBorder(
                "DAILY CASH CLOSE  |  Save the opening float, expenses and physical drawer count"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(5, 7, 5, 7);
        c.anchor = GridBagConstraints.WEST;
        c.gridy = 0;
        addCloseInput(closeBox, c, 0, "Opening float", openingFloatField);
        addCloseInput(closeBox, c, 2, "Cash expenses", expensesField);
        addCloseInput(closeBox, c, 4, "Counted closing cash", countedCashField);
        c.gridx = 0;
        c.gridy = 1;
        c.gridwidth = 2;
        c.weightx = 0;
        closeBox.add(new JLabel("Notes"), c);
        c.gridx = 1;
        c.gridwidth = 3;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        closeBox.add(closeNotesField, c);
        c.gridx = 4;
        c.gridwidth = 1;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        closeBox.add(saveCloseButton, c);
        c.gridx = 0;
        c.gridy = 2;
        c.gridwidth = 3;
        closeBox.add(expectedCloseLabel, c);
        c.gridx = 3;
        c.gridwidth = 2;
        closeBox.add(varianceLabel, c);
        closeBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 155));
        content.add(closeBox);

        JLabel note = new JLabel("Cash close values are manually entered; transaction totals come from saved booking payment events.");
        note.setBorder(BorderFactory.createEmptyBorder(5, 2, 5, 2));
        content.add(note);

        JPanel ledgerBox = new JPanel(new BorderLayout(6, 6));
        ledgerBox.setBorder(BorderFactory.createTitledBorder("PAYMENT EVENT LEDGER"));
        styleTable(ledgerTable);
        ledgerTable.setAutoCreateRowSorter(true);
        ledgerBox.add(new JScrollPane(ledgerTable), BorderLayout.CENTER);
        ledgerBox.setPreferredSize(new Dimension(900, 280));
        ledgerBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, 340));
        content.add(ledgerBox);
        page.add(new JScrollPane(content), BorderLayout.CENTER);
        return page;
    }

    private void addCashCard(JPanel cards, String title, String formula) {
        StatCard card = new StatCard(title, formula + "<br><br>Values are grouped by payment-event date.",
                metricAccent(title));
        cashCards.add(card);
        cards.add(card);
    }

    private void addCloseInput(JPanel panel, GridBagConstraints c, int x, String title, JTextField input) {
        c.gridx = x;
        c.gridy = 0;
        c.gridwidth = 1;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        panel.add(new JLabel(title), c);
        c.gridx = x + 1;
        input.setHorizontalAlignment(JTextField.RIGHT);
        input.setToolTipText(title + " in pesos.");
        input.setPreferredSize(new Dimension(105, 28));
        panel.add(input, c);
    }

    private void setTabLabel(int index, String text, String tooltip) {
        JButton button = new JButton(text);
        button.setToolTipText("<html>" + tooltip + "</html>");
        button.setFocusable(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addActionListener(event -> reportTabs.setSelectedIndex(index));
        reportTabButtons.add(button);
        reportTabs.setTabComponentAt(index, button);
    }

    void applyTheme() {
        boolean dark = AdminTheme.isDark();
        headerTitle.setForeground(dark ? new Color(111, 190, 255) : new Color(38, 91, 145));
        styleActionButton(refresh, dark ? new Color(40, 112, 181) : new Color(45, 105, 170));
        styleActionButton(exportExcel, dark ? new Color(38, 133, 91) : new Color(36, 125, 83));
        styleActionButton(browseMovies, dark ? new Color(43, 111, 178) : new Color(45, 105, 170));
        styleActionButton(clearMovieSearch, dark ? new Color(76, 91, 111) : new Color(101, 116, 137));
        styleActionButton(resetFiltersButton, dark ? new Color(174, 95, 31) : new Color(188, 94, 24));
        styleActionButton(saveCloseButton, dark ? new Color(38, 133, 91) : new Color(36, 125, 83));
        for (StatCard card : overviewCards) card.applyTheme(dark);
        for (StatCard card : cashCards) card.applyTheme(dark);
        styleReportTabLabels();
        applyReportStatusTheme();
    }

    private static void styleActionButton(JButton button, Color background) {
        button.setBackground(background);
        button.setForeground(Color.WHITE);
        button.setOpaque(true);
        button.setContentAreaFilled(true);
        button.setFocusPainted(false);
        button.setBorderPainted(false);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(background.darker()),
                BorderFactory.createEmptyBorder(5, 10, 5, 10)));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    private void styleReportTabLabels() {
        boolean dark = AdminTheme.isDark();
        for (int i = 0; i < reportTabButtons.size(); i++) {
            JButton button = reportTabButtons.get(i);
            boolean selected = i == reportTabs.getSelectedIndex();
            button.setBackground(selected
                    ? (dark ? new Color(39, 93, 154) : new Color(45, 105, 170))
                    : (dark ? new Color(25, 39, 59) : new Color(226, 234, 244)));
            button.setForeground(selected || dark ? Color.WHITE
                    : new Color(35, 54, 76));
            button.setOpaque(true);
            button.setContentAreaFilled(true);
            button.setBorderPainted(false);
            button.setFocusPainted(false);
            button.setFont(button.getFont().deriveFont(Font.BOLD, 12f));
            button.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        }
    }

    private void stylePerformanceTable() {
        TableCellRenderer defaultRenderer = performanceTable.getDefaultRenderer(Object.class);
        performanceTable.setDefaultRenderer(Object.class, (table, value, selected, focused, row, column) -> {
            Component cell = defaultRenderer.getTableCellRendererComponent(
                    table, value, selected, focused, row, column);
            int modelColumn = table.convertColumnIndexToModel(column);
            if (!selected && cell instanceof JLabel label
                    && (modelColumn == 6 || modelColumn == 8 || modelColumn == 9)
                    && isPositiveMetric(value)) {
                label.setForeground(AdminTheme.isDark()
                        ? new Color(255, 177, 115) : new Color(163, 68, 34));
                label.setFont(label.getFont().deriveFont(Font.BOLD));
            }
            return cell;
        });
    }

    private static boolean isPositiveMetric(Object value) {
        if (value instanceof Number number) return number.doubleValue() > 0;
        if (value instanceof String text) {
            try {
                return Double.parseDouble(text.replace("%", "").trim()) > 0;
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        return false;
    }

    private static Color metricAccent(String title) {
        return switch (title) {
            case "TICKETS SOLD" -> new Color(75, 157, 245);
            case "OCCUPANCY" -> new Color(63, 190, 145);
            case "CANCELLATION RATE", "REFUNDS", "CANCELED", "CANCELED <24H" ->
                    new Color(235, 126, 91);
            case "GROSS TICKET SALES", "CASH RECEIVED", "ADDITIONAL", "NET CASH" ->
                    new Color(67, 183, 126);
            case "DISCOUNT VALUE*" -> new Color(170, 127, 235);
            case "CHANGE GIVEN" -> new Color(236, 171, 71);
            case "NET TICKET SALES", "NET CASH MOVEMENT" -> new Color(65, 190, 190);
            case "AVERAGE NET / TICKET", "REVENUE / AVAILABLE SEAT" ->
                    new Color(100, 145, 235);
            default -> new Color(87, 155, 210);
        };
    }

    private void installDateListeners() {
        rangePreset.addActionListener(event -> applyPreset());
        fromDate.setOnChanged(this::rangeEdited);
        toDate.setOnChanged(this::rangeEdited);
        cashDate.setOnChanged(this::loadCashClose);
    }

    private void rangeEdited() {
        if (syncingRange) return;
        rangePreset.setSelectedItem("CUSTOM RANGE");
        lastRangePreset = "CUSTOM RANGE";
        refreshReports();
    }

    private void resetFiltersToDefaults() {
        movieSearchTimer.stop();
        movieChoicesPopup.setVisible(false);
        syncingFilters = true;
        roomFilter.setSelectedItem(ALL_ROOMS);
        syncingFilters = false;
        syncingRange = true;
        rangePreset.setSelectedItem("TODAY");
        fromDate.setDate(LocalDate.now());
        toDate.setDate(LocalDate.now());
        syncingRange = false;
        lastRangePreset = "TODAY";
        syncingMovieSearch = true;
        movieSearch.setText("");
        syncingMovieSearch = false;
        selectedMovieTitle = null;
        clearMovieSearch.setEnabled(false);
        refreshReports();
    }

    private void applyPreset() {
        if (syncingRange) return;
        LocalDate today = LocalDate.now();
        String preset = (String) rangePreset.getSelectedItem();
        LocalDate from;
        LocalDate to;
        switch (preset) {
            case "LAST 7 DAYS" -> {
                from = today.minusDays(6);
                to = today;
            }
            case "THIS MONTH" -> {
                from = today.withDayOfMonth(1);
                to = today;
            }
            case "YEAR TO DATE" -> {
                from = today.withDayOfYear(1);
                to = today;
            }
            case "THIS YEAR" -> {
                from = today.withDayOfYear(1);
                to = today.withDayOfYear(today.lengthOfYear());
            }
            case "LAST YEAR" -> {
                LocalDate firstDayOfLastYear = today.minusYears(1).withDayOfYear(1);
                from = firstDayOfLastYear;
                to = firstDayOfLastYear.withDayOfYear(firstDayOfLastYear.lengthOfYear());
            }
            case "CUSTOM YEARS" -> {
                chooseCustomYears(today.getYear());
                return;
            }
            case "ALL DATES" -> {
                setAllShowingDatesRange(today);
                lastRangePreset = preset;
                refreshReports();
                return;
            }
            case "CUSTOM RANGE" -> {
                lastRangePreset = preset;
                refreshReports();
                return;
            }
            default -> {
                from = today;
                to = today;
            }
        }
        syncingRange = true;
        fromDate.setDate(from);
        toDate.setDate(to);
        syncingRange = false;
        lastRangePreset = preset;
        refreshReports();
    }

    private void chooseCustomYears(int currentYear) {
        LocalDate earliestShowing = earliestShowingDate();
        int earliestYear = earliestShowing == null ? currentYear : earliestShowing.getYear();
        int initialYear = Math.max(currentYear, earliestYear);
        JSpinner startYear = new JSpinner(new SpinnerNumberModel(initialYear, earliestYear, 9999, 1));
        JSpinner endYear = new JSpinner(new SpinnerNumberModel(initialYear, earliestYear, 9999, 1));
        JPanel yearRange = new JPanel(new GridLayout(3, 2, 8, 8));
        yearRange.add(new JLabel("Earliest showing"));
        yearRange.add(new JLabel(earliestShowing == null
                ? "No showings posted yet" : DATE_FORMAT.format(earliestShowing)));
        yearRange.add(new JLabel("From year"));
        yearRange.add(startYear);
        yearRange.add(new JLabel("Through year"));
        yearRange.add(endYear);
        int choice = JOptionPane.showConfirmDialog(this, yearRange, "Choose custom years",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            restoreLastRangePreset();
            return;
        }
        try {
            startYear.commitEdit();
            endYear.commitEdit();
        } catch (ParseException | IllegalArgumentException error) {
            JOptionPane.showMessageDialog(this, "Enter valid years for the custom range.",
                    "Invalid year range", JOptionPane.WARNING_MESSAGE);
            restoreLastRangePreset();
            return;
        }
        int first = (Integer) startYear.getValue();
        int last = (Integer) endYear.getValue();
        if (first > last) {
            JOptionPane.showMessageDialog(this, "The starting year must be on or before the ending year.",
                    "Invalid year range", JOptionPane.WARNING_MESSAGE);
            restoreLastRangePreset();
            return;
        }
        syncingRange = true;
        fromDate.setDate(first == earliestYear && earliestShowing != null
                ? earliestShowing : LocalDate.of(first, 1, 1));
        toDate.setDate(LocalDate.of(last, 12, 31));
        syncingRange = false;
        lastRangePreset = "CUSTOM YEARS";
        refreshReports();
    }

    private LocalDate earliestShowingDate() {
        return loadedShowings.stream().map(MovieShowing::date)
                .min(Comparator.naturalOrder()).orElse(null);
    }

    private void restoreLastRangePreset() {
        syncingRange = true;
        rangePreset.setSelectedItem(lastRangePreset);
        syncingRange = false;
    }

    private void exportSelectedReport() {
        if (loading) {
            JOptionPane.showMessageDialog(this, "Wait for statistics to finish loading before exporting.",
                    "Statistics are loading", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Save Statistics as an Excel Workbook");
        chooser.setFileFilter(new FileNameExtensionFilter("Excel Workbook (*.xlsx)", "xlsx"));
        chooser.setSelectedFile(new File(exportFileName()));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;

        File selectedFile = chooser.getSelectedFile();
        if (!selectedFile.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".xlsx")) {
            File parent = selectedFile.getParentFile();
            selectedFile = parent == null ? new File(selectedFile.getName() + ".xlsx")
                    : new File(parent, selectedFile.getName() + ".xlsx");
        }
        if (selectedFile.exists()) {
            int overwrite = JOptionPane.showConfirmDialog(this,
                    "This file already exists. Replace it?", "Confirm overwrite",
                    JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (overwrite != JOptionPane.YES_OPTION) return;
        }

        try (Workbook workbook = new XSSFWorkbook()) {
            CellStyle headerStyle = createExportHeaderStyle(workbook);
            CellStyle moneyStyle = createExportNumberStyle(workbook, "\"₱\"#,##0.00;[Red](\"₱\"#,##0.00)");
            CellStyle percentStyle = createExportNumberStyle(workbook, "0.0%");
            CellStyle decimalStyle = createExportNumberStyle(workbook, "#,##0.00");
            CellStyle dateStyle = createExportNumberStyle(workbook, "yyyy-mm-dd");
            switch (reportTabs.getSelectedIndex()) {
                case 1 -> writePerformanceExport(workbook, headerStyle, moneyStyle,
                        percentStyle, decimalStyle, dateStyle);
                case 2 -> writeCashExport(workbook, headerStyle, moneyStyle, dateStyle);
                default -> writeOverviewExport(workbook, headerStyle, moneyStyle,
                        percentStyle, decimalStyle, dateStyle);
            }
            try (OutputStream output = Files.newOutputStream(selectedFile.toPath())) {
                workbook.write(output);
            }
            setReportStatus("Exported " + selectedFile.getName(), false);
            JOptionPane.showMessageDialog(this, "Excel file saved:\n" + selectedFile.getAbsolutePath(),
                    "Export complete", JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException error) {
            setReportStatus("Could not export statistics: " + error.getMessage(), true);
            JOptionPane.showMessageDialog(this, "Could not save the Excel workbook:\n"
                            + error.getMessage(),
                    "Export failed", JOptionPane.ERROR_MESSAGE);
        }
    }

    private String exportFileName() {
        int tab = reportTabs.getSelectedIndex();
        String report = reportTabs.getTitleAt(tab).toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_");
        String period = tab == 2 ? cashDate.getDate().toString()
                : fromDateValue() + "_to_" + toDateValue();
        return "Statistics_" + report + "_" + period + ".xlsx";
    }

    private CellStyle createExportHeaderStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        style.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        org.apache.poi.ss.usermodel.Font font = workbook.createFont();
        font.setBold(true);
        font.setColor(IndexedColors.WHITE.getIndex());
        style.setFont(font);
        return style;
    }

    private CellStyle createExportNumberStyle(Workbook workbook, String format) {
        CellStyle style = workbook.createCellStyle();
        style.setDataFormat(workbook.createDataFormat().getFormat(format));
        return style;
    }

    private int writeExportMetadata(Sheet sheet, String title, String periodLabel,
                                   String period, String note) {
        writeExportString(sheet, 0, 0, title);
        writeExportString(sheet, 1, 0, periodLabel);
        writeExportString(sheet, 1, 1, period);
        writeExportString(sheet, 2, 0, "Movie");
        writeExportString(sheet, 2, 1, movieFilterDescription());
        writeExportString(sheet, 3, 0, "Room");
        writeExportString(sheet, 3, 1, selectedRoomDescription());
        if (note != null && !note.isBlank()) {
            writeExportString(sheet, 4, 0, "Note");
            writeExportString(sheet, 4, 1, note);
        }
        return 6;
    }

    private String movieFilterDescription() {
        if (selectedMovieTitle != null) return selectedMovieTitle;
        String query = movieSearch.getText().trim();
        return query.isEmpty() ? "All movies" : "Titles matching: " + query;
    }

    private String selectedRoomDescription() {
        String room = (String) roomFilter.getSelectedItem();
        return room == null ? ALL_ROOMS : room;
    }

    private void writeOverviewExport(Workbook workbook, CellStyle headerStyle, CellStyle moneyStyle,
                                     CellStyle percentStyle, CellStyle decimalStyle, CellStyle dateStyle) {
        Sheet sheet = workbook.createSheet("Overview");
        List<MovieShowing> showings = filteredShowings();
        ReportMetrics metrics = metricsFor(showings);
        int availableSeats = showings.size() * Cinema3D.ROWS * Cinema3D.COLS;
        int reserved = metrics.soldTickets + metrics.canceledTickets;
        int rowIndex = writeExportMetadata(sheet, "Cinema Statistics — Overview",
                "Showing dates", fromDateValue() + " to " + toDateValue(),
                "All values use the active date, movie, and room filters.");
        writeExportHeader(sheet, rowIndex++, headerStyle, "Statistic", "Value");
        writeExportMetric(sheet, rowIndex++, "Showings", showings.size(), null);
        writeExportMetric(sheet, rowIndex++, "Tickets sold", metrics.soldTickets, null);
        writeExportMetric(sheet, rowIndex++, "Canceled tickets", metrics.canceledTickets, null);
        writeExportMetric(sheet, rowIndex++, "Occupancy",
                availableSeats == 0 ? 0 : (double) metrics.soldTickets / availableSeats, percentStyle);
        writeExportMetric(sheet, rowIndex++, "Cancellation rate",
                reserved == 0 ? 0 : (double) metrics.canceledTickets / reserved, percentStyle);
        writeExportMetric(sheet, rowIndex++, "Gross ticket sales", metrics.grossSales, moneyStyle);
        writeExportMetric(sheet, rowIndex++, "Discount value", metrics.discounts, moneyStyle);
        writeExportMetric(sheet, rowIndex++, "Refunds", metrics.refunds, moneyStyle);
        writeExportMetric(sheet, rowIndex++, "Net ticket sales", metrics.netSales, moneyStyle);
        writeExportMetric(sheet, rowIndex++, "Average net per ticket",
                metrics.soldTickets == 0 ? 0 : metrics.netSales / metrics.soldTickets, moneyStyle);
        writeExportMetric(sheet, rowIndex++, "Revenue per available seat",
                availableSeats == 0 ? 0 : metrics.netSales / availableSeats, moneyStyle);
        writeExportMetric(sheet, rowIndex++, "Net cash movement", metrics.netCash, moneyStyle);

        rowIndex += 2;
        writeExportHeader(sheet, rowIndex++, headerStyle, "Showing date", "Net sales");
        Map<LocalDate, Double> dailySales = new LinkedHashMap<>();
        for (MovieShowing showing : showings) {
            dailySales.merge(showing.date(), metricsFor(List.of(showing)).netSales, Double::sum);
        }
        for (Map.Entry<LocalDate, Double> entry : dailySales.entrySet()) {
            writeExportDate(sheet, rowIndex, 0, entry.getKey(), dateStyle);
            writeExportNumber(sheet, rowIndex++, 1, entry.getValue(), moneyStyle);
        }

        if (fromDateValue().getYear() < toDateValue().getYear()) {
            rowIndex += 2;
            writeExportHeader(sheet, rowIndex++, headerStyle, "Year", "Showings", "Tickets sold",
                    "Canceled tickets", "Gross sales", "Discounts", "Refunds", "Net sales", "Net cash");
            Map<Integer, List<MovieShowing>> showingsByYear = new LinkedHashMap<>();
            for (int year = fromDateValue().getYear(); year <= toDateValue().getYear(); year++) {
                showingsByYear.put(year, new ArrayList<>());
            }
            for (MovieShowing showing : showings) {
                showingsByYear.computeIfAbsent(showing.date().getYear(), key -> new ArrayList<>())
                        .add(showing);
            }
            for (Map.Entry<Integer, List<MovieShowing>> yearEntry : showingsByYear.entrySet()) {
                int year = yearEntry.getKey();
                List<MovieShowing> yearShowings = yearEntry.getValue();
                ReportMetrics yearMetrics = metricsFor(yearShowings);
                Row yearRow = sheet.createRow(rowIndex++);
                writeExportNumber(yearRow, 0, year, null);
                writeExportNumber(yearRow, 1, yearShowings.size(), null);
                writeExportNumber(yearRow, 2, yearMetrics.soldTickets, null);
                writeExportNumber(yearRow, 3, yearMetrics.canceledTickets, null);
                writeExportNumber(yearRow, 4, yearMetrics.grossSales, moneyStyle);
                writeExportNumber(yearRow, 5, yearMetrics.discounts, moneyStyle);
                writeExportNumber(yearRow, 6, yearMetrics.refunds, moneyStyle);
                writeExportNumber(yearRow, 7, yearMetrics.netSales, moneyStyle);
                writeExportNumber(yearRow, 8, yearMetrics.netCash, moneyStyle);
            }
        }

        rowIndex += 2;
        writeExportHeader(sheet, rowIndex++, headerStyle,
                "Ticket type", "Active tickets", "Canceled tickets", "Current discount value");
        Map<String, TicketMix> mix = ticketMixFor(showings);
        for (Map.Entry<String, TicketMix> entry : mix.entrySet()) {
            Row row = sheet.createRow(rowIndex++);
            writeExportString(row, 0, entry.getKey());
            writeExportNumber(row, 1, entry.getValue().active, null);
            writeExportNumber(row, 2, entry.getValue().canceled, null);
            writeExportNumber(row, 3, entry.getValue().discount, moneyStyle);
        }
        finishExportSheet(sheet);
    }

    private Map<String, TicketMix> ticketMixFor(List<MovieShowing> showings) {
        Map<String, TicketMix> mix = new LinkedHashMap<>();
        for (Ticket ticket : Ticket.ALL) mix.put(ticket.name(), new TicketMix());
        for (Booking booking : bookingsFor(showings)) {
            TicketMix row = mix.computeIfAbsent(booking.ticket.name(), key -> new TicketMix());
            if (booking.cancelled) row.canceled++;
            else row.active++;
            row.discount += booking.discount();
        }
        return mix;
    }

    private void writePerformanceExport(Workbook workbook, CellStyle headerStyle, CellStyle moneyStyle,
                                        CellStyle percentStyle, CellStyle decimalStyle, CellStyle dateStyle) {
        Sheet sheet = workbook.createSheet("Show Performance");
        int rowIndex = writeExportMetadata(sheet, "Cinema Statistics — Show Performance",
                "Showing dates", fromDateValue() + " to " + toDateValue(),
                "One row per showing; status reflects whether its show time has passed.");
        writeExportHeader(sheet, rowIndex++, headerStyle,
                "Date", "Time", "Room", "Movie", "Status", "Tickets sold", "Canceled",
                "Occupancy", "Cancel rate", "Canceled <24h", "Avg lead hours",
                "Gross sales", "Discounts", "Refunds", "Net sales", "Net cash");
        for (MovieShowing showing : filteredShowings()) {
            ReportMetrics metrics = metricsFor(List.of(showing));
            int capacity = Cinema3D.ROWS * Cinema3D.COLS;
            int reserved = metrics.soldTickets + metrics.canceledTickets;
            Row row = sheet.createRow(rowIndex++);
            writeExportDate(row, 0, showing.date(), dateStyle);
            writeExportString(row, 1, TIME_FORMAT.format(showing.time()));
            writeExportString(row, 2, showing.room());
            writeExportString(row, 3, showing.title());
            writeExportString(row, 4, showing.isAvailableNow() ? "ON SHOW" : "ENDED");
            writeExportNumber(row, 5, metrics.soldTickets, null);
            writeExportNumber(row, 6, metrics.canceledTickets, null);
            writeExportNumber(row, 7, capacity == 0 ? 0 : (double) metrics.soldTickets / capacity,
                    percentStyle);
            writeExportNumber(row, 8, reserved == 0 ? 0 : (double) metrics.canceledTickets / reserved,
                    percentStyle);
            writeExportNumber(row, 9, metrics.canceledWithin24Hours, null);
            if (metrics.timedCancellations > 0) {
                writeExportNumber(row, 10,
                        metrics.cancellationLeadMinutes / (60.0 * metrics.timedCancellations),
                        decimalStyle);
            }
            writeExportNumber(row, 11, metrics.grossSales, moneyStyle);
            writeExportNumber(row, 12, metrics.discounts, moneyStyle);
            writeExportNumber(row, 13, metrics.refunds, moneyStyle);
            writeExportNumber(row, 14, metrics.netSales, moneyStyle);
            writeExportNumber(row, 15, metrics.netCash, moneyStyle);
        }
        finishExportSheet(sheet);
    }

    private void writeCashExport(Workbook workbook, CellStyle headerStyle, CellStyle moneyStyle,
                                 CellStyle dateStyle) {
        Sheet sheet = workbook.createSheet("Cash Reconciliation");
        int rowIndex = writeExportMetadata(sheet, "Cinema Statistics — Cash & Reconciliation",
                "Transaction date", cashDate.getDate().toString(),
                "Cash ledger uses payment-event date; the showing-date range does not apply.");
        double received = 0;
        double additional = 0;
        double change = 0;
        double refunds = 0;
        for (int i = 0; i < ledgerModel.getRowCount(); i++) {
            String type = (String) ledgerModel.getValueAt(i, 4);
            double amount = parseExportMoney((String) ledgerModel.getValueAt(i, 6));
            switch (type) {
                case "CASH RECEIVED" -> received += amount;
                case "ADDITIONAL PAYMENT" -> additional += amount;
                case "CHANGE GIVEN" -> change += amount;
                case "REFUND", "CANCELLATION REFUND" -> refunds += amount;
                default -> { }
            }
        }
        double netCash = received + additional - change - refunds;
        Double opening = optionalAmount(openingFloatField.getText());
        Double expenses = optionalAmount(expensesField.getText());
        Double counted = optionalAmount(countedCashField.getText());
        Double expected = opening == null || expenses == null ? null : opening + netCash - expenses;
        writeExportHeader(sheet, rowIndex++, headerStyle, "Statistic", "Value");
        writeExportMetric(sheet, rowIndex++, "Cash received", received, moneyStyle);
        writeExportMetric(sheet, rowIndex++, "Additional payments", additional, moneyStyle);
        writeExportMetric(sheet, rowIndex++, "Change given", change, moneyStyle);
        writeExportMetric(sheet, rowIndex++, "Refunds", refunds, moneyStyle);
        writeExportMetric(sheet, rowIndex++, "Net cash movement", netCash, moneyStyle);
        writeExportMetric(sheet, rowIndex++, "Opening float", opening, moneyStyle);
        writeExportMetric(sheet, rowIndex++, "Cash expenses", expenses, moneyStyle);
        writeExportMetric(sheet, rowIndex++, "Expected closing cash", expected, moneyStyle);
        writeExportMetric(sheet, rowIndex++, "Counted closing cash", counted, moneyStyle);
        writeExportMetric(sheet, rowIndex++, "Cash variance",
                counted == null || expected == null ? null : counted - expected, moneyStyle);
        Row notes = sheet.createRow(rowIndex++);
        writeExportString(notes, 0, "Close notes");
        writeExportString(notes, 1, closeNotesField.getText());
        Row closeStatus = sheet.createRow(rowIndex++);
        writeExportString(closeStatus, 0, "Daily close status");
        writeExportString(closeStatus, 1, cashDateStatus.getText());

        rowIndex += 2;
        writeExportHeader(sheet, rowIndex++, headerStyle,
                "Time", "Booking", "Movie", "Showing", "Transaction", "Cash flow", "Amount");
        for (int i = 0; i < ledgerModel.getRowCount(); i++) {
            Row row = sheet.createRow(rowIndex++);
            for (int column = 0; column < 6; column++) {
                writeExportString(row, column, String.valueOf(ledgerModel.getValueAt(i, column)));
            }
            writeExportNumber(row, 6,
                    parseExportMoney((String) ledgerModel.getValueAt(i, 6)), moneyStyle);
        }
        finishExportSheet(sheet);
    }

    private static double parseExportMoney(String formattedAmount) {
        return Double.parseDouble(formattedAmount.replace("₱", "").replace(",", "").trim());
    }

    private static void writeExportHeader(Sheet sheet, int rowIndex, CellStyle style,
                                          String... labels) {
        Row row = sheet.createRow(rowIndex);
        for (int column = 0; column < labels.length; column++) {
            Cell cell = row.createCell(column);
            cell.setCellValue(labels[column]);
            cell.setCellStyle(style);
        }
    }

    private static void writeExportMetric(Sheet sheet, int rowIndex, String label,
                                          Number value, CellStyle style) {
        Row row = sheet.createRow(rowIndex);
        writeExportString(row, 0, label);
        if (value != null) writeExportNumber(row, 1, value.doubleValue(), style);
    }

    private static void writeExportString(Sheet sheet, int rowIndex, int column, String value) {
        writeExportString(sheet.getRow(rowIndex) == null
                ? sheet.createRow(rowIndex) : sheet.getRow(rowIndex), column, value);
    }

    private static void writeExportString(Row row, int column, String value) {
        row.createCell(column).setCellValue(value == null ? "" : value);
    }

    private static void writeExportNumber(Sheet sheet, int rowIndex, int column,
                                          double value, CellStyle style) {
        writeExportNumber(sheet.getRow(rowIndex) == null
                ? sheet.createRow(rowIndex) : sheet.getRow(rowIndex), column, value, style);
    }

    private static void writeExportNumber(Row row, int column, double value, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellValue(value);
        if (style != null) cell.setCellStyle(style);
    }

    private static void writeExportDate(Sheet sheet, int rowIndex, int column,
                                        LocalDate value, CellStyle style) {
        Row row = sheet.getRow(rowIndex) == null ? sheet.createRow(rowIndex) : sheet.getRow(rowIndex);
        writeExportDate(row, column, value, style);
    }

    private static void writeExportDate(Row row, int column, LocalDate value, CellStyle style) {
        Cell cell = row.createCell(column);
        cell.setCellValue(java.util.Date.from(value.atStartOfDay(ZoneId.systemDefault()).toInstant()));
        if (style != null) cell.setCellStyle(style);
    }

    private static void finishExportSheet(Sheet sheet) {
        sheet.createFreezePane(0, 7);
        int columnCount = 0;
        for (int rowIndex = 0; rowIndex <= sheet.getLastRowNum(); rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (row != null) columnCount = Math.max(columnCount, row.getLastCellNum());
        }
        for (int column = 0; column < columnCount; column++) {
            sheet.autoSizeColumn(column);
            if (sheet.getColumnWidth(column) > 16000) sheet.setColumnWidth(column, 16000);
        }
    }

    private void refreshReports() {
        if (loading) return;
        LocalDate from = fromDate.getDate();
        LocalDate to = toDate.getDate();
        if (from.isAfter(to)) {
            setReportStatus("The start date must be on or before the end date.", true);
            return;
        }
        updateMovieChoices();
        renderReports();
    }

    private void setAllShowingDatesRange(LocalDate fallback) {
        LocalDate first = null;
        LocalDate last = null;
        for (MovieShowing showing : loadedShowings) {
            if (first == null || showing.date().isBefore(first)) first = showing.date();
            if (last == null || showing.date().isAfter(last)) last = showing.date();
        }
        syncingRange = true;
        fromDate.setDate(first == null ? fallback : first);
        toDate.setDate(last == null ? fallback : last);
        syncingRange = false;
    }

    private void renderReports() {
        List<MovieShowing> selected = filteredShowings();
        ReportMetrics metrics = metricsFor(selected);
        int availableSeats = selected.size() * Cinema3D.ROWS * Cinema3D.COLS;
        int reserved = metrics.soldTickets + metrics.canceledTickets;
        double occupancy = availableSeats == 0 ? 0 : 100.0 * metrics.soldTickets / availableSeats;
        double cancellationRate = reserved == 0 ? 0 : 100.0 * metrics.canceledTickets / reserved;
        double average = metrics.soldTickets == 0 ? 0 : metrics.netSales / metrics.soldTickets;
        double perSeat = availableSeats == 0 ? 0 : metrics.netSales / availableSeats;

        setOverviewValue(0, Integer.toString(metrics.soldTickets));
        setOverviewValue(1, String.format("%.1f%%", occupancy));
        setOverviewValue(2, String.format("%.1f%%", cancellationRate));
        setOverviewValue(3, Booking.money(metrics.grossSales));
        setOverviewValue(4, Booking.money(metrics.discounts));
        setOverviewValue(5, Booking.money(metrics.refunds));
        setOverviewValue(6, Booking.money(metrics.netSales));
        setOverviewValue(7, Booking.money(average));
        setOverviewValue(8, Booking.money(perSeat));
        setOverviewValue(9, Booking.money(metrics.netCash));
        updateComparison(metrics, fromDateValue(), toDateValue());
        updateTrend(selected);
        updateTicketMix(selected);
        updatePerformanceTable(selected);
        refreshCashPage();
        if (selected.isEmpty() && selectedMovieTitle != null) {
            setReportStatus("No showings for \"" + selectedMovieTitle + "\" are scheduled from "
                    + DATE_FORMAT.format(fromDateValue()) + " to " + DATE_FORMAT.format(toDateValue())
                    + ". Choose another movie or change the dates.", true);
        } else if (selected.isEmpty() && !movieQuery().isEmpty()) {
            setReportStatus("No movies matching \"" + movieSearch.getText().trim()
                    + "\" have showings in the selected date range.", true);
        } else if (selected.isEmpty()) {
            setReportStatus("No movies are scheduled in the selected date range.", true);
        } else {
            setReportStatus("Showing-date report refreshed. " + selected.size()
                    + " showings" + (movieQuery().isEmpty() ? "" : " matching \"" + movieQuery() + "\"")
                    + "; " + metrics.canceledBookings + " canceled bookings.", false);
        }
    }

    private void updateComparison(ReportMetrics current, LocalDate from, LocalDate to) {
        if ("ALL DATES".equals(rangePreset.getSelectedItem())) {
            comparisonLabel.setText("Comparison: choose a shorter range to compare against the previous equal-length period.");
            return;
        }
        long days = Duration.between(from.atStartOfDay(), to.plusDays(1).atStartOfDay()).toDays();
        LocalDate previousFrom = from.minusDays(days);
        LocalDate previousTo = from.minusDays(1);
        List<MovieShowing> previousShowings = filterShowings(previousFrom, previousTo);
        ReportMetrics previous = metricsFor(previousShowings);
        String delta;
        if (previous.netSales == 0) {
            delta = current.netSales == 0 ? "—" : "NEW";
        } else {
            double change = 100.0 * (current.netSales - previous.netSales) / Math.abs(previous.netSales);
            delta = String.format("%+.1f%%", change);
        }
        comparisonLabel.setText("Net sales vs previous " + days + "-day period (" + previousFrom + " to "
                + previousTo + "): " + delta + "  |  Previous net sales: "
                + Booking.money(previous.netSales));
    }

    private void updateTrend(List<MovieShowing> showings) {
        Map<LocalDate, Double> daily = new LinkedHashMap<>();
        LocalDate from = fromDateValue();
        LocalDate to = toDateValue();
        long days = Duration.between(from.atStartOfDay(), to.plusDays(1).atStartOfDay()).toDays();
        TrendGranularity granularity = days <= 14 ? TrendGranularity.DAY
                : days <= 400 ? TrendGranularity.MONTH : TrendGranularity.YEAR;
        if (!showings.isEmpty()) {
            switch (granularity) {
                case DAY -> {
                    for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
                        daily.put(date, 0.0);
                    }
                }
                case MONTH -> {
                    for (LocalDate month = from.withDayOfMonth(1);
                         !month.isAfter(to.withDayOfMonth(1)); month = month.plusMonths(1)) {
                        daily.put(month, 0.0);
                    }
                }
                case YEAR -> {
                    for (int year = from.getYear(); year <= to.getYear(); year++) {
                        daily.put(LocalDate.of(year, 1, 1), 0.0);
                    }
                }
            }
        }
        for (MovieShowing showing : showings) {
            ReportMetrics metrics = metricsFor(List.of(showing));
            LocalDate period = switch (granularity) {
                case DAY -> showing.date();
                case MONTH -> showing.date().withDayOfMonth(1);
                case YEAR -> showing.date().withDayOfYear(1);
            };
            daily.merge(period, metrics.netSales, Double::sum);
        }
        String query = movieSearch.getText().trim();
        String movieScope = selectedMovieTitle != null ? selectedMovieTitle
                : query.isEmpty() ? "ALL MOVIES" : "MATCHING \"" + query + "\"";
        String trendUnit = switch (granularity) {
            case DAY -> "SHOW DATE";
            case MONTH -> "SHOW MONTH";
            case YEAR -> "SHOW YEAR";
        };
        trendBox.setBorder(BorderFactory.createTitledBorder(
                "NET SALES BY " + trendUnit + " — " + movieScope));
        salesTrendChart.setValues(daily, granularity, from, to);
    }

    private void updateTicketMix(List<MovieShowing> showings) {
        Map<String, TicketMix> mix = new LinkedHashMap<>();
        for (Ticket ticket : Ticket.ALL) mix.put(ticket.name(), new TicketMix());
        for (Booking booking : bookingsFor(showings)) {
            TicketMix row = mix.computeIfAbsent(booking.ticket.name(), key -> new TicketMix());
            if (booking.cancelled) row.canceled++;
            else row.active++;
            row.discount += booking.discount();
        }
        mixModel.setRowCount(0);
        for (Map.Entry<String, TicketMix> entry : mix.entrySet()) {
            TicketMix row = entry.getValue();
            mixModel.addRow(new Object[]{entry.getKey(), row.active, row.canceled,
                    Booking.money(row.discount)});
        }
    }

    private void updatePerformanceTable(List<MovieShowing> showings) {
        performanceModel.setRowCount(0);
        for (MovieShowing showing : showings) {
            ReportMetrics metrics = metricsFor(List.of(showing));
            int capacity = Cinema3D.ROWS * Cinema3D.COLS;
            int reserved = metrics.soldTickets + metrics.canceledTickets;
            double occupancy = 100.0 * metrics.soldTickets / capacity;
            double cancelRate = reserved == 0 ? 0 : 100.0 * metrics.canceledTickets / reserved;
            performanceModel.addRow(new Object[]{
                    DATE_FORMAT.format(showing.date()),
                    TIME_FORMAT.format(showing.time()),
                    showing.room(),
                    showing.title(),
                    showing.isAvailableNow() ? "ON SHOW" : "ENDED",
                    metrics.soldTickets,
                    metrics.canceledTickets,
                    String.format("%.1f%%", occupancy),
                    String.format("%.1f%%", cancelRate),
                    metrics.canceledWithin24Hours,
                    metrics.timedCancellations == 0 ? "—"
                            : String.format("%.1f h", metrics.cancellationLeadMinutes
                            / (60.0 * metrics.timedCancellations)),
                    Booking.money(metrics.grossSales),
                    Booking.money(metrics.discounts),
                    Booking.money(metrics.refunds),
                    Booking.money(metrics.netSales),
                    Booking.money(metrics.netCash)
            });
        }
    }

    private void setOverviewValue(int index, String value) {
        overviewCards.get(index).setValue(value);
    }

    private ReportMetrics metricsFor(List<MovieShowing> showings) {
        ReportMetrics metrics = new ReportMetrics();
        for (Booking booking : bookingsFor(showings)) {
            int count = booking.ticketCount();
            metrics.bookingCount++;
            if (booking.cancelled) {
                metrics.canceledBookings++;
                metrics.canceledTickets += count;
                MovieShowing showing = showingById.get(booking.showingId);
                if (booking.cancelledAt != null && showing != null) {
                    LocalDateTime startsAt = LocalDateTime.of(showing.date(), showing.time());
                    long leadMinutes = Duration.between(booking.cancelledAt, startsAt).toMinutes();
                    if (leadMinutes >= 0) {
                        metrics.cancellationLeadMinutes += leadMinutes;
                        metrics.timedCancellations++;
                        if (leadMinutes < 24 * 60) metrics.canceledWithin24Hours++;
                    }
                }
            } else {
                metrics.soldTickets += count;
            }
            metrics.discounts += booking.discount();
            for (Booking.Payment payment : booking.paymentHistory) {
                switch (payment.type()) {
                    case "CASH RECEIVED" -> metrics.cashReceived += payment.amount();
                    case "ADDITIONAL PAYMENT" -> metrics.additionalPayments += payment.amount();
                    case "CHANGE GIVEN" -> metrics.changeGiven += payment.amount();
                    case "REFUND", "CANCELLATION REFUND" -> metrics.refunds += payment.amount();
                    default -> { }
                }
            }
        }
        metrics.grossSales = metrics.cashReceived + metrics.additionalPayments - metrics.changeGiven;
        metrics.netSales = metrics.grossSales - metrics.refunds;
        metrics.netCash = metrics.netSales;
        return metrics;
    }

    private List<Booking> bookingsFor(List<MovieShowing> showings) {
        TreeSet<Long> ids = new TreeSet<>();
        for (MovieShowing showing : showings) ids.add(showing.id());
        List<Booking> selected = new ArrayList<>();
        for (Booking booking : loadedBookings) {
            if (ids.contains(booking.showingId)) selected.add(booking);
        }
        return selected;
    }

    private List<MovieShowing> filteredShowings() {
        return filterShowings(fromDateValue(), toDateValue());
    }

    private List<MovieShowing> filterShowings(LocalDate from, LocalDate to) {
        String room = (String) roomFilter.getSelectedItem();
        List<MovieShowing> result = new ArrayList<>();
        for (MovieShowing showing : loadedShowings) {
            if (showing.date().isBefore(from) || showing.date().isAfter(to)) continue;
            if (!matchesMovie(showing.title())) continue;
            if (room != null && !ALL_ROOMS.equals(room) && !room.equals(showing.room())) continue;
            result.add(showing);
        }
        result.sort(Comparator.comparing(MovieShowing::date).thenComparing(MovieShowing::time));
        return result;
    }

    private List<MovieShowing> filterShowingsWithoutDate() {
        String room = (String) roomFilter.getSelectedItem();
        List<MovieShowing> result = new ArrayList<>();
        for (MovieShowing showing : loadedShowings) {
            if (!matchesMovie(showing.title())) continue;
            if (room != null && !ALL_ROOMS.equals(room) && !room.equals(showing.room())) continue;
            result.add(showing);
        }
        return result;
    }

    private void refreshCashPage() {
        LocalDate selectedDate = cashDate.getDate();
        List<MovieShowing> cashShowings = filterShowingsWithoutDate();
        List<Booking> bookings = bookingsFor(cashShowings);
        double received = 0;
        double additional = 0;
        double change = 0;
        double refunds = 0;
        ledgerModel.setRowCount(0);
        for (Booking booking : bookings) {
            MovieShowing showing = showingById.get(booking.showingId);
            if (showing == null) continue;
            for (Booking.Payment payment : booking.paymentHistory) {
                if (!payment.time().toLocalDate().equals(selectedDate)) continue;
                String flow;
                switch (payment.type()) {
                    case "CASH RECEIVED" -> {
                        received += payment.amount();
                        flow = "IN";
                    }
                    case "ADDITIONAL PAYMENT" -> {
                        additional += payment.amount();
                        flow = "IN";
                    }
                    case "CHANGE GIVEN" -> {
                        change += payment.amount();
                        flow = "OUT";
                    }
                    case "REFUND", "CANCELLATION REFUND" -> {
                        refunds += payment.amount();
                        flow = "OUT";
                    }
                    default -> {
                        continue;
                    }
                }
                ledgerModel.addRow(new Object[]{
                        payment.time().format(DateTimeFormatter.ofPattern("h:mm:ss a")),
                        booking.reference(),
                        showing.title(),
                        DATE_FORMAT.format(showing.date()) + " " + TIME_FORMAT.format(showing.time()),
                        payment.type(),
                        flow,
                        Booking.money(payment.amount())
                });
            }
        }
        sortLedgerByTime();
        cashCards.get(0).setValue(Booking.money(received));
        cashCards.get(1).setValue(Booking.money(additional));
        cashCards.get(2).setValue(Booking.money(change));
        cashCards.get(3).setValue(Booking.money(refunds));
        cashCards.get(4).setValue(Booking.money(received + additional - change - refunds));
        updateExpectedClose(received + additional - change - refunds);
    }

    private void sortLedgerByTime() {
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < ledgerModel.getRowCount(); i++) {
            Object[] row = new Object[ledgerModel.getColumnCount()];
            for (int j = 0; j < row.length; j++) row[j] = ledgerModel.getValueAt(i, j);
            rows.add(row);
        }
        DateTimeFormatter timeFormat = DateTimeFormatter.ofPattern("h:mm:ss a");
        rows.sort(Comparator.comparing(row -> LocalTime.parse((String) row[0], timeFormat)));
        ledgerModel.setRowCount(0);
        for (Object[] row : rows) ledgerModel.addRow(row);
    }

    private void updateExpectedClose(double netCash) {
        if (syncingCashClose) return;
        Double opening = optionalAmount(openingFloatField.getText());
        Double expenses = optionalAmount(expensesField.getText());
        Double counted = optionalAmount(countedCashField.getText());
        if (opening == null || expenses == null) {
            expectedCloseLabel.setText("Expected close: enter opening float and expenses");
            varianceLabel.setText("Cash variance: —");
            return;
        }
        double expected = opening + netCash - expenses;
        expectedCloseLabel.setText("Expected close: " + Booking.money(expected));
        varianceLabel.setText(counted == null ? "Cash variance: enter counted cash"
                : "Cash variance: " + Booking.money(counted - expected));
    }

    private void installCashFieldListeners() {
        DocumentListener listener = new DocumentListener() {
            public void insertUpdate(DocumentEvent event) { refreshCashNumbers(); }
            public void removeUpdate(DocumentEvent event) { refreshCashNumbers(); }
            public void changedUpdate(DocumentEvent event) { refreshCashNumbers(); }
        };
        openingFloatField.getDocument().addDocumentListener(listener);
        expensesField.getDocument().addDocumentListener(listener);
        countedCashField.getDocument().addDocumentListener(listener);
    }

    private void refreshCashNumbers() {
        LocalDate date = cashDate.getDate();
        double netCash = cashMovement(date, filterShowingsWithoutDate());
        updateExpectedClose(netCash);
    }

    private double cashMovement(LocalDate date, List<MovieShowing> showings) {
        double movement = 0;
        for (Booking booking : bookingsFor(showings)) {
            for (Booking.Payment payment : booking.paymentHistory) {
                if (!payment.time().toLocalDate().equals(date)) continue;
                switch (payment.type()) {
                    case "CASH RECEIVED", "ADDITIONAL PAYMENT" -> movement += payment.amount();
                    case "CHANGE GIVEN", "REFUND", "CANCELLATION REFUND" -> movement -= payment.amount();
                    default -> { }
                }
            }
        }
        return movement;
    }

    private void loadCashClose() {
        if (loading) return;
        LocalDate requestedDate = cashDate.getDate();
        cashDateStatus.setText("Loading close...");
        saveCloseButton.setEnabled(false);
        new SwingWorker<Optional<DailyCashReconciliation>, Void>() {
            protected Optional<DailyCashReconciliation> doInBackground() throws Exception {
                return cashRepo.find(requestedDate);
            }

            protected void done() {
                saveCloseButton.setEnabled(true);
                if (!requestedDate.equals(cashDate.getDate())) return;
                try {
                    Optional<DailyCashReconciliation> saved = get();
                    syncingCashClose = true;
                    if (saved.isPresent()) {
                        DailyCashReconciliation close = saved.get();
                        openingFloatField.setText(String.format("%.2f", close.openingFloat()));
                        expensesField.setText(String.format("%.2f", close.cashExpenses()));
                        countedCashField.setText(String.format("%.2f", close.countedClosingCash()));
                        closeNotesField.setText(close.notes() == null ? "" : close.notes());
                        cashDateStatus.setText("Saved daily close");
                    } else {
                        openingFloatField.setText("0.00");
                        expensesField.setText("0.00");
                        countedCashField.setText("");
                        closeNotesField.setText("");
                        cashDateStatus.setText("No saved close for this date");
                    }
                    syncingCashClose = false;
                    refreshCashPage();
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    cashDateStatus.setText("Loading the daily close was interrupted.");
                } catch (ExecutionException error) {
                    syncingCashClose = false;
                    cashDateStatus.setText("Could not load daily close: " + errorMessage(error));
                }
            }
        }.execute();
    }

    private void saveCashClose() {
        LocalDate date = cashDate.getDate();
        Double opening = requiredAmount(openingFloatField.getText());
        Double expenses = requiredAmount(expensesField.getText());
        Double counted = requiredAmount(countedCashField.getText());
        if (opening == null || expenses == null || counted == null) {
            JOptionPane.showMessageDialog(this,
                    "Enter valid non-negative amounts for opening float, cash expenses, and counted closing cash.",
                    "Check cash close values", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String notes = closeNotesField.getText().trim();
        if (notes.length() > 500) {
            JOptionPane.showMessageDialog(this, "Notes must be 500 characters or fewer.",
                    "Cash close notes too long", JOptionPane.WARNING_MESSAGE);
            return;
        }
        DailyCashReconciliation close = new DailyCashReconciliation(date, opening, expenses, counted, notes);
        saveCloseButton.setEnabled(false);
        cashDateStatus.setText("Saving daily close...");
        new SwingWorker<Void, Void>() {
            protected Void doInBackground() throws Exception {
                cashRepo.save(close);
                return null;
            }

            protected void done() {
                saveCloseButton.setEnabled(true);
                try {
                    get();
                    cashDateStatus.setText("Daily close saved.");
                    refreshCashPage();
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    cashDateStatus.setText("Saving the daily close was interrupted.");
                } catch (ExecutionException error) {
                    cashDateStatus.setText("Could not save daily close: " + errorMessage(error));
                    JOptionPane.showMessageDialog(StatisticsPanel.this,
                            "Could not save the daily cash close: " + errorMessage(error),
                            "Save failed", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private Double requiredAmount(String text) {
        Double value = optionalAmount(text);
        return value != null && value >= 0 && value <= 99_999_999.99 ? value : null;
    }

    private Double optionalAmount(String text) {
        if (text == null || text.trim().isEmpty()) return null;
        try {
            double value = Double.parseDouble(text.trim().replace(",", ""));
            return Double.isFinite(value) ? value : null;
        } catch (NumberFormatException error) {
            return null;
        }
    }

    void reload() {
        loading = true;
        setReportStatus("Loading showings and booking/payment history...", false);
        refresh.setEnabled(false);
        new SwingWorker<List<MovieShowing>, Void>() {
            private List<Booking> bookings;

            protected List<MovieShowing> doInBackground() throws Exception {
                repo.loadAll();
                bookings = repo.forAllBookings();
                return MovieRepository.all();
            }

            protected void done() {
                refresh.setEnabled(true);
                loading = false;
                try {
                    loadedShowings = get();
                    loadedBookings = List.copyOf(bookings);
                    Map<Long, MovieShowing> byId = new LinkedHashMap<>();
                    for (MovieShowing showing : loadedShowings) byId.put(showing.id(), showing);
                    showingById = Map.copyOf(byId);
                    updateFilterOptions();
                    if ("ALL DATES".equals(rangePreset.getSelectedItem())) {
                        setAllShowingDatesRange(LocalDate.now());
                    }
                    renderReports();
                    loadCashClose();
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    setReportStatus("Statistics loading was interrupted.", true);
                } catch (ExecutionException error) {
                    setReportStatus("Could not load statistics: " + errorMessage(error), true);
                }
            }
        }.execute();
    }

    private void updateFilterOptions() {
        String selectedRoom = (String) roomFilter.getSelectedItem();
        TreeSet<String> movies = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        TreeSet<String> rooms = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Map<String, String> posterPaths = new LinkedHashMap<>();
        for (MovieShowing showing : loadedShowings) {
            movies.add(showing.title());
            rooms.add(showing.room());
            if (showing.coverPath() != null && !showing.coverPath().isBlank()) {
                posterPaths.putIfAbsent(showing.title(), showing.coverPath());
            }
        }
        movieTitles = List.copyOf(movies);
        moviePosterPaths = Map.copyOf(posterPaths);
        posterCache.clear();
        posterErrors.clear();
        loadedPosters.clear();
        syncingFilters = true;
        roomFilter.removeAllItems();
        roomFilter.addItem(ALL_ROOMS);
        for (String room : rooms) roomFilter.addItem(room);
        if (selectedRoom != null) roomFilter.setSelectedItem(selectedRoom);
        syncingFilters = false;
        if (selectedMovieTitle != null && !movieTitles.contains(selectedMovieTitle)) {
            selectedMovieTitle = null;
        }
        updateMovieChoices();
    }

    private void movieSearchChanged() {
        if (syncingMovieSearch) return;
        selectedMovieTitle = null;
        movieSuggestionsDismissed = false;
        clearMovieSearch.setEnabled(!movieSearch.getText().isBlank());
        movieChoicesPopup.setVisible(false);
        rebuildMovieChoices();
        movieSearchTimer.restart();
    }

    private String movieQuery() {
        return movieSearch.getText().trim().toLowerCase(java.util.Locale.ROOT);
    }

    private void prepareMovieChoicesPopup() {
        movieGallery.setTableHeader(null);
        movieGallery.setCellSelectionEnabled(true);
        movieGallery.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        movieGallery.setFocusable(false);
        movieGallery.setRowHeight(224);
        movieGallery.setIntercellSpacing(new Dimension(8, 8));
        movieGallery.setShowGrid(false);
        movieGallery.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        movieGallery.setFillsViewportHeight(true);
        movieGallery.setDefaultRenderer(Object.class, new PosterCardRenderer());
        JPanel popupContent = new JPanel(new BorderLayout(0, 4));
        popupContent.setBorder(BorderFactory.createEmptyBorder(5, 5, 5, 5));
        movieChoicesPopup.setFocusable(false);
        JPanel galleryHeader = new JPanel(new BorderLayout(8, 0));
        galleryHeader.add(new JLabel("MOVIES IN RANGE  |  Click a poster"),
                BorderLayout.CENTER);
        galleryHeader.add(galleryCountLabel, BorderLayout.EAST);
        popupContent.add(galleryHeader, BorderLayout.NORTH);
        JScrollPane galleryScroll = new JScrollPane(movieGallery,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        galleryScroll.setPreferredSize(new Dimension(540, 370));
        popupContent.add(galleryScroll, BorderLayout.CENTER);
        movieChoicesPopup.add(popupContent);
        movieGallery.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent event) {
                int row = movieGallery.rowAtPoint(event.getPoint());
                int column = movieGallery.columnAtPoint(event.getPoint());
                if (row < 0 || column < 0) return;
                Object value = movieGallery.getValueAt(row, column);
                if (value instanceof String title) selectMovie(title);
            }

            public void mouseExited(MouseEvent event) {
                hoveredMovieRow = -1;
                hoveredMovieColumn = -1;
                movieGallery.setCursor(Cursor.getDefaultCursor());
                movieGallery.repaint();
            }
        });
        movieGallery.addMouseMotionListener(new java.awt.event.MouseMotionAdapter() {
            public void mouseMoved(MouseEvent event) {
                int row = movieGallery.rowAtPoint(event.getPoint());
                int column = movieGallery.columnAtPoint(event.getPoint());
                Object value = row < 0 || column < 0 ? null : movieGallery.getValueAt(row, column);
                hoveredMovieRow = value instanceof String ? row : -1;
                hoveredMovieColumn = value instanceof String ? column : -1;
                movieGallery.setCursor(value instanceof String
                        ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
                movieGallery.repaint();
            }
        });
        movieGallery.addKeyListener(new java.awt.event.KeyAdapter() {
            public void keyPressed(java.awt.event.KeyEvent event) {
                if (event.getKeyCode() == java.awt.event.KeyEvent.VK_ENTER) {
                    int row = movieGallery.getSelectedRow();
                    int column = movieGallery.getSelectedColumn();
                    if (row < 0 || column < 0) return;
                    Object selected = movieGallery.getValueAt(row, column);
                    if (selected instanceof String title) selectMovie(title);
                } else if (event.getKeyCode() == java.awt.event.KeyEvent.VK_ESCAPE) {
                    movieSuggestionsDismissed = true;
                    movieChoicesPopup.setVisible(false);
                }
            }
        });
    }

    private void updateMovieChoices() {
        rebuildMovieChoices();
        String query = movieQuery();
        boolean hasSuggestions = !query.isEmpty() && movieGalleryModel.getRowCount() > 0;
        boolean popupAlreadyOpen = movieChoicesPopup.isVisible();
        if (hasSuggestions && !movieSuggestionsDismissed
                && (movieSearch.isFocusOwner() || popupAlreadyOpen)) {
            if (!popupAlreadyOpen) showMovieChoices();
        } else {
            movieChoicesPopup.setVisible(false);
        }
    }

    private void rebuildMovieChoices() {
        String query = movieQuery();
        List<String> matches = new ArrayList<>();
        for (String title : movieTitlesForCurrentRange()) {
            if (query.isEmpty() || title.toLowerCase(java.util.Locale.ROOT).contains(query)) matches.add(title);
        }
        int columns = Math.max(1, Math.min(3, matches.size()));
        movieGalleryModel.setColumnCount(columns);
        movieGalleryModel.setRowCount(0);
        for (int start = 0; start < matches.size(); start += columns) {
            Object[] row = new Object[columns];
            for (int column = 0; column < columns && start + column < matches.size(); column++) {
                row[column] = matches.get(start + column);
            }
            movieGalleryModel.addRow(row);
        }
        galleryCountLabel.setText(matches.size() == 1 ? "1 movie" : matches.size() + " movies");
    }

    private void toggleMovieChoices() {
        if (movieChoicesPopup.isVisible()) {
            movieSuggestionsDismissed = true;
            movieChoicesPopup.setVisible(false);
            return;
        }
        movieSuggestionsDismissed = false;
        rebuildMovieChoices();
        showMovieChoices();
    }

    private void showMovieChoices() {
        if (!movieSearch.isShowing() || movieGalleryModel.getRowCount() == 0
                || movieChoicesPopup.isVisible()) return;
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        int columns = movieGalleryModel.getColumnCount();
        int width = Math.min(560, columns * 180 + 30);
        int height = Math.min(410, movieGalleryModel.getRowCount() * movieGallery.getRowHeight() + 58);
        movieChoicesPopup.setPopupSize(Math.min(width, screen.width - 30),
                Math.min(height, screen.height - 180));
        movieChoicesPopup.show(movieSearch, 0, movieSearch.getHeight());
    }

    private void selectExactSearchIfMatched() {
        String query = movieSearch.getText().trim();
        for (String title : movieTitlesForCurrentRange()) {
            if (title.equalsIgnoreCase(query)) {
                selectMovie(title);
                return;
            }
        }
        refreshReports();
    }

    private void selectMovie(String title) {
        movieSearchTimer.stop();
        movieSuggestionsDismissed = true;
        movieChoicesPopup.setVisible(false);
        syncingMovieSearch = true;
        movieSearch.setText(title);
        syncingMovieSearch = false;
        selectedMovieTitle = title;
        clearMovieSearch.setEnabled(true);
        refreshReports();
    }

    private boolean matchesMovie(String title) {
        if (selectedMovieTitle != null) return selectedMovieTitle.equals(title);
        String query = movieQuery();
        return query.isEmpty() || title.toLowerCase(java.util.Locale.ROOT).contains(query);
    }

    private List<String> movieTitlesForCurrentRange() {
        LocalDate from = fromDateValue();
        LocalDate to = toDateValue();
        if (from.isAfter(to)) return List.of();
        String room = (String) roomFilter.getSelectedItem();
        TreeSet<String> available = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (MovieShowing showing : loadedShowings) {
            if (showing.date().isBefore(from) || showing.date().isAfter(to)) continue;
            if (room != null && !ALL_ROOMS.equals(room) && !room.equals(showing.room())) continue;
            available.add(showing.title());
        }
        return List.copyOf(available);
    }

    private void setReportStatus(String message, boolean warning) {
        reportWarning = warning;
        status.setText((warning ? "NOTICE: " : "") + message);
        applyReportStatusTheme();
    }

    private void applyReportStatusTheme() {
        boolean dark = AdminTheme.isDark();
        status.setOpaque(reportWarning);
        status.setForeground(reportWarning ? Color.WHITE
                : dark ? new Color(158, 207, 255) : new Color(37, 91, 143));
        status.setBackground(reportWarning
                ? (dark ? new Color(133, 62, 28) : new Color(177, 79, 28))
                : getBackground());
        status.setBorder(reportWarning ? BorderFactory.createEmptyBorder(5, 8, 5, 8) : null);
    }

    private LocalDate fromDateValue() { return fromDate.getDate(); }
    private LocalDate toDateValue() { return toDate.getDate(); }

    private static String errorMessage(Exception error) {
        Throwable cause = error instanceof ExecutionException && error.getCause() != null
                ? error.getCause() : error;
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }

    private static void styleTable(JTable table) {
        table.setFillsViewportHeight(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(27);
        table.getTableHeader().setReorderingAllowed(false);
    }

    private static String wrapTooltip(String text) {
        StringBuilder html = new StringBuilder("<html>");
        int lineLength = 0;
        for (int i = 0; i < text.length(); i++) {
            char character = text.charAt(i);
            if (character == '\n' || character == '\r') {
                html.append("<br>");
                lineLength = 0;
                continue;
            }
            if (lineLength >= 32 && character != ' ') {
                html.append("<br>");
                lineLength = 0;
            }
            switch (character) {
                case '&' -> html.append("&amp;");
                case '<' -> html.append("&lt;");
                case '>' -> html.append("&gt;");
                case '"' -> html.append("&quot;");
                case '\'' -> html.append("&#39;");
                default -> html.append(character);
            }
            lineLength++;
        }
        return html.append("</html>").toString();
    }

    private ImageIcon posterFor(String title) {
        if (loadedPosters.contains(title)) return posterCache.get(title);
        loadedPosters.add(title);
        String path = moviePosterPaths.get(title);
        if (path == null) return null;
        try {
            ImageIcon poster = MoviePosterStorage.load(path, 130, 155);
            if (poster == null) posterErrors.put(title, "Saved poster file is unavailable.");
            else posterCache.put(title, poster);
            return poster;
        } catch (IOException error) {
            posterErrors.put(title, "Could not load poster: " + error.getMessage());
            return null;
        }
    }

    private final class PosterCardRenderer extends JPanel implements TableCellRenderer {
        private final JLabel poster = new JLabel("", SwingConstants.CENTER);
        private final JTextArea title = new JTextArea();

        PosterCardRenderer() {
            super(new BorderLayout(3, 3));
            poster.setPreferredSize(new Dimension(150, 158));
            poster.setOpaque(true);
            poster.setFont(poster.getFont().deriveFont(Font.BOLD, 11f));
            title.setEditable(false);
            title.setFocusable(false);
            title.setLineWrap(true);
            title.setWrapStyleWord(true);
            title.setOpaque(false);
            title.setFont(title.getFont().deriveFont(Font.BOLD, 12f));
            title.setPreferredSize(new Dimension(150, 46));
            add(poster, BorderLayout.CENTER);
            add(title, BorderLayout.SOUTH);
        }

        public Component getTableCellRendererComponent(JTable table, Object value,
                                                       boolean selected, boolean focused,
                                                       int row, int column) {
            boolean dark = AdminTheme.isDark();
            Color background = dark ? new Color(28, 39, 57) : new Color(245, 248, 252);
            Color foreground = dark ? new Color(238, 243, 250) : new Color(35, 46, 60);
            if (!(value instanceof String movieTitle)) {
                setBorder(null);
                setOpaque(false);
                setBackground(null);
                poster.setIcon(null);
                poster.setText("");
                title.setText("");
                poster.setVisible(false);
                title.setVisible(false);
                setToolTipText(null);
                return this;
            }

            poster.setVisible(true);
            title.setVisible(true);
            boolean hovered = row == hoveredMovieRow && column == hoveredMovieColumn;
            Color cardBackground = selected
                    ? dark ? new Color(37, 83, 125) : new Color(208, 228, 249)
                    : background;
            Color border = selected
                    ? new Color(44, 161, 125)
                    : hovered ? new Color(54, 184, 145)
                    : dark ? new Color(77, 97, 122) : new Color(190, 202, 216);
            setOpaque(true);
            setToolTipText(wrapTooltip(movieTitle));
            setBackground(cardBackground);
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(border, selected ? 2 : 1),
                    BorderFactory.createEmptyBorder(5, 5, 5, 5)));
            title.setText(movieTitle);
            title.setForeground(foreground);
            title.setToolTipText(null);
            poster.setBackground(dark ? new Color(19, 28, 43) : new Color(230, 235, 241));
            poster.setForeground(dark ? new Color(165, 181, 204) : new Color(85, 100, 120));
            ImageIcon icon = posterFor(movieTitle);
            poster.setIcon(icon);
            if (icon != null) poster.setText("");
            else if (posterErrors.containsKey(movieTitle)) poster.setText("POSTER ERROR");
            else if (moviePosterPaths.containsKey(movieTitle)) poster.setText("UNAVAILABLE");
            else poster.setText("NO POSTER");
            poster.setToolTipText(posterErrors.get(movieTitle));
            return this;
        }
    }

    private static final class StatCard extends JPanel {
        private final JLabel heading;
        private final JLabel value = new JLabel("—", SwingConstants.CENTER);
        private final Color accent;

        StatCard(String title, String tooltip, Color accent) {
            super(new BorderLayout(4, 3));
            this.accent = accent;
            setToolTipText("<html>" + tooltip + "</html>");
            heading = new JLabel(title, SwingConstants.CENTER);
            heading.setToolTipText("<html>" + tooltip + "</html>");
            value.setToolTipText("<html>" + tooltip + "</html>");
            add(heading, BorderLayout.NORTH);
            add(value, BorderLayout.CENTER);
            applyTheme(AdminTheme.isDark());
        }

        void applyTheme(boolean dark) {
            setOpaque(true);
            setBackground(dark ? new Color(19, 31, 49) : new Color(248, 250, 255));
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(dark ? accent : accent.darker(), 2, true),
                    BorderFactory.createEmptyBorder(7, 7, 7, 7)));
            heading.setFont(heading.getFont().deriveFont(Font.BOLD, 11.5f));
            heading.setForeground(dark ? accent.brighter() : accent.darker());
            value.setFont(value.getFont().deriveFont(Font.BOLD, 18f));
            value.setForeground(dark ? accent.brighter() : accent.darker());
        }

        void setValue(String text) { value.setText(text); }
    }

    private static final class TicketMix {
        int active;
        int canceled;
        double discount;
    }

    private static final class ReportMetrics {
        int bookingCount;
        int canceledBookings;
        int soldTickets;
        int canceledTickets;
        int canceledWithin24Hours;
        int timedCancellations;
        long cancellationLeadMinutes;
        double cashReceived;
        double additionalPayments;
        double changeGiven;
        double grossSales;
        double refunds;
        double netSales;
        double netCash;
        double discounts;
    }

    private enum TrendGranularity {
        DAY, MONTH, YEAR
    }

    private static final class SalesTrendChart extends JPanel {
        private Map<LocalDate, Double> values = Map.of();
        private TrendGranularity granularity = TrendGranularity.DAY;
        private LocalDate rangeFrom;
        private LocalDate rangeTo;

        SalesTrendChart() {
            setToolTipText("Net ticket sales per showing date: gross ticket sales less refunds.");
        }

        void setValues(Map<LocalDate, Double> values, TrendGranularity granularity,
                       LocalDate rangeFrom, LocalDate rangeTo) {
            List<LocalDate> dates = new ArrayList<>(values.keySet());
            dates.sort(Comparator.naturalOrder());
            if (dates.size() > 14) dates = dates.subList(dates.size() - 14, dates.size());
            Map<LocalDate, Double> latest = new LinkedHashMap<>();
            for (LocalDate date : dates) latest.put(date, values.get(date));
            this.values = latest;
            this.granularity = granularity;
            this.rangeFrom = rangeFrom;
            this.rangeTo = rangeTo;
            repaint();
        }

        public String getToolTipText(MouseEvent event) {
            int left = 58;
            int right = 18;
            int width = getWidth() - left - right;
            if (values.isEmpty() || width <= 0) return null;
            int gap = 7;
            int barWidth = Math.max(8, (width - gap * (values.size() - 1)) / values.size());
            int chartX = event.getX() - left;
            int slotWidth = barWidth + gap;
            if (chartX < 0) return null;
            int index = chartX / slotWidth;
            if (index >= values.size() || chartX % slotWidth >= barWidth) return null;
            Map.Entry<LocalDate, Double> value = new ArrayList<>(values.entrySet()).get(index);
            return "<html>" + tooltipPeriodLabel(value.getKey()) + "<br>Net sales: "
                    + Booking.money(value.getValue()) + "</html>";
        }

        private String tooltipPeriodLabel(LocalDate date) {
            if (granularity != TrendGranularity.MONTH) return periodLabel(date);
            YearMonth month = YearMonth.from(date);
            LocalDate firstVisibleDay = month.equals(YearMonth.from(rangeFrom))
                    ? rangeFrom : month.atDay(1);
            LocalDate lastVisibleDay = month.equals(YearMonth.from(rangeTo))
                    ? rangeTo : month.atEndOfMonth();
            if (firstVisibleDay.equals(lastVisibleDay)) return DATE_FORMAT.format(firstVisibleDay);
            return DATE_FORMAT.format(firstVisibleDay) + " to " + DATE_FORMAT.format(lastVisibleDay);
        }

        private String periodLabel(LocalDate date) {
            return switch (granularity) {
                case DAY -> DATE_FORMAT.format(date);
                case MONTH -> monthLabel(date);
                case YEAR -> Integer.toString(date.getYear());
            };
        }

        private String monthLabel(LocalDate date) {
            YearMonth month = YearMonth.from(date);
            LocalDate firstVisibleDay = month.equals(YearMonth.from(rangeFrom))
                    ? rangeFrom : month.atDay(1);
            LocalDate lastVisibleDay = month.equals(YearMonth.from(rangeTo))
                    ? rangeTo : month.atEndOfMonth();
            if (firstVisibleDay.equals(month.atDay(1))
                    && lastVisibleDay.equals(month.atEndOfMonth())) {
                return date.format(DateTimeFormatter.ofPattern("MMM yyyy"));
            }
            return firstVisibleDay.format(DateTimeFormatter.ofPattern("MMM d"))
                    + "-" + lastVisibleDay.format(DateTimeFormatter.ofPattern("d"));
        }

        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int left = 58;
                int right = 18;
                int top = 14;
                int bottom = 36;
                int width = getWidth() - left - right;
                int height = getHeight() - top - bottom;
                g.setColor(new Color(135, 145, 160));
                g.drawLine(left, top + height, left + width, top + height);
                if (values.isEmpty() || width <= 0 || height <= 0) {
                    g.drawString("No showing sales in this date range.", left + 10, top + 24);
                    return;
                }
                double max = Math.max(1, values.values().stream().mapToDouble(Double::doubleValue).max().orElse(1));
                int gap = 7;
                int barWidth = Math.max(8, (width - gap * (values.size() - 1)) / values.size());
                int index = 0;
                for (Map.Entry<LocalDate, Double> entry : values.entrySet()) {
                    int x = left + index * (barWidth + gap);
                    int barHeight = (int) Math.round(height * entry.getValue() / max);
                    int y = top + height - barHeight;
                    g.setColor(new Color(36, 155, 112));
                    g.fillRoundRect(x, y, barWidth, Math.max(2, barHeight), 5, 5);
                    g.setColor(getForeground());
                    g.setFont(getFont().deriveFont(9f));
                    String label = periodLabel(entry.getKey());
                    g.drawString(label, x, top + height + 17);
                    index++;
                }
            } finally {
                g.dispose();
            }
        }
    }
}
