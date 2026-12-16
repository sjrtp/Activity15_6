import javax.swing.*;
import java.awt.*;

// base of every sliding menu
abstract class Menu extends JPanel {
    Runnable onClose = () -> { };

    Menu() {
        super(new BorderLayout(0, 12));
        setOpaque(false);
    }

    static JTextField field() {
        JTextField f = new JTextField();
        f.setFont(new Font("SansSerif", Font.PLAIN, 14));
        f.setBackground(new Color(12, 19, 33)); f.setForeground(new Color(238, 244, 252)); f.setCaretColor(new Color(64, 210, 224));
        f.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(new Color(76, 96, 123)), BorderFactory.createEmptyBorder(7, 10, 7, 10)));
        return f;
    }

    static JLabel label(String s) {
        JLabel l = new JLabel(s);
        l.setFont(new Font("SansSerif", Font.PLAIN, 13));
        l.setForeground(new Color(186, 198, 218));
        return l;
    }

    static JLabel head(String s) {
        JLabel l = new JLabel(s);
        l.setFont(new Font("SansSerif", Font.BOLD, 21)); l.setForeground(new Color(238, 245, 255));
        return l;
    }

    static void style(JTable t) {
        t.setFont(new Font("SansSerif", Font.PLAIN, 13));
        t.setBackground(new Color(12, 18, 30)); t.setForeground(new Color(230, 238, 248)); t.setGridColor(new Color(39, 49, 66));
        t.setSelectionBackground(new Color(35, 92, 111)); t.setSelectionForeground(Color.WHITE);
        t.setFillsViewportHeight(true); t.setRowHeight(30); t.setShowVerticalLines(false);
        t.setIntercellSpacing(new Dimension(0, 1));
        t.getTableHeader().setFont(new Font("SansSerif", Font.BOLD, 12));
        t.getTableHeader().setBackground(new Color(24, 34, 52)); t.getTableHeader().setForeground(new Color(160, 207, 220));
        t.getTableHeader().setBorder(BorderFactory.createEmptyBorder(8, 6, 8, 6));
    }
}
