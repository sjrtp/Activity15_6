import javax.swing.*;
import java.awt.*;

// asks before deleting
class ConfirmPanel extends Menu {
    final JLabel message = label("");
    Runnable onYes = () -> { };

    ConfirmPanel() {
        JLabel ask = head("DELETE BOOKING?");
        ask.setForeground(new Color(255, 90, 120));
        Btn yes = new Btn("YES, DELETE", new Color(200, 50, 70)), no = new Btn("KEEP IT", new Color(90, 90, 120));
        JPanel bar = new JPanel(new GridLayout(1, 2, 12, 0));
        bar.setOpaque(false); bar.setPreferredSize(new Dimension(100, 52));
        bar.add(yes); bar.add(no);
        add(ask, BorderLayout.NORTH); add(message, BorderLayout.CENTER); add(bar, BorderLayout.SOUTH);
        yes.addActionListener(e -> onYes.run());
        no.addActionListener(e -> onClose.run());
    }

    void ask(Booking b) {
        message.setText("<html>Remove booking <b>" + b.reference() + "</b><br>for seat " + b.seat() + "?</html>");
    }
}
