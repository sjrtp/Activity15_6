import javax.swing.*;
import java.awt.*;
import java.awt.print.PrinterException;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;

final class TicketDialog extends JDialog {
    private static final DateTimeFormatter SHOW_DATE = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a");
    private final JTextArea ticket = new JTextArea();
    private final JLabel status;
    private final Btn close = new Btn("CLOSE", new Color(90, 90, 120));
    private final Runnable onClosed;
    private final String documentName;
    private boolean closeHandled;
    private SwingWorker<Boolean, Void> printWorker;

    TicketDialog(Window owner, Booking booking, MovieShowing movie) {
        this(owner, booking, movie, () -> { });
    }

    TicketDialog(Window owner, Booking booking, MovieShowing movie, Runnable onClosed) {
        this(owner, "Ticket Printing", "ticket", ticketText(booking, movie), onClosed);
    }

    TicketDialog(Window owner, String title, String documentName, String documentText) {
        this(owner, title, documentName, documentText, () -> { });
    }

    private TicketDialog(Window owner, String title, String documentName,
                         String documentText, Runnable onClosed) {
        super(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        this.onClosed = onClosed;
        this.documentName = documentName;
        this.status = new JLabel("Printing " + documentName + ", please wait.", SwingConstants.CENTER);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);

        ticket.setText(documentText);
        ticket.setEditable(false);
        ticket.setLineWrap(true);
        ticket.setWrapStyleWord(true);
        ticket.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 14));
        ticket.setForeground(new Color(20, 28, 40));
        ticket.setBackground(Color.WHITE);
        ticket.setBorder(BorderFactory.createEmptyBorder(18, 18, 18, 18));
        JScrollPane scroll = new JScrollPane(ticket);
        scroll.setBorder(BorderFactory.createLineBorder(new Color(76, 96, 123)));

        status.setForeground(new Color(246, 184, 55));
        status.setFont(new Font("SansSerif", Font.BOLD, 13));
        JPanel buttons = new JPanel(new GridLayout(1, 1));
        buttons.setOpaque(false);
        buttons.setPreferredSize(new Dimension(100, 48));
        buttons.add(close);

        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setBackground(new Color(12, 19, 34));
        content.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        content.add(status, BorderLayout.NORTH);
        content.add(scroll, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);
        setContentPane(content);

        close.addActionListener(e -> closeDialog());
        addWindowListener(new WindowAdapter() {
            public void windowClosing(WindowEvent e) {
                closeDialog();
            }

            public void windowClosed(WindowEvent e) {
                if (closeHandled) return;
                closeHandled = true;
                TicketDialog.this.onClosed.run();
            }
        });
        WindowSizing.fit(this, owner, new Dimension(520, 620), new Dimension(400, 480));
        SwingUtilities.invokeLater(this::printTicket);
    }

    private void closeDialog() {
        if (printWorker != null && !printWorker.isDone()) printWorker.cancel(true);
        dispose();
    }

    private static String ticketText(Booking booking, MovieShowing movie) {
        StringBuilder text = new StringBuilder();
        text.append("CINEMA TICKET\n");
        text.append("----------------------------------------\n");
        text.append("BOOKING ID: ").append(booking.reference()).append('\n');
        if (movie != null) {
            text.append("\nMOVIE: ").append(movie.title()).append('\n');
            text.append("SHOW DATE: ").append(SHOW_DATE.format(movie.date())).append('\n');
            String endTime = TIME.format(movie.endAt().toLocalTime());
            if (!movie.endAt().toLocalDate().equals(movie.date())) endTime += " (next day)";
            text.append("SHOW TIME: ").append(TIME.format(movie.time())).append(" - ")
                    .append(endTime).append('\n');
            text.append("ROOM: ").append(movie.room()).append('\n');
        }
        text.append("\nSEATS: ").append(booking.seat()).append('\n');
        text.append("TICKET: ").append(booking.ticketSummary()).append('\n');
        text.append("DISCOUNT: -").append(Booking.money(booking.discount())).append('\n');
        text.append("TOTAL: ").append(Booking.money(booking.total())).append('\n');
        Booking.Payment lastPayment = booking.lastPayment();
        if (lastPayment != null) {
            text.append("LAST PAYMENT: ").append(Booking.money(lastPayment.amount())).append('\n');
        }
        double initialChange = booking.initialChange();
        if (initialChange > 0) text.append("CHANGE GIVEN: ").append(Booking.money(initialChange)).append('\n');
        Booking.Payment adjustment = booking.lastAdjustment();
        if (adjustment != null) {
            String label = adjustment.type().equals("REFUND") ? "LAST REFUND: " : "LAST COLLECTION: ";
            text.append(label).append(Booking.money(adjustment.amount())).append('\n');
        }
        text.append("NET PAID: ").append(Booking.money(booking.netPaid())).append('\n');
        text.append("BALANCE DUE: ").append(Booking.money(Math.max(0, booking.total() - booking.netPaid()))).append('\n');
        text.append("----------------------------------------\n");
        text.append("DEMO TICKET\n");
        return text.toString();
    }

    private void printTicket() {
        if (!isDisplayable()) return;
        printWorker = new SwingWorker<Boolean, Void>() {
            protected Boolean doInBackground() throws PrinterException {
                return ticket.print(null, null, false, null, null, false);
            }

            protected void done() {
                if (!isDisplayable()) return;
                try {
                    if (get()) {
                        status.setText(documentLabel() + " printed.");
                    } else {
                        status.setText(documentLabel() + " was not printed. Check the printer.");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    status.setText(documentLabel() + " printing was interrupted.");
                } catch (CancellationException e) {
                    status.setText(documentLabel() + " printing was cancelled.");
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    JOptionPane.showMessageDialog(TicketDialog.this,
                            "Could not print the " + documentName + ": "
                                    + (cause == null ? e.getMessage() : cause.getMessage()),
                            "Print error", JOptionPane.ERROR_MESSAGE);
                    status.setText("Could not print the " + documentName + ". Check the printer.");
                }
            }
        };
        printWorker.execute();
    }

    private String documentLabel() {
        return Character.toUpperCase(documentName.charAt(0)) + documentName.substring(1);
    }
}
