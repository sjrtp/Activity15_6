import javax.swing.*;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

final class SeatPriceEditor extends JPanel {
    private static final int DRAFT_TRAY_HEIGHT = 108;
    private final PriceMap seatMap = new PriceMap();
    private final JLabel status = new JLabel("Loading seat prices...");
    private final JTextField price = new JTextField(10);
    private final Btn switchView = new Btn("3D PREVIEW", new Color(70, 110, 190));
    private final Btn apply = new Btn("APPLY TO SELECTED", new Color(60, 110, 190));
    private final Btn clear = new Btn("CLEAR SELECTION", new Color(90, 90, 120));
    private final Btn cancelDrafts = new Btn("CANCEL DRAFTS", new Color(115, 75, 80));
    private final Btn save = new Btn("SAVE PRICES", new Color(40, 145, 95));
    private final Btn retry = new Btn("RETRY", new Color(90, 90, 120));
    private final Runnable onSaved;
    private double[][] prices = Booking.defaultSeatPrices();
    private double[][] savedPrices = Booking.defaultSeatPrices();
    private final DefaultListModel<String> draftModel = new DefaultListModel<>();
    private final JLabel draftHeading = new JLabel();
    private final JPanel draftTray = new JPanel(new BorderLayout(0, 5));
    private final Timer draftTrayAnimation = new Timer(16, e -> animateDraftTray());
    private int draftTrayY = -DRAFT_TRAY_HEIGHT;
    private boolean draftTrayOpen;

    SeatPriceEditor(Runnable onSaved) {
        this.onSaved = onSaved;
        setLayout(new BorderLayout(0, 8));
        setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.add(new JLabel("Click seats to highlight them. Select across rows, set a price, then save."),
                BorderLayout.CENTER);
        switchView.addActionListener(e -> {
            if (seatMap.twoDView) seatMap.show3DOverview();
            else seatMap.returnTo2D();
        });
        seatMap.onMode = () -> {
            switchView.setText(seatMap.twoDView ? "3D PREVIEW" : "2D SEAT MAP");
            if (seatMap.twoDView) updateDraftTray();
            else hideDraftTray();
        };
        header.add(switchView, BorderLayout.EAST);

        seatMap.setPreferredSize(new Dimension(1000, 590));
        seatMap.onPick = (row, col) -> updateSelectionStatus();
        seatMap.locked = true;
        setupDraftTray();
        seatMap.add(draftTray);
        seatMap.setComponentZOrder(draftTray, 0);
        seatMap.addComponentListener(new ComponentAdapter() {
            public void componentResized(ComponentEvent e) { layoutDraftTray(); }
        });
        add(header, BorderLayout.NORTH);
        add(seatMap, BorderLayout.CENTER);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        controls.add(new JLabel("New price:"));
        controls.add(price);
        apply.addActionListener(e -> applyPrice());
        clear.addActionListener(e -> seatMap.clearSelection());
        cancelDrafts.addActionListener(e -> cancelDraftChanges());
        save.addActionListener(e -> savePrices());
        controls.add(apply);
        controls.add(clear);
        controls.add(cancelDrafts);
        controls.add(save);
        retry.addActionListener(e -> loadPrices());
        retry.setVisible(false);
        controls.add(retry);
        JPanel footer = new JPanel(new BorderLayout(0, 8));
        footer.add(controls, BorderLayout.NORTH);
        footer.add(status, BorderLayout.SOUTH);
        add(footer, BorderLayout.SOUTH);

        setPriceActionsEnabled(false);
        loadPrices();
    }

    void stop() {
        seatMap.stopAnimations();
        draftTrayAnimation.stop();
    }

