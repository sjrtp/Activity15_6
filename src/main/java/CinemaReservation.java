import javax.swing.*;
import javax.swing.Timer;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.logging.Level;
import java.util.logging.Logger;

// main window: connects the cinema, the menus and the storage
public class CinemaReservation extends JFrame {
    private static final DateTimeFormatter MOVIE_DATE = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy");
    private static final DateTimeFormatter MOVIE_TIME = DateTimeFormatter.ofPattern("h:mm a");
    final MySqlBookingRepository repo = new MySqlBookingRepository();
    final Cinema3D cinema = new Cinema3D(repo);
    final Neon title = new Neon();
    final Btn list = new Btn("LIST", new Color(0, 140, 190)),
            view = new Btn("3D PREVIEW", new Color(70, 110, 190)),
            movies = new Btn("CHANGE MOVIE", new Color(40, 145, 105)),
            reset = new Btn("RESET CAMERA", new Color(60, 90, 160)),
            leave = new Btn("LEAVE SEAT", new Color(170, 90, 40)),
            unselect = new Btn("CLEAR SELECTION", new Color(90, 90, 120)),
            book = new Btn("BOOK TICKETS", new Color(30, 170, 100)), update = new Btn("UPDATE", new Color(50, 110, 210)), delete = new Btn("DELETE", new Color(200, 50, 70));
    final ToggleSwitch hideNumbers = new ToggleSwitch("HIDE SEAT NUMBERS");
    final ToggleSwitch availableOnly = new ToggleSwitch("AVAILABLE SEATS ONLY");
    final ToggleSwitch houseLights = new ToggleSwitch("LIGHTS");
    final FormPanel form = new FormPanel();
    final ListPanel listP = new ListPanel(repo);
    final ConfirmPanel confirm = new ConfirmPanel();
    final Drawer formD, listD, confirmD;
    final JPanel root;
    final DatabaseNotice databaseNotice = new DatabaseNotice();
    final StartupScreen startupScreen = new StartupScreen(this::databaseReady);
    final MovieSelectionPanel movieSelectionPanel = new MovieSelectionPanel(this::selectMovie);
    final AdminIconButton adminIcon = new AdminIconButton();
    MovieShowing selectedMovie;
    Booking editing;
    Timer toastTimer, databaseMonitor, showingExpiryTimer;
    boolean databaseConnected = true, reconnecting;
    String lastReconnectError;
    static final Logger LOG = Logger.getLogger(CinemaReservation.class.getName());

