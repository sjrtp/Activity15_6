import javax.swing.*;
import java.awt.*;
import java.util.Arrays;
import java.util.concurrent.ExecutionException;

final class AdminAccessDialog extends JDialog {
    private final Runnable onSuccess;
    private final JLabel heading = new JLabel("ADMIN ACCESS");
    private final JLabel status = new JLabel("Checking admin account...");
    private final JTextField username = new JTextField();
    private final JPasswordField password = new JPasswordField();
    private final JPasswordField confirmation = new JPasswordField();
    private final JPanel confirmationField = field("Confirm password", confirmation);
    private final Btn submit = new Btn("CHECKING...", new Color(40, 130, 180));
    private final Btn cancel = new Btn("CANCEL", new Color(90, 90, 120));
    private boolean accountExists, ready;
    private Timer reconnectTimer;
    private boolean checking;

    AdminAccessDialog(Frame owner, Runnable onSuccess) {
        super(owner, "Admin Access", true);
        this.onSuccess = onSuccess;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setResizable(false);

        JPanel card = new JPanel(new BorderLayout(0, 16));
        card.setBackground(new Color(9, 15, 29));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(80, 110, 150)),
                BorderFactory.createEmptyBorder(24, 28, 22, 28)));
        heading.setForeground(new Color(255, 220, 150));
        heading.setFont(new Font("SansSerif", Font.BOLD, 21));

        JPanel fields = new JPanel();
        fields.setOpaque(false);
        fields.setLayout(new BoxLayout(fields, BoxLayout.Y_AXIS));
        fields.add(field("Username", username));
        fields.add(Box.createVerticalStrut(12));
        fields.add(field("Password", password));
        fields.add(Box.createVerticalStrut(12));
        fields.add(confirmationField);
        fields.add(Box.createVerticalStrut(12));
        status.setForeground(new Color(190, 205, 224));
        status.setFont(new Font("SansSerif", Font.PLAIN, 12));
        status.setHorizontalAlignment(SwingConstants.CENTER);
        status.setAlignmentX(Component.CENTER_ALIGNMENT);
        fields.add(status);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        submit.setEnabled(false);
        submit.addActionListener(e -> submit());
        cancel.addActionListener(e -> dispose());
        buttons.add(cancel);
        buttons.add(submit);
        card.add(heading, BorderLayout.NORTH);
        card.add(fields, BorderLayout.CENTER);
        card.add(buttons, BorderLayout.SOUTH);
        setContentPane(card);
        getRootPane().setDefaultButton(submit);
        WindowSizing.fit(this, owner, new Dimension(500, 390), new Dimension(440, 340));
        checkAccount();
        reconnectTimer = new Timer(2000, e -> {
            if (ready || checking) return;
            checkAccount();
        });
        reconnectTimer.start();
        addWindowListener(new java.awt.event.WindowAdapter() {
            public void windowClosed(java.awt.event.WindowEvent e) {
                reconnectTimer.stop();
            }
        });
    }

    private JPanel field(String label, JTextField input) {
        JPanel row = new JPanel(new BorderLayout(0, 6));
        row.setOpaque(false);
        JLabel name = new JLabel(label);
        name.setForeground(new Color(205, 216, 230));
        input.setFont(new Font("SansSerif", Font.PLAIN, 14));
        input.setPreferredSize(new Dimension(420, 34));
        row.add(name, BorderLayout.NORTH);
        row.add(input, BorderLayout.CENTER);
        return row;
    }

    private void checkAccount() {
        ready = false;
        status.setForeground(new Color(190, 205, 224));
        submit.setText("CHECKING...");
        submit.setEnabled(false);
        status.setText("Checking whether an admin account exists...");
        new SwingWorker<Boolean, Void>() {
            protected Boolean doInBackground() throws Exception {
                MySqlDatabase.initialize();
                return AdminAccountRepository.hasAdmin();
            }

            protected void done() {
                try {
                    accountExists = get();
                    ready = true;
                    confirmationField.setVisible(!accountExists);
                    heading.setText(accountExists ? "ADMIN LOGIN" : "CREATE FIRST ADMIN");
                    status.setText(accountExists ? "Enter your admin credentials."
                            : "Create the first admin account. Username is prefilled.");
                    if (!accountExists) username.setText("dxsamxd");
                    submit.setText(accountExists ? "SIGN IN" : "CREATE ADMIN");
                    submit.setEnabled(true);
                    revalidate();
                    packHeight();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    showError("Admin account check was interrupted.");
                } catch (ExecutionException e) {
                    showError(errorMessage(e));
                }
            }
        }.execute();
    }

    private void submit() {
        if (!ready && "RETRY".equals(submit.getText())) {
            checkAccount();
            return;
        }
        String user = username.getText().trim();
        char[] secret = password.getPassword();
        char[] repeated = confirmation.getPassword();
        boolean creating = !accountExists;

        if (user.length() < 3 || user.length() > 64) {
            showError("Username must be between 3 and 64 characters.");
            clear(secret, repeated);
            return;
        }
        if (secret.length < 8) {
            showError("Password must be at least 8 characters.");
            clear(secret, repeated);
            return;
        }
        if (creating && !Arrays.equals(secret, repeated)) {
            showError("Passwords do not match.");
            clear(secret, repeated);
            return;
        }

        ready = false;
        submit.setEnabled(false);
        cancel.setEnabled(false);
        status.setText(creating ? "Creating admin account..." : "Checking credentials...");
        new SwingWorker<Boolean, Void>() {
            protected Boolean doInBackground() throws Exception {
                if (creating) {
                    AdminAccountRepository.create(user, secret);
                    return true;
                }
                return AdminAccountRepository.authenticate(user, secret);
            }

            protected void done() {
                clear(secret, repeated);
                password.setText("");
                confirmation.setText("");
                submit.setEnabled(true);
                cancel.setEnabled(true);
                try {
                    boolean accepted = get();
                    if (!accepted) {
                        ready = true;
                        status.setText("Invalid username or password.");
                        return;
                    }
                    if (creating) {
                        accountExists = true;
                        ready = true;
                        confirmationField.setVisible(false);
                        heading.setText("ADMIN LOGIN");
                        status.setText("Admin created. Sign in to continue.");
                        submit.setText("SIGN IN");
                        revalidate();
                        packHeight();
                        return;
                    }
                    dispose();
                    onSuccess.run();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    showError("Admin request was interrupted.");
                } catch (ExecutionException e) {
                    showError(errorMessage(e));
                }
            }
        }.execute();
    }

    private void showError(String message) {
        ready = false;
        status.setForeground(new Color(255, 155, 145));
        status.setText("Error: " + message);
        submit.setText("RETRY");
        submit.setEnabled(true);
        cancel.setEnabled(true);
    }

    private String errorMessage(ExecutionException error) {
        Throwable cause = error.getCause();
        String message = cause == null ? error.getMessage() : cause.getMessage();
        if (message == null || message.isBlank()) return "Could not access the database.";
        return message.length() > 100 ? message.substring(0, 97) + "..." : message;
    }

    private void clear(char[]... values) {
        for (char[] value : values) Arrays.fill(value, '\0');
    }

    private void packHeight() {
        WindowSizing.fit(this, getOwner(), new Dimension(500,
                confirmationField.isVisible() ? 390 : 340), new Dimension(440, 340));
    }
}
