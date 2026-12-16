import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

class SelectedSeatsPanel extends JPanel {
    final JLabel heading = new JLabel("SEATS SELECTED");
    final JLabel viewing = new JLabel("VIEWING SEAT: -");
    final JPanel seatButtons = new JPanel(new GridBagLayout());
    final JScrollPane scroll = new JScrollPane(seatButtons);
    final JPanel placeholder = new JPanel(new BorderLayout());
    final JPanel backFooter = new JPanel(new BorderLayout());
    final Btn preview = new Btn("PREVIEW SELECTED SEAT", new Color(246, 184, 55));
    final Btn back = new Btn("GO BACK", new Color(70, 110, 190));
    final List<Booking.Seat> choices = new ArrayList<>();
    Booking.Seat previewSeat;
    Consumer<Booking.Seat> onPreviewSeat = seat -> { };
    Runnable onPreview = () -> { };
    Runnable onBack = () -> { };
    boolean backVisible;

    SelectedSeatsPanel() {
        super(new BorderLayout(0, 7));
        setOpaque(false);
        setBorder(new EmptyBorder(11, 12, 11, 12));
        heading.setForeground(new Color(232, 242, 255));
        heading.setFont(new Font("SansSerif", Font.BOLD, 11));
        viewing.setForeground(new Color(186, 202, 221));
        viewing.setFont(new Font("SansSerif", Font.PLAIN, 10));
        preview.setForeground(new Color(39, 31, 12));
        preview.setPreferredSize(new Dimension(0, 48));
        preview.setVisible(false);
        preview.addActionListener(e -> onPreview.run());
        back.setPreferredSize(new Dimension(0, 48));
        back.addActionListener(e -> onBack.run());
        Color panelFill = new Color(5, 11, 23);
        seatButtons.setBackground(panelFill);
        seatButtons.setOpaque(true);
        placeholder.setBackground(panelFill);
        placeholder.setOpaque(true);
        placeholder.setBorder(BorderFactory.createLineBorder(new Color(76, 97, 124)));
        backFooter.setOpaque(false);
        backFooter.setBorder(new EmptyBorder(6, 10, 6, 10));
        backFooter.add(back, BorderLayout.CENTER);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(panelFill);
        scroll.getViewport().setOpaque(true);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        JPanel header = new JPanel(new BorderLayout(0, 5));
        header.setOpaque(false);
        header.add(heading, BorderLayout.NORTH);
        header.add(viewing, BorderLayout.CENTER);
        add(header, BorderLayout.NORTH);
        placeholder.add(scroll, BorderLayout.CENTER);
        add(placeholder, BorderLayout.CENTER);
        add(preview, BorderLayout.SOUTH);
    }

    void setPreviewVisible(boolean visible) {
        preview.setVisible(visible);
        revalidate();
    }

    void setBackVisible(boolean visible) {
        if (backVisible == visible) return;
        backVisible = visible;
        if (visible) placeholder.add(backFooter, BorderLayout.SOUTH);
        else placeholder.remove(backFooter);
        placeholder.revalidate();
        revalidate();
    }

    void setSeats(Iterable<Booking.Seat> selected) {
        List<Booking.Seat> updated = new ArrayList<>();
        for (Booking.Seat seat : selected) updated.add(seat);
        choices.clear();
        choices.addAll(updated);
        if (previewSeat == null || !choices.contains(previewSeat)) {
            previewSeat = choices.isEmpty() ? null : choices.get(choices.size() - 1);
        }
        heading.setText("SEATS SELECTED (" + choices.size() + ")");
        updateButtons();
    }

    Booking.Seat previewSeat() { return previewSeat; }

    void setPreviewSeat(Booking.Seat seat) {
        if (!choices.contains(seat)) return;
        previewSeat = seat;
        updateButtons();
    }

    void updateButtons() {
        seatButtons.removeAll();
        viewing.setText("VIEWING SEAT: " + (previewSeat == null ? "-" : previewSeat.label()));
        int index = 0;
        for (Booking.Seat seat : choices) {
            boolean active = seat.equals(previewSeat);
            Btn button = new Btn(seat.label(), active ? new Color(246, 184, 55) : new Color(235, 241, 248));
            button.setForeground(active ? new Color(39, 31, 12) : new Color(28, 38, 54));
            button.setPreferredSize(new Dimension(40, 40));
            button.addActionListener(e -> {
                previewSeat = seat;
                updateButtons();
                onPreviewSeat.accept(seat);
            });
            GridBagConstraints constraints = new GridBagConstraints();
            constraints.gridx = index % 4;
            constraints.gridy = index / 4;
            constraints.weightx = 1;
            constraints.anchor = GridBagConstraints.NORTHWEST;
            constraints.fill = GridBagConstraints.NONE;
            constraints.insets = new Insets(0, 0, 6, 6);
            seatButtons.add(button, constraints);
            index++;
        }
        while (index % 4 != 0) {
            GridBagConstraints constraints = new GridBagConstraints();
            constraints.gridx = index % 4;
            constraints.gridy = index / 4;
            constraints.weightx = 1;
            constraints.anchor = GridBagConstraints.NORTHWEST;
            constraints.insets = new Insets(0, 0, 6, 6);
            seatButtons.add(Box.createRigidArea(new Dimension(40, 40)), constraints);
            index++;
        }
        GridBagConstraints filler = new GridBagConstraints();
        filler.gridx = 0;
        filler.gridy = index / 4;
        filler.gridwidth = 4;
        filler.weightx = 1;
        filler.weighty = 1;
        filler.fill = GridBagConstraints.BOTH;
        seatButtons.add(Box.createGlue(), filler);
        seatButtons.revalidate();
        seatButtons.repaint();
        scroll.revalidate();
    }

    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(5, 11, 23, 245));
        g.fillRoundRect(0, 0, getWidth(), getHeight(), 18, 18);
        g.setColor(new Color(125, 170, 212, 90));
        g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 18, 18);
        g.dispose();
    }
}
