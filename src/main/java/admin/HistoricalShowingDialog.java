import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class HistoricalShowingDialog extends JDialog {
    private final Cinema3D seatMap;
    private final JToggleButton viewToggle = new JToggleButton("3D PREVIEW");
    private final JToggleButton allSeats = new JToggleButton("ALL");
    private final JToggleButton occupiedSeats = new JToggleButton("OCCUPIED");
    private final JToggleButton availableSeats = new JToggleButton("AVAILABLE");
    private final DefaultTableModel seatModel = new DefaultTableModel(
            new String[]{"Seat", "Total paid"}, 0) {
        public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JLabel sold = new JLabel();
    private final MySqlBookingRepository repository;
    private final MovieShowing showing;
    private Timer liveTimer;

    HistoricalShowingDialog(Window owner, MovieShowing showing,
                            MySqlBookingRepository repo, List<Booking> bookings) {
        super(owner, "Showing - " + showing.title(), Dialog.ModalityType.APPLICATION_MODAL);
        this.repository = repo;
        this.showing = showing;
        WindowSizing.fit(this, owner, new Dimension(1280, 820), new Dimension(1120, 700));
        setLayout(new BorderLayout(8, 8));

        repo.setShowing(showing.id());
        seatMap = new Cinema3D(repo);
        seatMap.locked = true;
        seatMap.readOnlyHistory = true;
        seatMap.wideSeatSpacing = true;
        seatMap.selectedSeatsPanel.setVisible(false);
        seatMap.setPreferredSize(new Dimension(760, 610));

        JPanel header = new JPanel(new BorderLayout(10, 0));
        String date = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy").format(showing.date());
        String time = DateTimeFormatter.ofPattern("h:mm a").format(showing.time())
                + " - " + DateTimeFormatter.ofPattern("h:mm a").format(showing.endAt().toLocalTime());
        JLabel details = new JLabel(showing.title() + "  |  " + date + "  |  " + time
                + "  |  " + showing.room());
        details.setToolTipText(showing.title() + "  |  " + date + "  |  " + time
                + "  |  " + showing.room());
        details.addComponentListener(new java.awt.event.ComponentAdapter() {
            public void componentResized(java.awt.event.ComponentEvent event) {
                JLabel label = details;
                Font font = label.getFont();
                FontMetrics metrics = label.getFontMetrics(font);
                String fullText = showing.title() + "  |  " + date + "  |  " + time
                        + "  |  " + showing.room();
                label.setText(shortText(fullText, metrics, Math.max(180, label.getWidth())));
            }
        });
        header.add(details, BorderLayout.CENTER);
        JPanel viewButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        viewButtons.setOpaque(false);
        viewToggle.setPreferredSize(new Dimension(130, 36));
        viewToggle.setFocusPainted(false);
        viewButtons.add(viewToggle);

        JPanel seatFilter = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
        seatFilter.setOpaque(false);
        allSeats.setSelected(true);
        for (JToggleButton filterButton :
                new JToggleButton[]{allSeats, occupiedSeats, availableSeats}) {
            filterButton.setPreferredSize(new Dimension(filterButton == allSeats ? 58 : 96, 36));
            filterButton.setFocusPainted(false);
            seatFilter.add(filterButton);
        }
        viewButtons.add(seatFilter);
        header.add(viewButtons, BorderLayout.EAST);

        JPanel side = buildSidePanel(showing, bookings);
        JPanel center = new JPanel(new BorderLayout(8, 8));
        center.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        center.add(header, BorderLayout.NORTH);
        center.add(seatMap, BorderLayout.CENTER);
        add(center, BorderLayout.CENTER);
        add(side, BorderLayout.EAST);

        viewToggle.addActionListener(e -> {
            if (viewToggle.isSelected()) {
                viewToggle.setText("2D SEAT MAP");
                seatMap.show3DOverview();
            } else {
                viewToggle.setText("3D PREVIEW");
                seatMap.returnTo2D();
            }
        });
        allSeats.addActionListener(e -> selectSeatFilter(allSeats));
        occupiedSeats.addActionListener(e -> selectSeatFilter(occupiedSeats));
        availableSeats.addActionListener(e -> selectSeatFilter(availableSeats));
        Btn close = new Btn("CLOSE", new Color(90, 90, 120));
        close.addActionListener(e -> dispose());
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        footer.add(close);
        add(footer, BorderLayout.SOUTH);

        AdminTheme.apply(this);
        styleSeatFilter();

        addWindowListener(new java.awt.event.WindowAdapter() {
            public void windowClosed(java.awt.event.WindowEvent e) {
                if (liveTimer != null) liveTimer.stop();
                seatMap.stopAnimations();
                repo.setShowing(-1);
            }
        });
        if (showing.endAt() != null && showing.endAt().isAfter(java.time.LocalDateTime.now())) {
            liveTimer = new Timer(5000, e -> refreshLiveBookings());
            liveTimer.start();
        }
    }

    private void refreshLiveBookings() {
        new SwingWorker<List<Booking>, Void>() {
            protected List<Booking> doInBackground() throws Exception {
                repository.loadAll();
                return repository.forShowing(showing.id());
            }
            protected void done() {
                try {
                    List<Booking> bookings = get();
                    updateSideSeats(showing, bookings);
                    seatMap.repaint();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (java.util.concurrent.ExecutionException ignored) {
                    // Keep the last seat view if MySQL is temporarily unavailable.
                }
            }
        }.execute();
    }

    private void selectSeatFilter(JToggleButton selected) {
        allSeats.setSelected(selected == allSeats);
        occupiedSeats.setSelected(selected == occupiedSeats);
        availableSeats.setSelected(selected == availableSeats);
        seatMap.seatVisibilityMode = selected == allSeats
                ? Cinema3D.SHOW_ALL_SEATS
                : selected == occupiedSeats
                ? Cinema3D.SHOW_OCCUPIED_SEATS
                : Cinema3D.SHOW_AVAILABLE_SEATS;
        styleSeatFilter();
        seatMap.repaint();
    }

    private void styleSeatFilter() {
        styleFilterButton(allSeats);
        styleFilterButton(occupiedSeats);
        styleFilterButton(availableSeats);
        viewToggle.setBackground(AdminTheme.isDark() ? new Color(21, 31, 48) : Color.WHITE);
        viewToggle.setForeground(AdminTheme.isDark()
                ? new Color(245, 248, 255) : new Color(31, 42, 58));
        viewToggle.setOpaque(true);
        viewToggle.setContentAreaFilled(true);
        viewToggle.setBorder(BorderFactory.createLineBorder(
                AdminTheme.isDark() ? new Color(95, 125, 165) : new Color(180, 190, 202)));
    }

    private static String shortText(String text, FontMetrics metrics, int width) {
        if (metrics.stringWidth(text) <= width) return text;
        String ellipsis = "...";
        int ellipsisWidth = metrics.stringWidth(ellipsis);
        int end = text.length();
        while (end > 0
                && metrics.stringWidth(text.substring(0, end)) + ellipsisWidth > width) {
            end--;
        }
        return text.substring(0, end).trim() + ellipsis;
    }

    private void styleFilterButton(JToggleButton button) {
        boolean selected = button.isSelected();
        button.setOpaque(true);
        button.setBackground(selected
                ? AdminTheme.isDark() ? new Color(39, 93, 154) : new Color(45, 105, 170)
                : AdminTheme.isDark() ? new Color(21, 31, 48) : new Color(228, 235, 243));
        button.setForeground(selected || AdminTheme.isDark()
                ? new Color(245, 248, 255) : new Color(31, 42, 58));
    }

    private JPanel buildSidePanel(MovieShowing showing, List<Booking> bookings) {
        updateSideSeats(showing, bookings);
        JPanel side = new JPanel(new BorderLayout(8, 8));
        side.setPreferredSize(new Dimension(220, 610));
        side.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        sold.setFont(new Font("SansSerif", Font.BOLD, 14));
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(sold, BorderLayout.NORTH);
        side.add(top, BorderLayout.NORTH);

        JTable topSeats = new JTable(seatModel);
        topSeats.setFillsViewportHeight(true);
        topSeats.setRowHeight(26);
        topSeats.getTableHeader().setFont(new Font("SansSerif", Font.BOLD, 11));
        topSeats.setFont(new Font("SansSerif", Font.BOLD, 12));
        JScrollPane scroll = new JScrollPane(topSeats);
        scroll.setBorder(BorderFactory.createLineBorder(
                AdminTheme.isDark() ? new Color(95, 125, 165) : new Color(180, 190, 202)));
        side.add(scroll, BorderLayout.CENTER);
        return side;
    }

    private void updateSideSeats(MovieShowing showing, List<Booking> bookings) {
        Map<Booking.Seat, Double> seatSales = new HashMap<>();
        int activeSeats = 0;
        for (Booking booking : bookings) {
            if (booking.cancelled || booking.showingId != showing.id()) continue;
            activeSeats += booking.ticketCount();
            double amountPerSeat = booking.ticketCount() == 0
                    ? 0 : booking.total() / booking.ticketCount();
            for (Booking.Seat seat : booking.seats) {
                seatSales.put(seat, seatSales.getOrDefault(seat, 0.0) + amountPerSeat);
            }
        }
        sold.setText("SEATS BOUGHT: " + activeSeats);
        seatModel.setRowCount(0);
        seatSales.entrySet().stream()
                .sorted((a, b) -> Double.compare(b.getValue(), a.getValue()))
                .forEach(entry -> seatModel.addRow(new Object[]{
                        Booking.label(entry.getKey().row(), entry.getKey().col()),
                        Booking.money(entry.getValue())}));
    }
}
