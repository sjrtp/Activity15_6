import javax.swing.*;
import javax.swing.event.ListSelectionEvent;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

final class BookingManagementPanel extends JPanel {
    private final Window owner;
    private final MySqlBookingRepository repo;
    private final Runnable onUpdated;
    private final JComboBox<String> movieSelect = new JComboBox<>();
    private final JComboBox<java.time.LocalDate> dateSelect = new JComboBox<>();
    private final JComboBox<MovieShowing> timeSelect = new JComboBox<>();
    private final List<MovieShowing> allMovies = new ArrayList<>();
    private final JLabel status = new JLabel("Select a movie showing to view its occupied seats.");
    private final JLabel empty = new JLabel("Select a movie showing first.", SwingConstants.CENTER);
    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{"Booking ID", "Seats", "Ticket type", "Status", "Total", "Last payment", "Last adjustment"}, 0) {
        public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable table = new JTable(model);
    private final JPanel seatGrid = new JPanel(new GridLayout(Cinema3D.ROWS, Cinema3D.COLS, 2, 2));
    private final JButton[][] seatButtons = new JButton[Cinema3D.ROWS][Cinema3D.COLS];
    private final JPanel content = new JPanel(new BorderLayout(8, 8));
    private final Btn refresh = new Btn("REFRESH", new Color(90, 90, 120));
    private final Btn editSeats = new Btn("CHANGE SEATS", new Color(60, 110, 190));
    private final Btn editType = new Btn("CHANGE TICKET TYPE", new Color(60, 110, 190));
    private final Btn cancel = new Btn("CANCEL BOOKING", new Color(180, 65, 75));
    private final List<Booking> bookings = new ArrayList<>();
    private MovieShowing showing;
    private Booking selectedBooking;
    private boolean loadingMovies;

    BookingManagementPanel(Window owner, MySqlBookingRepository repo, Runnable onUpdated) {
        super(new BorderLayout(0, 10));
        this.owner = owner;
        this.repo = repo;
        this.onUpdated = onUpdated;
        setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));

        JPanel selection = new JPanel(new BorderLayout(10, 0));
        selection.add(new JLabel("MOVIE SHOWING"), BorderLayout.WEST);
        JPanel selectors = new JPanel(new GridLayout(1, 3, 8, 0));
        selectors.add(movieSelect);
        selectors.add(dateSelect);
        selectors.add(timeSelect);
        selection.add(selectors, BorderLayout.CENTER);
        selection.add(refresh, BorderLayout.EAST);

        for (int row = 0; row < Cinema3D.ROWS; row++) {
            for (int col = 0; col < Cinema3D.COLS; col++) {
                JButton seat = new JButton(Booking.label(row, col));
                seat.setFont(new Font("SansSerif", Font.PLAIN, 9));
                seat.setMargin(new Insets(1, 1, 1, 1));
                seat.setOpaque(true);
                seat.putClientProperty(AdminTheme.BOOKING_SEAT_BUTTON, true);
                seat.setForeground(Color.WHITE);
                seat.setFocusable(false);
                int seatRow = row;
                int seatCol = col;
                seat.addActionListener(e -> selectSeatBooking(seatRow, seatCol));
                seatButtons[row][col] = seat;
                seatGrid.add(seat);
            }
        }
        seatGrid.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        JScrollPane map = new JScrollPane(seatGrid);
        map.setPreferredSize(new Dimension(990, 285));

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(model);
        sorter.setComparator(0, (first, second) -> {
            int a = bookingIdNumber(first);
            int b = bookingIdNumber(second);
            return Integer.compare(a, b);
        });
        sorter.setComparator(4, (first, second) ->
                moneyNumber(first).compareTo(moneyNumber(second)));
        sorter.setComparator(5, (first, second) ->
                moneyNumber(first).compareTo(moneyNumber(second)));
        table.setRowSorter(sorter);
        JScrollPane bookingList = new JScrollPane(table);
        bookingList.setPreferredSize(new Dimension(990, 190));
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, map, bookingList);
        split.setResizeWeight(0.58);
        split.setBorder(null);
        content.add(split, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.add(editSeats);
        actions.add(editType);
        actions.add(cancel);
        JPanel bottom = new JPanel(new BorderLayout(0, 8));
        bottom.add(actions, BorderLayout.NORTH);
        bottom.add(status, BorderLayout.SOUTH);

        JPanel center = new JPanel(new BorderLayout(0, 8));
        center.add(empty, BorderLayout.NORTH);
        center.add(content, BorderLayout.CENTER);
        add(selection, BorderLayout.NORTH);
        add(center, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);
        content.setVisible(false);

        movieSelect.addActionListener(e -> loadMovieDates());
        dateSelect.addActionListener(e -> loadMovieTimes());
        timeSelect.addActionListener(e -> {
            if (loadingMovies) return;
            showing = (MovieShowing) timeSelect.getSelectedItem();
            selectedBooking = null;
            updateActions();
            if (showing == null) {
                empty.setVisible(true);
                content.setVisible(false);
                status.setText("Select a movie date and time to view occupied seats.");
                clearBookings();
            } else {
                empty.setVisible(false);
                content.setVisible(true);
                reloadBookings();
            }
        });
        refresh.addActionListener(e -> reloadBookings());
        table.getSelectionModel().addListSelectionListener(this::bookingSelected);
        table.addMouseListener(new MouseAdapter() {
            public void mousePressed(MouseEvent event) {
                int row = table.rowAtPoint(event.getPoint());
                if (row < 0) table.clearSelection();
            }
        });
        table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke("ESCAPE"), "clearBookingSelection");
        table.getActionMap().put("clearBookingSelection", new AbstractAction() {
            public void actionPerformed(java.awt.event.ActionEvent event) {
                table.clearSelection();
            }
        });
        editSeats.addActionListener(e -> changeSeats());
        editType.addActionListener(e -> changeTicketType());
        cancel.addActionListener(e -> cancelBooking());
        updateActions();
    }

    void setMovies(List<MovieShowing> movies) {
        loadingMovies = true;
        allMovies.clear();
        allMovies.addAll(movies);
        movieSelect.removeAllItems();
        java.util.LinkedHashSet<String> titles = new java.util.LinkedHashSet<>();
        for (MovieShowing movie : movies) titles.add(movie.title());
        for (String title : titles) movieSelect.addItem(title);
        movieSelect.setSelectedIndex(-1);
        dateSelect.removeAllItems();
        timeSelect.removeAllItems();
        showing = null;
        loadingMovies = false;
        selectedBooking = null;
        clearBookings();
        empty.setVisible(true);
        content.setVisible(false);
        status.setText(movies.isEmpty()
                ? "No movie schedules are available."
                : "Select a movie showing to view its occupied seats.");
        updateActions();
    }

    void showShowing(MovieShowing target) {
        boolean available = allMovies.stream().anyMatch(movie -> movie.id() == target.id());
        if (!available) {
            status.setText("That showing is no longer available in Manage Bookings.");
            return;
        }

        loadingMovies = true;
        movieSelect.setSelectedItem(target.title());
        loadingMovies = false;
        loadMovieDates();

        loadingMovies = true;
        dateSelect.setSelectedItem(target.date());
        loadingMovies = false;
        loadMovieTimes();

        for (int index = 0; index < timeSelect.getItemCount(); index++) {
            if (timeSelect.getItemAt(index).id() == target.id()) {
                timeSelect.setSelectedIndex(index);
                return;
            }
        }
        status.setText("The selected showing could not be opened in Manage Bookings.");
    }

    private void loadMovieDates() {
        if (loadingMovies) return;
        loadingMovies = true;
        dateSelect.removeAllItems();
        timeSelect.removeAllItems();
        String title = (String) movieSelect.getSelectedItem();
        java.util.LinkedHashSet<java.time.LocalDate> dates = new java.util.LinkedHashSet<>();
        if (title != null) {
            for (MovieShowing movie : allMovies) {
                if (movie.title().equals(title)) dates.add(movie.date());
            }
        }
        java.util.List<java.time.LocalDate> sorted = new java.util.ArrayList<>(dates);
        sorted.sort(java.time.LocalDate::compareTo);
        for (java.time.LocalDate date : sorted) dateSelect.addItem(date);
        dateSelect.setSelectedIndex(-1);
        loadingMovies = false;
        showing = null;
        clearBookings();
        status.setText(title == null
                ? "Select a movie, date, and time."
                : "Select a date for " + title + ".");
    }

    private void loadMovieTimes() {
        if (loadingMovies) return;
        loadingMovies = true;
        timeSelect.removeAllItems();
        String title = (String) movieSelect.getSelectedItem();
        java.time.LocalDate date = (java.time.LocalDate) dateSelect.getSelectedItem();
        java.util.List<MovieShowing> times = new java.util.ArrayList<>();
        if (title != null && date != null) {
            for (MovieShowing movie : allMovies) {
                if (movie.title().equals(title) && movie.date().equals(date)) times.add(movie);
            }
        }
        times.sort((a, b) -> a.time().compareTo(b.time()));
        for (MovieShowing movie : times) timeSelect.addItem(movie);
        timeSelect.setRenderer(new DefaultListCellRenderer() {
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                           boolean selected, boolean focused) {
                String text = "";
                if (value instanceof MovieShowing movie) {
                    text = java.time.format.DateTimeFormatter
                            .ofPattern("h:mm a").format(movie.time()) + " - "
                            + java.time.format.DateTimeFormatter
                            .ofPattern("h:mm a").format(movie.endAt().toLocalTime())
                            + "  |  " + movie.room();
                }
                return super.getListCellRendererComponent(list, text, index, selected, focused);
            }
        });
        timeSelect.setSelectedIndex(-1);
        loadingMovies = false;
        showing = null;
        clearBookings();
        status.setText(date == null
                ? "Select a date and time."
                : "Select a time for " + java.time.format.DateTimeFormatter
                .ofPattern("EEEE, MMMM d, yyyy").format(date) + ".");
    }

    private void reloadBookings() {
        if (showing == null) return;
        MovieShowing selected = showing;
        selectedBooking = null;
        updateActions();
        status.setText("Loading bookings...");
        refresh.setEnabled(false);
        new SwingWorker<List<Booking>, Void>() {
            protected List<Booking> doInBackground() throws Exception {
                repo.loadAll();
                return repo.forShowing(selected.id());
            }

            protected void done() {
                refresh.setEnabled(true);
                if (showing == null || showing.id() != selected.id()) return;
                try {
                    renderBookings(get());
                    status.setText(bookings.size() + " bookings for this showing.");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    status.setText("Booking loading was interrupted.");
                } catch (java.util.concurrent.ExecutionException e) {
                    status.setText("Could not load bookings: " + errorMessage(e));
                }
            }
        }.execute();
    }

    private void renderBookings(List<Booking> loaded) {
        bookings.clear();
        bookings.addAll(loaded);
        selectedBooking = null;
        model.setRowCount(0);
        for (Booking booking : bookings) {
            Booking.Payment lastPayment = booking.lastPayment();
            Booking.Payment lastAdjustment = booking.lastAdjustment();
            String adjustment = lastAdjustment == null ? "-"
                    : (lastAdjustment.type().equals("REFUND") ? "Refunded " : "Collected ")
                    + Booking.money(lastAdjustment.amount());
            model.addRow(new Object[]{booking.reference(), booking.seat(), booking.ticketSummary(),
                    booking.cancelled ? "CANCELLED" : "ACTIVE",
                    Booking.money(booking.total()), lastPayment == null ? "—" : Booking.money(lastPayment.amount()),
                    adjustment});
        }
        updateSeatButtons();
        updateActions();
    }

    private void clearBookings() {
        bookings.clear();
        selectedBooking = null;
        model.setRowCount(0);
        updateSeatButtons();
        updateActions();
    }

    private void bookingSelected(ListSelectionEvent event) {
        if (event.getValueIsAdjusting()) return;
        int viewRow = table.getSelectedRow();
        int row = viewRow < 0 ? -1 : table.convertRowIndexToModel(viewRow);
        selectedBooking = row < 0 || row >= bookings.size() ? null : bookings.get(row);
        updateSeatButtons();
        updateActions();
    }

    private void selectSeatBooking(int row, int col) {
        if (showing == null) return;
        for (int index = 0; index < bookings.size(); index++) {
            Booking booking = bookings.get(index);
            if (booking.cancelled || booking.showingId != showing.id()
                    || !booking.hasSeat(row, col)) continue;
            int viewIndex = table.convertRowIndexToView(index);
            if (viewIndex >= 0) {
                table.setRowSelectionInterval(viewIndex, viewIndex);
                table.scrollRectToVisible(table.getCellRect(viewIndex, 0, true));
            }
            return;
        }
        status.setText("Seat " + Booking.label(row, col) + " is available.");
    }

    private Booking bookingForSeat(int row, int col) {
        if (showing == null) return null;
        for (Booking booking : bookings) {
            if (!booking.cancelled && booking.showingId == showing.id()
                    && booking.hasSeat(row, col)) return booking;
        }
        return null;
    }

    private void updateSeatButtons() {
        for (int row = 0; row < Cinema3D.ROWS; row++) {
            for (int col = 0; col < Cinema3D.COLS; col++) {
                JButton button = seatButtons[row][col];
                Booking booking = bookingForSeat(row, col);
                boolean selected = booking != null && selectedBooking != null
                        && booking.id == selectedBooking.id;
                button.setBackground(selected ? new Color(226, 172, 44)
                        : booking == null ? new Color(40, 145, 95) : new Color(180, 60, 70));
                button.setForeground(selected ? new Color(37, 29, 13) : Color.WHITE);
                button.setToolTipText(booking == null ? "Available seat"
                        : "Occupied by " + booking.reference());
                button.setEnabled(showing != null);
            }
        }
    }

    private void updateActions() {
        boolean ended = showing != null && showing.endAt() != null
                && !showing.endAt().isAfter(LocalDateTime.now());
        boolean enabled = showing != null && !ended
                && selectedBooking != null && !selectedBooking.cancelled;
        editSeats.setEnabled(enabled);
        editType.setEnabled(enabled);
        cancel.setEnabled(enabled);
        refresh.setEnabled(showing != null);
        if (ended && selectedBooking != null) {
            status.setText("This showing has ended. Booking changes are locked.");
        }
    }

    private void changeSeats() {
        if (selectedBooking == null || showing == null) return;
        if (showingEnded()) return;
        new SeatChangeDialog(owner, showing, selectedBooking, repo, this::afterUpdate).setVisible(true);
    }

    private void changeTicketType() {
        if (selectedBooking == null || showing == null) return;
        if (showingEnded()) return;
        Ticket oldType = selectedBooking.ticket;
        Ticket newType = (Ticket) JOptionPane.showInputDialog(this, "Choose the replacement ticket type:",
                "Change ticket type", JOptionPane.PLAIN_MESSAGE, null, Ticket.ALL, oldType);
        if (newType == null || newType == oldType) return;

        double newTotal = newType.total(selectedBooking.price());
        if (!confirmAdjustment(selectedBooking.total(), newTotal)) return;
        MovieShowing selectedShowing = showing;
        Booking updated = new Booking(selectedShowing.id(), selectedBooking.seats, newType,
                selectedBooking.paid, selectedBooking.price());
        updated.id = selectedBooking.id;
        updated.paymentHistory.addAll(selectedBooking.paymentHistory);
        updated.recordAdjustment(newTotal - selectedBooking.total());
        setActionsEnabled(false);
        status.setText("Updating ticket type...");
        new SwingWorker<Void, Void>() {
            protected Void doInBackground() {
                repo.save(updated);
                return null;
            }

            protected void done() {
                try {
                    get();
                    afterUpdate();
                    new TicketDialog(owner, updated, selectedShowing).setVisible(true);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    status.setText("Ticket update was interrupted.");
                    updateActions();
                } catch (java.util.concurrent.ExecutionException e) {
                    showError(e);
                }
            }
        }.execute();
    }

    private boolean confirmAdjustment(double oldTotal, double newTotal) {
        double difference = newTotal - oldTotal;
        String adjustment = Math.abs(difference) < 0.005
                ? "No cash adjustment is needed."
                : difference > 0
                ? "Collect " + Booking.money(difference) + " from the customer."
                : "Refund " + Booking.money(-difference) + " to the customer.";
        int answer = JOptionPane.showConfirmDialog(this,
                adjustment + "\nConfirm the cash adjustment is settled and save the updated booking?",
                "Settle price difference", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        return answer == JOptionPane.YES_OPTION;
    }

    private void cancelBooking() {
        if (selectedBooking == null) return;
        if (showingEnded()) return;
        if (selectedBooking.cancelled) {
            status.setText("This booking is already cancelled.");
            return;
        }
        Booking cancelled = selectedBooking;
        int answer = JOptionPane.showConfirmDialog(this,
                "Cancel booking " + cancelled.reference() + " and refund "
                        + Booking.money(cancelled.total()) + " in cash?",
                "Cancel booking", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) return;
        setActionsEnabled(false);
        status.setText("Cancelling booking...");
        new SwingWorker<Void, Void>() {
            protected Void doInBackground() {
                repo.remove(cancelled.id);
                return null;
            }

            protected void done() {
                try {
                    get();
                    selectedBooking = null;
                    afterUpdate();
                    int printReceipt = JOptionPane.showConfirmDialog(BookingManagementPanel.this,
                            "Booking " + cancelled.reference() + " was cancelled and the cash refund of "
                                    + Booking.money(cancelled.total()) + " was recorded.\n\n"
                                    + "Would you like to print a refund receipt?",
                            "Print refund receipt", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
                    if (printReceipt == JOptionPane.YES_OPTION) {
                        printRefundReceipt(cancelled, showing);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    status.setText("Booking cancellation was interrupted.");
                    updateActions();
                } catch (java.util.concurrent.ExecutionException e) {
                    showError(e);
                }
            }
        }.execute();
    }

    private void printRefundReceipt(Booking booking, MovieShowing movie) {
        new TicketDialog(owner, "Refund Receipt Printing", "refund receipt",
                refundReceiptText(booking, movie)).setVisible(true);
    }

    private String refundReceiptText(Booking booking, MovieShowing movie) {
        int width = 40;
        StringBuilder text = new StringBuilder();
        String rule = "=".repeat(width);
        text.append(rule).append('\n');
        appendCentered(text, "CINEMA RESERVATION", width);
        appendCentered(text, "REFUND RECEIPT", width);
        text.append(rule).append('\n');
        appendReceiptField(text, "RECEIPT REF", "RF-" + booking.reference(), width);
        appendReceiptField(text, "ISSUED",
                DateTimeFormatter.ofPattern("MMM d, yyyy h:mm a", java.util.Locale.ENGLISH)
                        .format(LocalDateTime.now()), width);
        appendReceiptField(text, "BOOKING ID", booking.reference(), width);
        text.append("-".repeat(width)).append('\n');

        if (movie != null) {
            appendReceiptField(text, "MOVIE", movie.title(), width);
            appendReceiptField(text, "SHOW DATE",
                    DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", java.util.Locale.ENGLISH)
                            .format(movie.date()), width);
            String showTime = DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH)
                    .format(movie.time());
            if (movie.endAt() != null) {
                showTime += " - " + DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH)
                        .format(movie.endAt().toLocalTime());
            }
            appendReceiptField(text, "SHOW TIME", showTime, width);
            appendReceiptField(text, "CINEMA ROOM", movie.room(), width);
        }
        text.append("-".repeat(width)).append('\n');
        appendReceiptField(text, "TICKET TYPE", booking.ticketSummary(), width);
        appendReceiptField(text, "CANCELLED SEATS (" + booking.ticketCount() + ")",
                booking.seat(), width);
        text.append("-".repeat(width)).append('\n');
        appendReceiptField(text, "ORIGINAL TOTAL", Booking.money(booking.total()), width);
        appendReceiptField(text, "REFUND METHOD", "CASH", width);
        appendReceiptField(text, "REFUND AMOUNT", Booking.money(booking.total()), width);
        appendReceiptField(text, "STATUS", "REFUND RECORDED", width);
        text.append(rule).append('\n');
        appendCentered(text, "CASH REFUND CONFIRMED", width);
        appendCentered(text, "Retain this receipt for your records.", width);
        appendCentered(text, "No electronic payment was processed.", width);
        text.append(rule).append('\n');
        return text.toString();
    }

    private void appendReceiptField(StringBuilder text, String label, String value, int width) {
        String line = label + ": " + value;
        while (line.length() > width) {
            int breakAt = line.lastIndexOf(' ', width);
            if (breakAt <= 0) breakAt = width;
            text.append(line, 0, breakAt).append('\n');
            line = "  " + line.substring(breakAt).trim();
        }
        text.append(line).append('\n');
    }

    private void appendCentered(StringBuilder text, String value, int width) {
        int padding = Math.max(0, (width - value.length()) / 2);
        text.append(" ".repeat(padding)).append(value).append('\n');
    }

    private boolean showingEnded() {
        if (showing != null && showing.endAt() != null
                && !showing.endAt().isAfter(LocalDateTime.now())) {
            status.setText("This showing has ended. Booking changes are locked.");
            return true;
        }
        return false;
    }

    private void afterUpdate() {
        onUpdated.run();
        reloadBookings();
    }

    private void showError(java.util.concurrent.ExecutionException error) {
        Throwable cause = error.getCause();
        String message = cause == null ? error.getMessage() : cause.getMessage();
        JOptionPane.showMessageDialog(this, message, "Booking update failed",
                JOptionPane.ERROR_MESSAGE);
        updateActions();
    }

    private void setActionsEnabled(boolean enabled) {
        editSeats.setEnabled(enabled);
        editType.setEnabled(enabled);
        cancel.setEnabled(enabled);
        refresh.setEnabled(enabled && showing != null);
    }

    private String errorMessage(java.util.concurrent.ExecutionException error) {
        Throwable cause = error.getCause();
        String message = cause == null ? error.getMessage() : cause.getMessage();
        return message == null || message.isBlank() ? "Check the database connection." : message;
    }

    private int bookingIdNumber(Object value) {
        String text = value == null ? "" : value.toString();
        int dash = text.lastIndexOf('-');
        String digits = dash >= 0 ? text.substring(dash + 1) : text;
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private Double moneyNumber(Object value) {
        String text = value == null ? "" : value.toString();
        String digits = text.replaceAll("[^0-9.]", "");
        try {
            return Double.parseDouble(digits);
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }
}