    private void setupDraftTray() {
        draftTray.setBackground(new Color(9, 15, 29));
        draftTray.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(95, 125, 165)),
                BorderFactory.createEmptyBorder(7, 10, 7, 10)));
        draftHeading.setForeground(new Color(255, 215, 125));
        draftHeading.setFont(new Font("SansSerif", Font.BOLD, 12));
        JList<String> list = new JList<>(draftModel);
        list.setFont(new Font("SansSerif", Font.PLAIN, 12));
        list.setForeground(new Color(238, 244, 252));
        list.setBackground(new Color(14, 23, 39));
        list.setVisibleRowCount(3);
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        JLabel hint = new JLabel("Click SAVE PRICES to keep these changes.");
        hint.setForeground(new Color(190, 205, 224));
        hint.setFont(new Font("SansSerif", Font.PLAIN, 11));
        draftTray.add(draftHeading, BorderLayout.NORTH);
        draftTray.add(scroll, BorderLayout.CENTER);
        draftTray.add(hint, BorderLayout.SOUTH);
        draftTray.setVisible(false);
    }

    private void layoutDraftTray() {
        int width = Math.min(520, Math.max(300, seatMap.getWidth() - 510));
        draftTray.setBounds((seatMap.getWidth() - width) / 2, draftTrayY, width, DRAFT_TRAY_HEIGHT);
    }

    private void animateDraftTray() {
        if (!draftTray.isVisible()) {
            draftTrayAnimation.stop();
            return;
        }
        int target = draftTrayOpen ? 12 : -DRAFT_TRAY_HEIGHT;
        int step = 18;
        if (draftTrayY < target) draftTrayY = Math.min(target, draftTrayY + step);
        else draftTrayY = Math.max(target, draftTrayY - step);
        layoutDraftTray();
        seatMap.repaint();
        if (draftTrayY == target) {
            draftTrayAnimation.stop();
            if (!draftTrayOpen) draftTray.setVisible(false);
        }
    }

    private void showDraftTray() {
        if (!draftTray.isVisible()) {
            layoutDraftTray();
            draftTrayY = -draftTray.getHeight();
            draftTray.setVisible(true);
        }
        draftTrayOpen = true;
        if (!draftTrayAnimation.isRunning()) draftTrayAnimation.start();
    }

    private void hideDraftTray() {
        draftTrayOpen = false;
        if (draftTray.isVisible() && !draftTrayAnimation.isRunning()) draftTrayAnimation.start();
    }

    private int updateDraftTray() {
        draftModel.clear();
        for (int row = 0; row < Cinema3D.ROWS; row++) {
            for (int col = 0; col < Cinema3D.COLS; col++) {
                if (Math.abs(prices[row][col] - savedPrices[row][col]) >= 0.005) {
                    draftModel.addElement(Booking.label(row, col) + "   "
                            + Booking.money(savedPrices[row][col]) + " -> "
                            + Booking.money(prices[row][col]));
                }
            }
        }
        int changes = draftModel.size();
        cancelDrafts.setEnabled(changes > 0);
        if (changes == 0) {
            hideDraftTray();
        } else {
            draftHeading.setText("PRICE CHANGES TO SAVE (" + changes + ")");
            showDraftTray();
        }
        return changes;
    }

    private void cancelDraftChanges() {
        if (draftModel.isEmpty()) return;
        prices = copy(savedPrices);
        seatMap.repaint();
        updateDraftTray();
        updateSelectionStatus();
        status.setText("Draft price changes canceled.");
    }

    private void loadPrices() {
        retry.setVisible(false);
        status.setText("Loading prices from the database...");
        new SwingWorker<double[][], Void>() {
            protected double[][] doInBackground() throws Exception {
                return SeatPriceRepository.load();
            }

            protected void done() {
                try {
                    prices = get();
                    savedPrices = copy(prices);
                    updateDraftTray();
                    Booking.setSeatPrices(prices);
                    seatMap.locked = false;
                    seatMap.repaint();
                    setPriceActionsEnabled(true);
                    retry.setVisible(false);
                    status.setText("Click a seat to select it; click it again to deselect.");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    retry.setVisible(true);
                    status.setText("Loading seat prices was interrupted.");
                } catch (ExecutionException e) {
                    retry.setVisible(true);
                    status.setText("Could not load prices: " + errorMessage(e));
                }
            }
        }.execute();
    }

    private void updateSelectionStatus() {
        List<Booking.Seat> selected = new ArrayList<>(seatMap.selection);
        if (selected.isEmpty()) {
            status.setText("Click a seat to select it; click it again to deselect.");
            price.setText("");
        } else {
            status.setText(selected.size() + (selected.size() == 1
                    ? " seat selected." : " seats selected across any rows."));
            if (selected.size() == 1) {
                Booking.Seat seat = selected.get(0);
                price.setText(String.format(java.util.Locale.ROOT, "%.2f",
                        prices[seat.row()][seat.col()]));
            } else {
                price.setText("");
            }
        }
    }

    private void applyPrice() {
        List<Booking.Seat> selected = new ArrayList<>(seatMap.selection);
        if (selected.isEmpty()) {
            status.setText("Select one or more seats on the map first.");
            return;
        }
        try {
            BigDecimal newPrice = new BigDecimal(price.getText().trim()).setScale(2);
            if (newPrice.signum() <= 0 || newPrice.compareTo(new BigDecimal("100000")) > 0) {
                status.setText("Enter a price greater than 0 and no more than 100,000.");
                return;
            }
            for (Booking.Seat seat : selected) prices[seat.row()][seat.col()] = newPrice.doubleValue();
            seatMap.repaint();
            int changes = updateDraftTray();
            if (changes == 0) {
                status.setText("No price changes to save.");
            } else {
                status.setText("Draft price applied to " + selected.size()
                        + (selected.size() == 1 ? " selected seat. " : " selected seats. ")
                        + "Click Save Prices to keep " + (selected.size() == 1 ? "it." : "them."));
            }
        } catch (NumberFormatException | ArithmeticException e) {
            status.setText("Enter a valid price with up to two decimal places.");
        }
    }

    private void savePrices() {
        setPriceActionsEnabled(false);
        status.setText("Saving seat prices...");
        double[][] savedPrices = copy(prices);
        new SwingWorker<Void, Void>() {
            protected Void doInBackground() throws Exception {
                SeatPriceRepository.save(savedPrices);
                return null;
            }

            protected void done() {
                try {
                    get();
                    prices = savedPrices;
                    SeatPriceEditor.this.savedPrices = copy(savedPrices);
                    updateDraftTray();
                    Booking.setSeatPrices(prices);
                    seatMap.repaint();
                    onSaved.run();
                    setPriceActionsEnabled(true);
                    updateSelectionStatus();
                    retry.setVisible(false);
                    status.setText("Seat prices saved.");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    setPriceActionsEnabled(true);
                    status.setText("Saving seat prices was interrupted.");
                } catch (ExecutionException e) {
                    setPriceActionsEnabled(true);
                    status.setText("Could not save prices: " + errorMessage(e));
                }
            }
        }.execute();
    }

    private void setPriceActionsEnabled(boolean enabled) {
        seatMap.locked = !enabled;
        switchView.setEnabled(enabled);
        apply.setEnabled(enabled);
        clear.setEnabled(enabled);
        cancelDrafts.setEnabled(enabled && !draftModel.isEmpty());
        save.setEnabled(enabled);
        price.setEnabled(enabled);
    }

    private double[][] copy(double[][] values) {
        double[][] result = new double[values.length][];
        for (int row = 0; row < values.length; row++) result[row] = values[row].clone();
        return result;
    }

    private String errorMessage(ExecutionException error) {
        Throwable cause = error.getCause();
        String message = cause == null ? error.getMessage() : cause.getMessage();
        if (message == null || message.isBlank()) return "Check the database connection.";
        return message.length() > 100 ? message.substring(0, 97) + "..." : message;
    }

    private final class PriceMap extends Cinema3D {
        PriceMap() {
            super(new MemoryBookingRepository());
            priceSelectionMode = true;
            selectedSeatsPanel.setVisible(false);
        }

        @Override
        void updateSelectedSeatsPanel() {
            selectedSeatsPanel.setVisible(false);
        }

        @Override
        void layoutSelectedSeatsPanel() {
            selectedSeatsPanel.setVisible(false);
        }
    }
}
