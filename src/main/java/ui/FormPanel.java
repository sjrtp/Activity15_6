import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.util.List;
import java.util.function.Consumer;

// book or update tickets
class FormPanel extends Menu {
    long showingId;
    List<Booking.Seat> seats = List.of();
    Consumer<Booking> onSave = b -> { };
    final JLabel head = head(""), err = new JLabel(" ");
    final JTextArea seatL = new JTextArea();
    final JScrollPane seatScroll;
    final JTextField paidF = field();
    final JComboBox<Ticket> typeC = new JComboBox<>(Ticket.ALL);
    final JLabel priceL = label(""), discL = label(""), totalL = label(""), changeL = label("-");

    FormPanel() {
        totalL.setFont(new Font("SansSerif", Font.BOLD, 17)); totalL.setForeground(new Color(120, 240, 160));
        err.setForeground(new Color(255, 90, 190));
        typeC.setBackground(new Color(34, 34, 50)); typeC.setForeground(Color.WHITE);
        seatL.setEditable(false);
        seatL.setFocusable(false);
        seatL.setLineWrap(true);
        seatL.setWrapStyleWord(true);
        seatL.setFont(new Font("SansSerif", Font.PLAIN, 13));
        seatL.setBackground(new Color(12, 19, 33));
        seatL.setForeground(new Color(238, 244, 252));
        seatL.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));
        seatScroll = new JScrollPane(seatL);
        seatScroll.setBorder(BorderFactory.createLineBorder(new Color(76, 96, 123)));
        seatScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        seatScroll.setPreferredSize(new Dimension(180, 44));
        seatScroll.getVerticalScrollBar().setUnitIncrement(16);
        JPanel form = new JPanel(new GridLayout(0, 2, 10, 12));
        form.setOpaque(false);
        String[] names = {"Selected seats", "Ticket type (all seats)", "Seat total", "Discount", "TOTAL", "Amount received", "Change"};
        Component[] cells = {seatScroll, typeC, priceL, discL, totalL, paidF, changeL};
        for (int i = 0; i < names.length; i++) { form.add(label(names[i])); form.add(cells[i]); }
        Btn ok = new Btn("CONFIRM", new Color(40, 160, 90)), close = new Btn("CLOSE", new Color(90, 90, 120));
        JPanel bar = new JPanel(new GridLayout(1, 2, 12, 0));
        bar.setOpaque(false); bar.setPreferredSize(new Dimension(100, 52));
        bar.add(ok); bar.add(close);
        JPanel bottom = new JPanel(new BorderLayout(0, 8));
        bottom.setOpaque(false); bottom.add(err, BorderLayout.NORTH); bottom.add(bar, BorderLayout.CENTER);
        add(head, BorderLayout.NORTH); add(form, BorderLayout.CENTER); add(bottom, BorderLayout.SOUTH);
        typeC.addActionListener(e -> calc());
        paidF.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { calc(); }
            public void removeUpdate(DocumentEvent e) { calc(); }
            public void changedUpdate(DocumentEvent e) { calc(); }
        });
        ok.addActionListener(e -> save());
        close.addActionListener(e -> onClose.run());
    }

    void load(List<Booking.Seat> selected, Booking old, long showingId) {
        this.showingId = showingId;
        seats = List.copyOf(old == null ? selected : old.seats);
        head.setText((old == null ? "BOOK " : "UPDATE ") + seats.size() + (seats.size() == 1 ? " TICKET" : " TICKETS"));
        seatL.setText(old == null ? seatNames(seats) : old.seat());
        typeC.setSelectedItem(old == null ? Ticket.ALL[0] : old.ticket);
        paidF.setText(old == null ? "" : "" + old.paid);
        err.setText(" ");
        calc();
    }

    // compute
    void calc() {
        Ticket tk = (Ticket) typeC.getSelectedItem();
        double price = seatPrice(), total = tk.total(price);
        priceL.setText(Booking.money(price)); discL.setText("-" + Booking.money(tk.discount(price))); totalL.setText(Booking.money(total));
        try {
            double paid = Double.parseDouble(paidF.getText().trim());
            double change = paid - total;
            changeL.setText(Double.isFinite(paid) && change >= 0
                    ? Booking.money(change) : "Not enough");
        } catch (NumberFormatException e) { changeL.setText("-"); }
    }

    // validate
    void save() {
        Ticket tk = (Ticket) typeC.getSelectedItem();
        double total = tk.total(seatPrice()), paid;
        try { paid = Double.parseDouble(paidF.getText().trim()); } catch (NumberFormatException e) { err.setText("Amount received must be a number."); return; }
        if (!Double.isFinite(paid)) { err.setText("Enter a valid payment amount."); return; }
        if (paid < total) { err.setText("Payment is not enough. Total is " + Booking.money(total) + "."); return; }
        Booking booking = new Booking(showingId, seats, tk, paid);
        double change = booking.change();
        booking.recordPayment("CASH RECEIVED", paid);
        if (change >= 0.005) booking.recordPayment("CHANGE GIVEN", change);
        onSave.accept(booking);
    }

    void showError(String message) { err.setText(message); }

    double seatPrice() {
        double total = 0;
        for (Booking.Seat seat : seats) total += Booking.seatPrice(seat.row(), seat.col());
        return total;
    }

    String seatNames(List<Booking.Seat> selected) {
        StringBuilder names = new StringBuilder();
        for (Booking.Seat seat : selected) {
            if (names.length() > 0) names.append(", ");
            names.append(seat.label());
        }
        return names.toString();
    }
}