    CinemaReservation() {
        super("Cinema Seat Reservation System");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter() {
            public void windowClosing(java.awt.event.WindowEvent e) {
                if (databaseMonitor != null) databaseMonitor.stop();
                if (showingExpiryTimer != null) showingExpiryTimer.stop();
            }
        });
        root = new JPanel(null) {
            public boolean isOptimizedDrawingEnabled() { return false; }

            public void doLayout() {
                int w = getWidth(), h = getHeight(), x = w - 16;
                cinema.setBounds(0, 0, w, h);
                cinema.layoutSelectedSeatsPanel();
                databaseNotice.layoutAt(w, h);
                startupScreen.setBounds(0, 0, w, h);
                movieSelectionPanel.setBounds(0, 0, w, h);
                adminIcon.setBounds(16, 14, 44, 44);
                title.setBounds(0, 6, w, 150);
                for (Btn b : new Btn[]{list, view, movies}) {
                    if (!b.isVisible()) continue;
                    int bw = b == view ? 138 : b == movies ? 176 : 90;
                    x -= bw;
                    b.setBounds(x, 16, bw, 46);
                    x -= 10;
                }
                if (hideNumbers.isVisible()) hideNumbers.setBounds(w - 254, 64, 236, 38);
                if (availableOnly.isVisible()) availableOnly.setBounds(w - 254, 106, 236, 38);
                if (houseLights.isVisible()) houseLights.setBounds(w - 254, 148, 236, 38);
                int resetX = w - 166;
                if (reset.isVisible()) reset.setBounds(resetX, h - 84, 150, 56);
                if (leave.isVisible()) {
                    if (reset.isVisible()) leave.setBounds(resetX - 140, h - 84, 130, 56);
                    else leave.setBounds(resetX, h - 84, 150, 56);
                }
                boolean overviewActions = !cinema.twoDView && cinema.mode == Cinema3D.MAP
                        && !cinema.selection.isEmpty() && unselect.isVisible();
                if (overviewActions) {
                    int actionCount = 0;
                    for (Btn b : new Btn[]{unselect, update, delete}) if (b.isVisible()) actionCount++;
                    x = (w - (actionCount * 190 + Math.max(0, actionCount - 1) * 16)) / 2;
                    for (Btn b : new Btn[]{unselect, update, delete}) {
                        if (!b.isVisible()) continue;
                        b.setBounds(x, 150, 190, 52);
                        x += 206;
                    }
                }
                int n = 0;
                for (Btn b : new Btn[]{unselect, book, update, delete}) {
                    if (!b.isVisible()) continue;
                    if (overviewActions && (b == unselect || b == update || b == delete)) continue;
                    n++;
                }
                int bottomX = (w - (n * 190 + Math.max(0, n - 1) * 16)) / 2;
                for (Btn b : new Btn[]{unselect, book, update, delete}) {
                    if (!b.isVisible()) continue;
                    if (overviewActions && (b == unselect || b == update || b == delete)) continue;
                    b.setBounds(bottomX, h - 84, 190, 56);
                    bottomX += 206;
                }
                for (Drawer d : new Drawer[]{formD, listD, confirmD}) d.place(w, h);
            }
        };
        Runnable relayout = () -> {
            updateMenuAnimation();
            root.doLayout();
            root.repaint();
        };
        formD = new Drawer(form, 470, 540, true, relayout);
        listD = new Drawer(listP, 740, 470, false, relayout);
        confirmD = new Drawer(confirm, 470, 240, false, relayout);
        houseLights.setSelected(true);
        houseLights.setToolTipText("Turn auditorium lights on or off");
        availableOnly.setToolTipText("Hide booked seats in 2D and 3D");
        movies.setToolTipText("Go back and choose a different movie.");
        for (JComponent c : new JComponent[]{formD, listD, confirmD, title, list, view, movies, hideNumbers, availableOnly, houseLights, reset, leave, unselect, book, update, delete, cinema}) root.add(c);
        root.add(movieSelectionPanel);
        root.add(adminIcon);
        root.add(startupScreen);
        root.add(databaseNotice);
        root.setComponentZOrder(movieSelectionPanel, 0);
        root.setComponentZOrder(adminIcon, 0);
        root.setComponentZOrder(databaseNotice, 0);
        root.setComponentZOrder(startupScreen, 0);
        setContentPane(root);
        reset.setVisible(false);
        leave.setVisible(false);

