import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

// all bookings with search
class ListPanel extends Menu {
    final BookingRepository repo;
    final DefaultTableModel model = new DefaultTableModel(new String[]{"Tickets / Seats", "Booking ID", "Type", "Total"}, 0) {
        public boolean isCellEditable(int r, int c) { return false; }
    };
    final JTable table = new JTable(model);
    final JTextField search = field();
    List<Booking> shown = new ArrayList<>();
    Consumer<Booking> onPick = b -> { };

    ListPanel(BookingRepository repo) {
        this.repo = repo;
        style(table);
        JPanel top = new JPanel(new BorderLayout(0, 8));
        top.setOpaque(false);
        top.add(head("Your bookings"), BorderLayout.NORTH); top.add(search, BorderLayout.CENTER);
        top.add(label("Search by booking ID or seat. Double-click a row to view it."), BorderLayout.SOUTH);
        JScrollPane scroll = new JScrollPane(table);
        scroll.getViewport().setBackground(new Color(12, 18, 30)); scroll.setBorder(BorderFactory.createLineBorder(new Color(56, 71, 94)));
        Btn close = new Btn("CLOSE", new Color(90, 90, 120));
        close.setPreferredSize(new Dimension(100, 46));
        add(top, BorderLayout.NORTH); add(scroll, BorderLayout.CENTER); add(close, BorderLayout.SOUTH);
        search.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { reload(); }
            public void removeUpdate(DocumentEvent e) { reload(); }
            public void changedUpdate(DocumentEvent e) { reload(); }
        });
        table.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                int i = table.getSelectedRow();
                if (e.getClickCount() == 2 && i >= 0) onPick.accept(shown.get(i));
            }
        });
        close.addActionListener(e -> onClose.run());
    }

    void reload() {
        shown = repo.search(search.getText().trim());
        model.setRowCount(0);
        for (Booking b : shown) model.addRow(new Object[]{b.ticketCount() + " - " + b.seat(), b.reference(), b.ticketSummary(), Booking.money(b.total())});
    }
}
