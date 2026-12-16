import javax.swing.*;
import java.awt.*;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

final class StartupScreen extends JPanel {
    private final Consumer<Boolean> onReady;
    private final JLabel status = new JLabel("Connecting to XAMPP MySQL...");
    private final JTextArea details = new JTextArea("Checking the database connection.");
    private final JProgressBar progress = new JProgressBar();
    private final Btn retry = new Btn("RETRY", new Color(40, 130, 180));
    private final Btn continueOffline = new Btn("CONTINUE OFFLINE", new Color(90, 90, 120));

    StartupScreen(Consumer<Boolean> onReady) {
        this.onReady = onReady;
        setOpaque(true);
        setBackground(new Color(5, 8, 17));
        setLayout(new GridBagLayout());

        JPanel card = new JPanel(new BorderLayout(0, 14));
        card.setBackground(new Color(9, 15, 29));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(80, 110, 150)),
                BorderFactory.createEmptyBorder(24, 28, 22, 28)));

        JLabel title = new JLabel("CINEMA RESERVATION");
        title.setForeground(new Color(255, 220, 150));
        title.setFont(new Font("SansSerif", Font.BOLD, 22));

        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        status.setForeground(new Color(230, 238, 250));
        status.setFont(new Font("SansSerif", Font.BOLD, 15));
        status.setAlignmentX(Component.LEFT_ALIGNMENT);
        details.setEditable(false);
        details.setFocusable(false);
        details.setLineWrap(true);
        details.setWrapStyleWord(true);
        details.setRows(2);
        details.setOpaque(false);
        details.setForeground(new Color(175, 190, 210));
        details.setFont(new Font("SansSerif", Font.PLAIN, 12));
        details.setAlignmentX(Component.LEFT_ALIGNMENT);
        text.add(title);
        text.add(Box.createVerticalStrut(18));
        text.add(status);
        text.add(Box.createVerticalStrut(8));
        text.add(details);

        progress.setIndeterminate(true);
        progress.setBorderPainted(false);
        progress.setForeground(new Color(55, 170, 220));
        progress.setBackground(new Color(26, 36, 54));
        progress.setPreferredSize(new Dimension(460, 8));

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        actions.setOpaque(false);
        retry.setVisible(false);
        continueOffline.setVisible(false);
        retry.addActionListener(e -> checkConnection());
        continueOffline.addActionListener(e -> finish(false));
        actions.add(retry);
        actions.add(continueOffline);

        JPanel bottom = new JPanel(new BorderLayout(0, 12));
        bottom.setOpaque(false);
        bottom.add(progress, BorderLayout.NORTH);
        bottom.add(actions, BorderLayout.SOUTH);
        card.add(text, BorderLayout.CENTER);
        card.add(bottom, BorderLayout.SOUTH);
        card.setPreferredSize(new Dimension(520, 270));
        add(card);
    }

    void start() {
        checkConnection();
    }

    private void checkConnection() {
        status.setText("Connecting to XAMPP MySQL...");
        details.setText("Checking the database and creating it if needed.");
        progress.setVisible(true);
        retry.setVisible(false);
        continueOffline.setVisible(false);

        new SwingWorker<Void, Void>() {
            protected Void doInBackground() throws Exception {
                MySqlDatabase.initialize();
                return null;
            }

            protected void done() {
                try {
                    get();
                    finish(true);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    showFailure("Connection check was interrupted.");
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    String message = cause == null ? e.getMessage() : cause.getMessage();
                    showFailure(message == null ? "Could not connect to MySQL." : message);
                }
            }
        }.execute();
    }

    private void showFailure(String message) {
        status.setText("MySQL is not connected");
        details.setText(message + "\nStart MySQL in XAMPP, then retry or continue offline.");
        progress.setVisible(false);
        retry.setVisible(true);
        continueOffline.setVisible(true);
    }

    void preparing(boolean connected) {
        status.setText("Preparing cinema...");
        details.setText(connected ? "Database connection is ready." : "Continuing offline.");
        progress.setVisible(true);
        retry.setVisible(false);
        continueOffline.setVisible(false);
    }

    void failed(String message) {
        showFailure(message);
    }

    private void finish(boolean connected) {
        preparing(connected);
        onReady.accept(connected);
    }
}