        cinema.onPick = (r, c) -> sync();
        cinema.onMode = () -> { updateCameraButtons(); sync(); };
        cinema.onCameraChange = this::updateCameraButtons;
        cinema.selectedSeatsPanel.onPreview = () -> {
            if (cinema.twoDView) cinema.toggleView();
            else cinema.previewSelection();
        };
        cinema.selectedSeatsPanel.onBack = cinema::returnTo2D;
        form.onSave = this::save;
        form.onClose = this::closeAll;
        listP.onClose = this::closeAll;
        listP.onPick = b -> { closeAll(); if (cinema.mode == Cinema3D.MAP) cinema.selectBooking(b); };
        confirm.onClose = this::closeAll;
        confirm.onYes = this::confirmDelete;
        reset.addActionListener(e -> cinema.reset());
        leave.addActionListener(e -> cinema.leave());
        unselect.addActionListener(e -> cinema.clearSelection());
        hideNumbers.addActionListener(e -> {
            cinema.hideSeatNumbers = hideNumbers.isSelected();
            cinema.repaint();
        });
        availableOnly.addActionListener(e -> {
            cinema.seatVisibilityMode = availableOnly.isSelected()
                    ? Cinema3D.SHOW_AVAILABLE_SEATS : Cinema3D.SHOW_ALL_SEATS;
            cinema.clearSelection();
            cinema.repaint();
        });
        houseLights.addActionListener(e -> cinema.setHouseLights(houseLights.isSelected()));
        list.addActionListener(e -> toggleList());
        movies.addActionListener(e -> showMovies());
        view.addActionListener(e -> {
            if (cinema.twoDView) cinema.show3DOverview();
            else cinema.returnTo2D();
        });
        book.addActionListener(e -> openForm(null));
        update.addActionListener(e -> openForm(current()));
        delete.addActionListener(e -> askDelete());
        adminIcon.addActionListener(e -> new AdminAccessDialog(this,
                () -> new AdminManagementDialog(this, this::refreshCustomerMovies, this::refreshSeatPrices,
                        repo, this::refreshBookings)
                        .setVisible(true)).setVisible(true));
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "close");
        root.getActionMap().put("close", new AbstractAction() { public void actionPerformed(ActionEvent e) { closeAll(); } });

        sync();
        WindowSizing.fitAspectRatio(this, null, 1360, 1280, 16, 9);
    }

    Booking current() { return cinema.selR < 0 ? null : repo.at(cinema.selR, cinema.selC); }

    void updateMenuAnimation() {
        cinema.setMenuAnimating(formD.isVisible() || listD.isVisible() || confirmD.isVisible());
    }

    void updateCameraButtons() {
        boolean canLeave = cinema.canLeave() && !cinema.twoDView;
        boolean showReset = !cinema.twoDView && cinema.cameraMoved();
        boolean showView = !cinema.chairPreview;
        boolean showHideNumbers = !cinema.twoDView && cinema.mode == Cinema3D.MAP && !cinema.chairPreview;
        boolean showHouseLights = showHideNumbers;
        boolean showAvailableOnly = cinema.mode == Cinema3D.MAP && !cinema.chairPreview;
        boolean showChairPreview = cinema.mode == Cinema3D.MAP && !cinema.selection.isEmpty()
                && !formD.shown() && !listD.shown() && !confirmD.shown();
        boolean showBackTo2D = !cinema.twoDView && cinema.chairPreview && cinema.mode != Cinema3D.MAP;
        boolean layoutChanged = leave.isVisible() != canLeave || reset.isVisible() != showReset
                || view.isVisible() != showView || hideNumbers.isVisible() != showHideNumbers
                || houseLights.isVisible() != showHouseLights
                || availableOnly.isVisible() != showAvailableOnly
                || cinema.selectedSeatsPanel.preview.isVisible() != showChairPreview
                || cinema.selectedSeatsPanel.backVisible != showBackTo2D;
        reset.setVisible(showReset);
        leave.setVisible(canLeave);
        leave.setEnabled(canLeave);
        view.setVisible(showView);
        view.setEnabled(true);
        cinema.selectedSeatsPanel.setPreviewVisible(showChairPreview);
        cinema.selectedSeatsPanel.setBackVisible(showBackTo2D);
        hideNumbers.setVisible(showHideNumbers);
        availableOnly.setVisible(showAvailableOnly);
        houseLights.setVisible(showHouseLights);
        view.setText(cinema.twoDView ? "3D PREVIEW" : (cinema.chairPreview ? "GO BACK" : "2D SEAT MAP"));
        view.repaint();
        if (layoutChanged) {
            root.doLayout();
            root.repaint();
        }
    }

    // menu
    void sync() {
        int r = cinema.selR, c = cinema.selC;
        Booking b = current();
        boolean busy = formD.shown() || listD.shown() || confirmD.shown();
        cinema.locked = busy;
        list.setVisible(false);
        movies.setVisible(selectedMovie != null && cinema.selection.isEmpty() && cinema.selR < 0
                && !movieSelectionPanel.isVisible() && !busy);
        updateCameraButtons();
        boolean seatMap = cinema.mode == Cinema3D.MAP;
        boolean sitting = !cinema.twoDView && (cinema.mode == Cinema3D.VIEW || cinema.mode == Cinema3D.FLY && cinema.dir > 0);
        unselect.setVisible(seatMap && !cinema.selection.isEmpty() && !busy);
        book.setVisible((seatMap || sitting) && !cinema.selection.isEmpty() && b == null && !busy);
        book.setText(cinema.selection.size() == 1 ? "BOOK TICKET" : "BOOK TICKETS");
        update.setVisible(false);
        delete.setVisible(false);
        if (r < 0) {
            title.text = "SELECT YOUR SEAT";
            title.sub = selectedMovie == null
                    ? "SELECT ANY AVAILABLE SEATS"
                    : movieDetails(selectedMovie) + "\nSELECT SEATS TO SEE TOTAL";
        }
        else if (b == null) {
            double price = 0;
            for (Booking.Seat seat : cinema.selection) price += Booking.seatPrice(seat.row(), seat.col());
            title.text = cinema.selection.size() + (cinema.selection.size() == 1 ? " SEAT SELECTED" : " SEATS SELECTED");
            title.sub = selectedMovie == null
                    ? "TOTAL " + Booking.money(price)
                    : movieDetails(selectedMovie) + "\nTOTAL " + Booking.money(price);
        } else {
            title.text = b.ticketCount() + (b.ticketCount() == 1 ? " TICKET BOOKED" : " TICKETS BOOKED");
            title.sub = "BOOKING " + b.reference() + "   " + b.ticket.name().toUpperCase()
                    + "   " + Booking.money(b.total());
        }
        title.setToolTipText(selectedMovie == null ? null : selectedMovie.title());
        root.doLayout();
        root.repaint();
    }

    private String movieDetails(MovieShowing movie) {
        String endTime = MOVIE_TIME.format(movie.endAt().toLocalTime());
        if (!movie.endAt().toLocalDate().equals(movie.date())) endTime += " (next day)";
        return movie.title() + "\n" + MOVIE_DATE.format(movie.date()) + "  |  "
                + MOVIE_TIME.format(movie.time()) + " - " + endTime + "  |  " + movie.room();
    }

    void toast(String m) {
        title.sub = m;
        title.repaint();
        if (toastTimer != null) toastTimer.stop();
        toastTimer = new Timer(3500, e -> sync());
        toastTimer.setRepeats(false);
        toastTimer.start();
    }

    void closeAll() {
        formD.slide(false); listD.slide(false); confirmD.slide(false);
        sync();
    }

    // create or update
    void openForm(Booking old) {
        editing = old;
        if (selectedMovie == null) {
            form.showError("Select a movie showing before booking seats.");
            return;
        }
        form.load(List.copyOf(cinema.selection), old, selectedMovie.id());
        listD.slide(false); confirmD.slide(false); formD.slide(true);
        sync();
        form.paidF.requestFocusInWindow();
    }

    void save(Booking b) {
        Booking old = editing;
        if (selectedMovie == null) {
            form.showError("Select a movie showing before booking seats.");
            return;
        }
        if (!selectedMovie.isAvailableNow()) {
            form.showError("This movie showing has ended. It can no longer accept bookings.");
            return;
        }
        for (Booking.Seat seat : b.seats) {
            Booking existing = repo.at(selectedMovie.id(), seat.row(), seat.col());
            if (existing != null && (old == null || existing.id != old.id)) {
                form.showError("Seat " + seat.label() + " is no longer available.");
                return;
            }
        }
        try {
            if (old == null) repo.add(b);
            else { b.id = old.id; repo.save(b); }
        } catch (RuntimeException e) {
            form.showError(e.getMessage());
            return;
        }
        closeAll();
        cinema.invalidate3D();
        toast(old == null
                ? b.ticketCount() + " TICKETS BOOKED   TOTAL " + Booking.money(b.total()) + "   CHANGE " + Booking.money(b.change())
                : "BOOKING UPDATED   " + b.ticketCount() + " TICKETS");
        if (old == null) new TicketDialog(this, b, selectedMovie, this::finishCustomerSession).setVisible(true);
    }

    // delete
    void askDelete() {
        Booking b = current();
        if (b == null) return;
        confirm.ask(b);
        formD.slide(false); listD.slide(false); confirmD.slide(true);
        sync();
    }

    void confirmDelete() {
        Booking b = current();
        if (b != null) repo.remove(b.id);
        closeAll();
        cinema.invalidate3D();
        toast("BOOKING DELETED");
    }

    // read
    void toggleList() {
        if (listD.shown()) { closeAll(); return; }
        listP.reload();
        formD.slide(false); confirmD.slide(false); listD.slide(true);
        sync();
    }

    void preload3D() {
        root.doLayout();
        cinema.preloadFrame(cinema.getWidth(), cinema.getHeight());
        cinema.initial3DFrameReady = true;
    }

    void showDatabaseNotice(boolean connected) {
        databaseConnected = connected;
        databaseNotice.showStatus(connected);
        databaseMonitor = new Timer(5000, e -> checkDatabaseStatus());
        databaseMonitor.setInitialDelay(5000);
        databaseMonitor.start();
    }

    void databaseReady(boolean connected) {
        if (!isDisplayable()) return;
        if (connected) {
            startupScreen.preparing(true);
            new SwingWorker<Void, Void>() {
                protected Void doInBackground() throws Exception {
                    repo.loadAll();
                    return null;
                }

                protected void done() {
                    try {
                        get();
                        finishDatabaseReady(true);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        startupScreen.failed("Booking data loading was interrupted.");
                    } catch (ExecutionException e) {
                        Throwable cause = e.getCause();
                        startupScreen.failed(cause == null ? "Could not load bookings." : cause.getMessage());
                    }
                }
            }.execute();
            return;
        }
        finishDatabaseReady(false);
    }

    private void finishDatabaseReady(boolean connected) {
        preload3D();
        startupScreen.setVisible(false);
        movieSelectionPanel.setVisible(true);
        if (connected) movieSelectionPanel.loadMovies();
        else movieSelectionPanel.showOffline();
        showDatabaseNotice(connected);
        startShowingExpiryMonitor();
    }

    private void startShowingExpiryMonitor() {
        if (showingExpiryTimer != null) showingExpiryTimer.stop();
        showingExpiryTimer = new Timer(1000, e -> {
            if (selectedMovie != null && !selectedMovie.isAvailableNow()) {
                selectedMovie = null;
                repo.setShowing(-1);
                cinema.returnTo2DNow();
                cinema.clearSelection();
                cinema.invalidate3D();
                movieSelectionPanel.setVisible(true);
                movieSelectionPanel.showMessage("SHOWING HAS ENDED",
                        "This movie showing is no longer available.");
                movieSelectionPanel.loadMovies();
                sync();
            }
        });
        showingExpiryTimer.start();
    }

    void selectMovie(MovieShowing movie) {
        if (movie == null || !movie.isAvailableNow()) {
            movieSelectionPanel.showMessage("SHOWING HAS ENDED",
                    "This movie showing can no longer accept bookings.");
            movieSelectionPanel.loadMovies();
            return;
        }
        selectedMovie = movie;
        repo.setShowing(movie.id());
        movieSelectionPanel.setVisible(false);
        sync();
    }

    void refreshCustomerMovies() {
        if (!movieSelectionPanel.isVisible()) {
            selectedMovie = null;
            repo.setShowing(-1);
            cinema.clearSelection();
            movieSelectionPanel.setVisible(true);
        }
        movieSelectionPanel.loadMovies();
        sync();
    }

    void refreshSeatPrices() {
        sync();
        cinema.repaint();
    }

    void refreshBookings() {
        listP.reload();
        cinema.invalidate3D();
        sync();
    }

    private void finishCustomerSession() {
        if (toastTimer != null) toastTimer.stop();
        selectedMovie = null;
        repo.setShowing(-1);
        cinema.returnTo2DNow();
        cinema.clearSelection();
        cinema.invalidate3D();
        movieSelectionPanel.setVisible(true);
        movieSelectionPanel.showThankYou();
        sync();
    }

    void showMovies() {
        if (selectedMovie == null || !cinema.selection.isEmpty() || cinema.selR >= 0) return;
        movieSelectionPanel.setVisible(true);
        movieSelectionPanel.loadMovies();
        sync();
    }

    void checkDatabaseStatus() {
        if (reconnecting) return;
        reconnecting = true;
        boolean wasConnected = databaseConnected;
        new SwingWorker<Void, Void>() {
            protected Void doInBackground() throws Exception {
                if (wasConnected) MySqlDatabase.checkConnection();
                else {
                    MySqlDatabase.initialize();
                    repo.loadAll();
                }
                return null;
            }

            protected void done() {
                reconnecting = false;
                try {
                    get();
                    lastReconnectError = null;
                    if (!databaseConnected) {
                        databaseConnected = true;
                        if (isDisplayable()) databaseNotice.showStatus(true);
                        if (movieSelectionPanel.isVisible()) movieSelectionPanel.loadMovies();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    LOG.log(Level.WARNING, "MySQL status check was interrupted.", e);
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    String message = cause == null ? e.getMessage() : cause.getMessage();
                    if (message != null && !message.equals(lastReconnectError)) {
                        LOG.log(Level.WARNING, "MySQL status check failed: {0}", message);
                        lastReconnectError = message;
                    }
                    if (databaseConnected) {
                        databaseConnected = false;
                        if (isDisplayable()) databaseNotice.showStatus(false);
                        if (movieSelectionPanel.isVisible()) movieSelectionPanel.showOffline();
                    }
                }
            }
        }.execute();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            CinemaReservation app = new CinemaReservation();
            app.setVisible(true);
            app.root.doLayout();
            app.startupScreen.start();
        });
    }
}
