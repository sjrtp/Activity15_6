import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

final class SeatChangeDialog extends JDialog {
    private final Window owner;
    private final MovieShowing showing;
    private final Booking booking;
    private final MySqlBookingRepository repo;
    private final Runnable onSaved;
    private final JToggleButton[][] seatButtons = new JToggleButton[Cinema3D.ROWS][Cinema3D.COLS];
    private final List<Booking.Seat> selected = new ArrayList<>();
    private final JLabel status = new JLabel("", SwingConstants.CENTER);
    private final Btn save = new Btn("SAVE & PRINT TICKET", new Color(40, 145, 95));

    SeatChangeDialog(Window owner, MovieShowing showing, Booking booking,
                     MySqlBookingRepository repo, Runnable onSaved) {
        super(owner, "Change Booking Seats", Dialog.ModalityType.APPLICATION_MODAL);
        this.owner = owner;
        this.showing = showing;
        this.booking = booking;
        this.repo = repo;
        this.onSaved = onSaved;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        JPanel grid = new JPanel(new GridLayout(Cinema3D.ROWS, Cinema3D.COLS, 2, 2));
        for (int row = 0; row < Cinema3D.ROWS; row++) {
            for (int col = 0; col < Cinema3D.COLS; col++) {
                Booking.Seat seat = new Booking.Seat(row, col);
                Booking occupant = repo.at(showing.id(), row, col);
                JToggleButton button = new JToggleButton(seat.label());
                button.setFont(new Font("SansSerif", Font.PLAIN, 9));
                button.setMargin(new Insets(1, 1, 1, 1));
                button.setOpaque(true);
                button.setForeground(Color.WHITE);
                boolean belongsToBooking = occupant != null && occupant.id == booking.id;
                button.setEnabled(occupant == null || belongsToBooking);
                button.setSelected(belongsToBooking);
                if (belongsToBooking) selected.add(seat);
                button.setBackground(belongsToBooking ? new Color(226, 172, 44)
                        : occupant == null ? new Color(40, 145, 95) : new Color(180, 60, 70));
                button.addActionListener(e -> toggleSeat(seat, button));
                seatButtons[row][col] = button;
                grid.add(button);
            }
        }

        JLabel instruction = new JLabel("Select " + booking.ticketCount()
                + " available seats. Occupied seats cannot be assigned.", SwingConstants.CENTER);
        JScrollPane scroll = new JScrollPane(grid);
        scroll.setPreferredSize(new Dimension(980, 390));
        status.setForeground(new Color(246, 184, 55));
        JPanel buttons = new JPanel(new GridLayout(1, 2, 10, 0));
        Btn close = new Btn("CLOSE", new Color(90, 90, 120));
        buttons.add(save);
        buttons.add(close);

        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        content.add(instruction, BorderLayout.NORTH);
        content.add(scroll, BorderLayout.CENTER);
        JPanel bottom = new JPanel(new BorderLayout(0, 8));
        bottom.add(status, BorderLayout.NORTH);
        bottom.add(buttons, BorderLayout.CENTER);
        content.add(bottom, BorderLayout.SOUTH);
        setContentPane(content);

        save.addActionListener(e -> saveChanges());
        close.addActionListener(e -> dispose());
        WindowSizing.fit(this, owner, new Dimension(1040, 590), new Dimension(800, 480));
        updateStatus();
    }

    private void toggleSeat(Booking.Seat seat, JToggleButton button) {
        if (button.isSelected()) {
            if (selected.size() >= booking.ticketCount()) {
                button.setSelected(false);
                status.setText("Select exactly " + booking.ticketCount() + " seats.");
                return;
            }
            selected.add(seat);
        } else {
            selected.remove(seat);
        }
        button.setBackground(button.isSelected() ? new Color(226, 172, 44)
                : new Color(40, 145, 95));
        updateStatus();
    }

    private void updateStatus() {
        double newPrice = selected.stream()
                .mapToDouble(seat -> Booking.seatPrice(seat.row(), seat.col())).sum();
        double newTotal = booking.ticket.total(newPrice);
        double difference = newTotal - booking.total();
        String adjustment = Math.abs(difference) < 0.005
                ? "No cash adjustment"
                : difference > 0 ? "Collect " + Booking.money(difference)
                : "Refund " + Booking.money(-difference);
        status.setText(selected.size() + " of " + booking.ticketCount()
                + " seats selected  |  New total " + Booking.money(newTotal)
                + "  |  " + adjustment);
        save.setEnabled(selected.size() == booking.ticketCount());
    }

    private void saveChanges() {
        double newPrice = selected.stream()
                .mapToDouble(seat -> Booking.seatPrice(seat.row(), seat.col())).sum();
        double newTotal = booking.ticket.total(newPrice);
        double difference = newTotal - booking.total();
        String adjustment = Math.abs(difference) < 0.005
                ? "No cash adjustment is needed."
                : difference > 0 ? "Collect " + Booking.money(difference) + " from the customer."
                : "Refund " + Booking.money(-difference) + " to the customer.";
        int answer = JOptionPane.showConfirmDialog(this,
                adjustment + "\nConfirm the cash adjustment is settled before saving and printing a new ticket?",
                "Settle price difference", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (answer != JOptionPane.YES_OPTION) return;

        Booking updated = new Booking(showing.id(), selected, booking.ticket, booking.paid, newPrice);
        updated.id = booking.id;
        updated.paymentHistory.addAll(booking.paymentHistory);
        updated.recordAdjustment(newTotal - booking.total());
        save.setEnabled(false);
        status.setText("Saving booking...");
        new SwingWorker<Void, Void>() {
            protected Void doInBackground() {
                repo.save(updated);
                return null;
            }

            protected void done() {
                try {
                    get();
                    dispose();
                    onSaved.run();
                    new TicketDialog(owner, updated, showing).setVisible(true);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    status.setText("Saving was interrupted.");
                    save.setEnabled(true);
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    JOptionPane.showMessageDialog(SeatChangeDialog.this,
                            cause == null ? "Could not update the booking." : cause.getMessage(),
                            "Booking update failed", JOptionPane.ERROR_MESSAGE);
                    status.setText("Booking was not changed.");
                    save.setEnabled(true);
                }
            }
        }.execute();
    }
}
