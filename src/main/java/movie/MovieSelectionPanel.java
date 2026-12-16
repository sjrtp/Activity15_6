import javax.swing.*;
import java.awt.*;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

final class MovieSelectionPanel extends JPanel {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a");
    private static final long SLIDE_DURATION_NANOS = 220_000_000L;
    private final Consumer<MovieShowing> onSelect;
    private final CardLayout contentLayout = new CardLayout();
    private final JPanel content = new JPanel(contentLayout);
    private final JPanel titleBlock = new JPanel(new GridLayout(2, 1, 0, 8));
    private final JPanel cards = new JPanel(null);
    private final JPanel listPanel = new JPanel();
    private final JScrollPane listScroll = new JScrollPane(listPanel);
    private final JButton changeLayout = new JButton("Change Layout");
    private final List<MovieCard> movieCards = new ArrayList<>();
    private final JLabel message = new JLabel("", SwingConstants.CENTER);
    private final JLabel detail = new JLabel("", SwingConstants.CENTER);
    private final Btn refresh = new Btn("REFRESH MOVIES", new Color(60, 100, 170));
    private final JButton previousMovie = navigationButton("‹", "Previous movie");
    private final JButton nextMovie = navigationButton("›", "Next movie");
    private final Timer cardAnimation = new Timer(16, e -> animateCards());
    private final Timer slideAnimation = new Timer(16, e -> animateSlide());
    private Timer thankYouTimer;
    private Timer expiryTimer;
    private int currentIndex;
    private int dragStartScreenX;
    private int dragStartScreenY;
    private boolean draggedGesture;
    private boolean loading;
    private boolean listMode;
    private List<MovieShowing> availableMovies = new ArrayList<>();
    private long slideStartedAt;
    private int pendingSteps;
    private final CarouselAnimationLayer animationLayer = new CarouselAnimationLayer();
    private List<Component> carouselViews = new ArrayList<>();

    MovieSelectionPanel(Consumer<MovieShowing> onSelect) {
        this.onSelect = onSelect;
        setOpaque(true);
        setBackground(new Color(5, 8, 17));
        setLayout(new BorderLayout());

        JLabel heading = new JLabel("CHOOSE A MOVIE", SwingConstants.CENTER);
        heading.setForeground(new Color(255, 246, 228));
        heading.setFont(new Font("Serif", Font.BOLD, 38));
        JLabel subtitle = new JLabel("Use the arrows or swipe to browse movies.", SwingConstants.CENTER);
        subtitle.setForeground(new Color(190, 205, 224));
        subtitle.setFont(new Font("SansSerif", Font.BOLD, 17));
        titleBlock.setOpaque(false);
        titleBlock.add(heading);
        titleBlock.add(subtitle);
        JPanel header = new JPanel(new BorderLayout(0, 10));
        header.setOpaque(false);
        header.setBorder(BorderFactory.createEmptyBorder(12, 24, 18, 24));
        JPanel headerActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        headerActions.setOpaque(false);
        changeLayout.setFont(new Font("SansSerif", Font.BOLD, 18));
        changeLayout.setVisible(false);
        changeLayout.setForeground(new Color(235, 243, 255));
        changeLayout.setBackground(new Color(22, 75, 120));
        changeLayout.setPreferredSize(new Dimension(220, 56));
        changeLayout.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(95, 180, 245), 2, true),
                BorderFactory.createEmptyBorder(8, 16, 8, 16)));
        changeLayout.setFocusPainted(false);
        changeLayout.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        changeLayout.setToolTipText("Switch between carousel and list layouts");
        changeLayout.addActionListener(e -> toggleLayout());
        headerActions.add(changeLayout);
        header.add(headerActions, BorderLayout.NORTH);
        header.add(titleBlock, BorderLayout.CENTER);
        add(header, BorderLayout.NORTH);

        cards.setOpaque(false);
        listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS));
        listPanel.setOpaque(false);
        listScroll.setBorder(BorderFactory.createEmptyBorder());
        listScroll.setOpaque(false);
        listScroll.getViewport().setOpaque(false);
        listScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        listScroll.getVerticalScrollBar().setUnitIncrement(24);
        previousMovie.addActionListener(e -> showMovieAt(currentIndex - 1, -1));
        nextMovie.addActionListener(e -> showMovieAt(currentIndex + 1, 1));
        cards.addComponentListener(new ComponentAdapter() {
            public void componentResized(ComponentEvent e) {
                if (!slideAnimation.isRunning()) layoutCarousel();
            }
        });
        installCarouselGestures(cards, null);
        content.add(emptyState(), "empty");
        content.add(cards, "movies");
        content.add(listScroll, "list");
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(0, 32, 72, 32));
        add(content, BorderLayout.CENTER);

        refresh.addActionListener(e -> loadMovies());
        expiryTimer = new Timer(5000, e -> {
            if (isVisible() && thankYouTimer == null) removeExpiredCards();
        });
        expiryTimer.start();
    }

    void showOffline() {
        showMessage("DATABASE NOT CONNECTED", "The movie list will load when MySQL reconnects.");
    }

    private void selectIfAvailable(MovieShowing movie) {
        if (movie == null || movie.endAt() == null
                || !movie.endAt().isAfter(LocalDateTime.now())) {
            showMessage("SHOWING HAS ENDED", "This movie showing can no longer accept bookings.");
            removeExpiredCards();
            return;
        }
        chooseShowing(movie);
    }

    private void chooseShowing(MovieShowing selected) {
        List<MovieShowing> choices = new ArrayList<>();
        for (MovieShowing movie : availableMovies) {
            if (!isSameShowingGroup(movie, selected)) continue;
            if (movie.endAt() != null && movie.endAt().isAfter(java.time.LocalDateTime.now())) {
                choices.add(movie);
            }
        }
        choices.sort((a, b) -> {
            int date = a.date().compareTo(b.date());
            if (date != 0) return date;
            int time = a.time().compareTo(b.time());
            if (time != 0) return time;
            return a.room().compareToIgnoreCase(b.room());
        });
        if (choices.isEmpty()) {
            showMessage("SHOWING HAS ENDED", "This movie showing can no longer accept bookings.");
            return;
        }

        class AvailabilityState {
            Map<Long, Integer> bookedSeats = Map.of();
            boolean loaded;
        }
        AvailabilityState availability = new AvailabilityState();
        int seatCapacity = Cinema3D.ROWS * Cinema3D.COLS;
        Window owner = SwingUtilities.getWindowAncestor(this);
        JDialog dialog = new JDialog(owner,
                "Choose Movie Time", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setLayout(new BorderLayout(12, 12));
        Dimension minimumDialogSize = new Dimension(520, 540);

        Font titleFont = new Font("SansSerif", Font.BOLD, 20);
        List<String> titleLines = wrapTitle(selected.title(), getFontMetrics(titleFont), 480, 2);
        JTextArea title = new JTextArea(String.join("\n", titleLines),
                Math.max(1, titleLines.size()), 40);
        title.setFont(titleFont);
        title.setEditable(false);
        title.setFocusable(false);
        title.setLineWrap(true);
        title.setWrapStyleWord(true);
        title.setOpaque(false);
        title.setBorder(BorderFactory.createEmptyBorder(16, 16, 4, 16));
        dialog.add(title, BorderLayout.NORTH);

        JPanel schedule = new JPanel(new BorderLayout(10, 10));
        schedule.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
        schedule.setOpaque(false);

        java.util.LinkedHashMap<java.time.LocalDate, java.util.List<MovieShowing>> byDate =
                new java.util.LinkedHashMap<>();
        for (MovieShowing choice : choices) {
            byDate.computeIfAbsent(choice.date(), ignored -> new ArrayList<>()).add(choice);
        }
        List<java.time.LocalDate> dateItems = new ArrayList<>(byDate.keySet());
        JComboBox<String> dateSelect = new JComboBox<>();
        java.time.format.DateTimeFormatter dateFormat =
                java.time.format.DateTimeFormatter.ofPattern("MMMM d, yyyy");
        for (java.time.LocalDate date : dateItems) {
            String weekday = date.getDayOfWeek().getDisplayName(
                    java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH);
            dateSelect.addItem(dateFormat.format(date) + " - " + weekday);
        }
        dateSelect.setOpaque(true);
        dateSelect.setBackground(AdminTheme.isDark()
                ? new Color(21, 31, 48) : Color.WHITE);
        dateSelect.setForeground(AdminTheme.isDark()
                ? new Color(245, 248, 255) : new Color(31, 42, 58));
        dateSelect.setBorder(BorderFactory.createLineBorder(
                AdminTheme.isDark() ? new Color(95, 125, 165) : new Color(180, 190, 202)));

        DefaultListModel<MovieShowing> timeModel = new DefaultListModel<>();
        JList<MovieShowing> scheduleList = new JList<>(timeModel);
        scheduleList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        scheduleList.setVisibleRowCount(6);
        scheduleList.setOpaque(true);
        scheduleList.setBackground(AdminTheme.isDark()
                ? new Color(21, 31, 48) : Color.WHITE);
        scheduleList.setForeground(AdminTheme.isDark()
                ? new Color(245, 248, 255) : new Color(31, 42, 58));
        Btn choose = new Btn("NEXT", new Color(40, 145, 105));
        choose.setEnabled(false);
        JLabel availabilityStatus = new JLabel("Checking seat availability...");
        scheduleList.setCellRenderer(new DefaultListCellRenderer() {
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                           boolean selected, boolean focused) {
                MovieShowing movie = (MovieShowing) value;
                String end = TIME.format(movie.endAt().toLocalTime());
                if (!movie.endAt().toLocalDate().equals(movie.date())) end += " (next day)";
                int remaining = Math.max(0, seatCapacity
                        - availability.bookedSeats.getOrDefault(movie.id(), 0));
                boolean full = availability.loaded && remaining == 0;
                String text = TIME.format(movie.time()) + " - " + end
                        + "  |  " + movie.room()
                        + (availability.loaded
                        ? full ? "  |  FULL"
                        : "  |  " + remaining + (remaining == 1 ? " seat left" : " seats left")
                        : "");
                JLabel label = (JLabel) super.getListCellRendererComponent(
                        list, text, index, selected, focused);
                label.setFont(new Font("SansSerif", Font.BOLD, 15));
                label.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
                label.setForeground(full
                        ? (AdminTheme.isDark() ? new Color(135, 145, 160) : new Color(120, 125, 135))
                        : (AdminTheme.isDark() || selected
                        ? new Color(245, 248, 255) : new Color(31, 42, 58)));
                label.setBackground(full
                        ? (AdminTheme.isDark() ? new Color(15, 22, 35) : new Color(235, 237, 240))
                        : selected
                        ? (AdminTheme.isDark() ? new Color(39, 93, 154) : new Color(190, 218, 247))
                        : (AdminTheme.isDark() ? new Color(21, 31, 48) : Color.WHITE));
                label.setOpaque(true);
                label.setEnabled(!full);
                label.setToolTipText(full ? "This showing is full." : null);
                return label;
            }
        });
        Runnable loadTimes = () -> {
            timeModel.clear();
            scheduleList.clearSelection();
            int dateIndex = dateSelect.getSelectedIndex();
            if (dateIndex < 0 || dateIndex >= dateItems.size()) return;
            if (!availability.loaded) return;
            java.time.LocalDate date = dateItems.get(dateIndex);
            List<MovieShowing> times = byDate.get(date);
            times.sort((a, b) -> a.time().compareTo(b.time()));
            int firstAvailable = -1;
            for (MovieShowing time : times) {
                int remaining = Math.max(0,
                        seatCapacity - availability.bookedSeats.getOrDefault(time.id(), 0));
                timeModel.addElement(time);
                if (firstAvailable < 0 && remaining > 0) firstAvailable = timeModel.size() - 1;
            }
            if (firstAvailable >= 0) {
                scheduleList.setSelectedIndex(firstAvailable);
            } else {
                availabilityStatus.setText("All showings on this date are full.");
            }
        };
        dateSelect.addActionListener(e -> loadTimes.run());
        scheduleList.addListSelectionListener(event -> {
            if (event.getValueIsAdjusting()) return;
            MovieShowing movie = scheduleList.getSelectedValue();
            if (movie == null || !availability.loaded) {
                choose.setEnabled(false);
                return;
            }
            int remaining = Math.max(0,
                    seatCapacity - availability.bookedSeats.getOrDefault(movie.id(), 0));
            if (remaining == 0) {
                scheduleList.clearSelection();
                choose.setEnabled(false);
                availabilityStatus.setText("That showing is full. Choose another time.");
                return;
            }
            choose.setEnabled(movie.isAvailableNow());
            availabilityStatus.setText(remaining + (remaining == 1 ? " seat left." : " seats left."));
        });

        JPanel dateRow = new JPanel(new BorderLayout(8, 0));
        dateRow.setOpaque(false);
        JLabel dateLabel = new JLabel("CHOOSE DATE AND TIME");
        dateLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
        dateRow.add(dateLabel, BorderLayout.NORTH);
        dateRow.add(dateSelect, BorderLayout.CENTER);
        schedule.add(dateRow, BorderLayout.NORTH);

        JScrollPane scroll = new JScrollPane(scheduleList);
        scroll.setOpaque(true);
        scroll.setBackground(AdminTheme.isDark()
                ? new Color(21, 31, 48) : Color.WHITE);
        scroll.getViewport().setOpaque(true);
        scroll.getViewport().setBackground(AdminTheme.isDark()
                ? new Color(21, 31, 48) : Color.WHITE);
        javax.swing.border.TitledBorder titleBorder =
                BorderFactory.createTitledBorder("Available times");
        titleBorder.setTitleColor(AdminTheme.isDark()
                ? new Color(245, 248, 255) : new Color(31, 42, 58));
        titleBorder.setBorder(BorderFactory.createLineBorder(
                AdminTheme.isDark() ? new Color(95, 125, 165) : new Color(180, 190, 202)));
        scroll.setBorder(titleBorder);
        schedule.add(scroll, BorderLayout.CENTER);
        schedule.add(availabilityStatus, BorderLayout.SOUTH);
        dialog.add(schedule, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 10));
        Btn cancel = new Btn("CANCEL", new Color(90, 90, 120));
        cancel.addActionListener(e -> dialog.dispose());
        choose.addActionListener(e -> {
            MovieShowing movie = scheduleList.getSelectedValue();
            int remaining = movie == null ? 0
                    : Math.max(0, seatCapacity - availability.bookedSeats.getOrDefault(movie.id(), 0));
            if (!availability.loaded || movie == null || remaining == 0 || !movie.isAvailableNow()) {
                scheduleList.requestFocusInWindow();
                return;
            }
            dialog.dispose();
            onSelect.accept(movie);
        });
        actions.add(cancel);
        actions.add(choose);
        dialog.add(actions, BorderLayout.SOUTH);
        AdminTheme.apply(dialog);
        new SwingWorker<Map<Long, Integer>, Void>() {
            protected Map<Long, Integer> doInBackground() throws Exception {
                return MovieRepository.bookedSeatCounts(choices);
            }

            protected void done() {
                try {
                    availability.bookedSeats = get();
                    availability.loaded = true;
                    availabilityStatus.setText("Choose an available time.");
                    loadTimes.run();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    availabilityStatus.setText("Availability check was interrupted. Cancel and try again.");
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    String message = cause == null ? e.getMessage() : cause.getMessage();
                    availabilityStatus.setText("Could not check availability: "
                            + (message == null ? "check the database and retry." : message));
                }
            }
        }.execute();
        dialog.pack();
        Dimension packedSize = dialog.getSize();
        WindowSizing.fit(dialog, owner, new Dimension(
                        Math.max(minimumDialogSize.width, packedSize.width),
                        Math.max(minimumDialogSize.height, packedSize.height)),
                minimumDialogSize);
        dialog.setVisible(true);
    }

    private boolean isSameShowingGroup(MovieShowing a, MovieShowing b) {
        return a.title().equalsIgnoreCase(b.title())
                && a.room().equalsIgnoreCase(b.room());
    }

    private List<MovieShowing> groupedMovies(List<MovieShowing> movies) {
        List<MovieShowing> grouped = new ArrayList<>();
        java.util.LinkedHashMap<String, MovieShowing> first = new java.util.LinkedHashMap<>();
        for (MovieShowing movie : movies) {
            String key = movie.title().trim().toLowerCase(java.util.Locale.ROOT)
                    + "|" + movie.room().trim().toLowerCase(java.util.Locale.ROOT);
            first.putIfAbsent(key, movie);
        }
        grouped.addAll(first.values());
        return grouped;
    }

    private void removeExpiredCards() {
        List<MovieShowing> stillAvailable = new ArrayList<>();
        for (MovieShowing movie : availableMovies) {
            if (movie.endAt() != null && movie.endAt().isAfter(LocalDateTime.now())) {
                stillAvailable.add(movie);
            }
        }
        if (stillAvailable.size() != availableMovies.size()) showMovies(stillAvailable);
    }

    void loadMovies() {
        titleBlock.setVisible(true);
        if (thankYouTimer != null) {
            thankYouTimer.stop();
            thankYouTimer = null;
        }
        refresh.setVisible(true);
        if (loading) return;
        loading = true;
        showMessage("LOADING MOVIES", "Checking scheduled movies...");
        new SwingWorker<List<MovieShowing>, Void>() {
            protected List<MovieShowing> doInBackground() throws Exception {
                return MovieRepository.scheduled();
            }

            protected void done() {
                loading = false;
                try {
                    showMovies(get());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    showMessage("MOVIE LIST INTERRUPTED", "Please refresh the movie list.");
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    String text = cause == null ? e.getMessage() : cause.getMessage();
                    showMessage("COULD NOT LOAD MOVIES", text == null ? "Check the database connection." : text);
                }
            }
        }.execute();
    }

    void showMessage(String title, String text) {
        slideAnimation.stop();
        cards.remove(animationLayer);
        animationLayer.clear();
        pendingSteps = 0;
        changeLayout.setVisible(false);
        message.setText(title);
        detail.setText(text);
        contentLayout.show(content, "empty");
    }

    void showThankYou() {
        if (thankYouTimer != null) thankYouTimer.stop();
        titleBlock.setVisible(false);
        refresh.setVisible(false);
        showMessage("THANK YOU FOR YOUR PURCHASE!", "Please select a movie for the next customer.");
        thankYouTimer = new Timer(2200, e -> {
            thankYouTimer.stop();
            thankYouTimer = null;
            loadMovies();
        });
        thankYouTimer.setRepeats(false);
        thankYouTimer.start();
    }

    private JPanel emptyState() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        JPanel card = new JPanel();
        card.setBackground(new Color(12, 19, 34));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(72, 92, 122)),
                BorderFactory.createEmptyBorder(28, 32, 24, 32)));
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        message.setForeground(new Color(255, 215, 125));
        message.setFont(new Font("SansSerif", Font.BOLD, 18));
        detail.setForeground(new Color(190, 205, 224));
        detail.setFont(new Font("SansSerif", Font.PLAIN, 13));
        message.setAlignmentX(Component.CENTER_ALIGNMENT);
        detail.setAlignmentX(Component.CENTER_ALIGNMENT);
        refresh.setAlignmentX(Component.CENTER_ALIGNMENT);
        card.add(message);
        card.add(Box.createVerticalStrut(12));
        card.add(detail);
        card.add(Box.createVerticalStrut(18));
        card.add(refresh);
        panel.add(card);
        return panel;
    }

    private void showMovies(List<MovieShowing> movies) {
        cardAnimation.stop();
        slideAnimation.stop();
        cards.remove(animationLayer);
        animationLayer.clear();
        pendingSteps = 0;
        carouselViews.clear();
        movieCards.clear();
        listPanel.removeAll();
        cards.removeAll();
        availableMovies.clear();
        for (MovieShowing movie : movies) {
            if (movie.endAt() != null && movie.endAt().isAfter(LocalDateTime.now())) {
                availableMovies.add(movie);
            }
        }
        if (availableMovies.isEmpty()) {
            showMessage("NO MOVIES SCHEDULED", "An administrator can add movie showings later.");
            return;
        }

        listMode = false;
        changeLayout.setVisible(true);
        for (MovieShowing movie : groupedMovies(availableMovies)) movieCards.add(movieCard(movie));
        contentLayout.show(content, "movies");
        showMovieAt(0);
    }

    private void toggleLayout() {
        if (movieCards.isEmpty()) return;
        if (!listMode) {
            cardAnimation.stop();
            slideAnimation.stop();
            cards.remove(animationLayer);
            animationLayer.clear();
            pendingSteps = 0;
            cards.removeAll();
            carouselViews.clear();
            listPanel.removeAll();
            for (MovieCard card : movieCards) {
                card.resetForCarousel();
                JPanel item = movieListItem(card);
                listPanel.add(item);
                installListDragScroll(item);
                Component gap = Box.createVerticalStrut(18);
                listPanel.add(gap);
                installListDragScroll(gap);
            }
            listMode = true;
            contentLayout.show(content, "list");
            listScroll.getViewport().setViewPosition(new Point(0, 0));
        } else {
            listMode = false;
            listPanel.removeAll();
            displayMovieAt(currentIndex, false, 1);
            contentLayout.show(content, "movies");
            if (!cardAnimation.isRunning()) cardAnimation.start();
        }
        listPanel.revalidate();
        listPanel.repaint();
    }

    private void installListDragScroll(Component component) {
        MouseAdapter dragScroll = new MouseAdapter() {
            private int startY;
            private int startValue;

            public void mousePressed(MouseEvent e) {
                draggedGesture = false;
                startY = e.getYOnScreen();
                startValue = listScroll.getVerticalScrollBar().getValue();
            }

            public void mouseDragged(MouseEvent e) {
                int distance = e.getYOnScreen() - startY;
                if (Math.abs(distance) > 6) draggedGesture = true;
                if (draggedGesture) {
                    listScroll.getVerticalScrollBar().setValue(startValue - distance);
                }
            }
        };
        component.addMouseListener(dragScroll);
        component.addMouseMotionListener(dragScroll);
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) installListDragScroll(child);
        }
    }

    private MovieCard movieCard(MovieShowing movie) {
        MovieCard card = new MovieCard(movie);
        JPanel body = card.body;

        JLabel poster = new JLabel("NO POSTER", SwingConstants.CENTER);
        card.poster = poster;
        poster.setForeground(new Color(165, 181, 204));
        poster.setFont(new Font("SansSerif", Font.BOLD, 16));
        poster.setHorizontalAlignment(SwingConstants.CENTER);
        poster.setVerticalAlignment(SwingConstants.CENTER);
        poster.setPreferredSize(new Dimension(200, 240));
        poster.setMaximumSize(new Dimension(200, 240));
        try {
            ImageIcon icon = MoviePosterStorage.load(movie.coverPath(), 200, 240);
            if (icon != null) {
                card.posterIcon = icon;
                poster.setText("");
                poster.setIcon(icon);
                Dimension posterSize = new Dimension(icon.getIconWidth(), icon.getIconHeight());
                poster.setPreferredSize(posterSize);
                poster.setMaximumSize(posterSize);
            } else if (movie.coverPath() != null) {
                poster.setText("UNAVAILABLE");
                poster.setToolTipText("Poster file was not found in src/main/resources.");
            }
        } catch (IOException e) {
            poster.setText("ERROR");
            poster.setToolTipText("Could not load poster: " + e.getMessage());
        }

        JTextPane title = centeredTitle(movie.title());
        String endTime = TIME.format(movie.endAt().toLocalTime());
        if (!movie.endAt().toLocalDate().equals(movie.date())) endTime += " (next day)";
        JTextPane schedule = centeredText(DATE.format(movie.date()) + "\n"
                + TIME.format(movie.time()) + " - " + endTime + "\n" + movie.room(),
                16, new Color(225, 235, 248), 250, 60);
        body.removeAll();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.add(Box.createVerticalGlue());
        body.add(Box.createVerticalStrut(8));
        poster.setAlignmentX(Component.CENTER_ALIGNMENT);
        body.add(poster);
        body.add(Box.createVerticalStrut(2));
        body.add(title);
        body.add(Box.createVerticalStrut(4));
        body.add(schedule);
        if (movie.description() != null && !movie.description().isBlank()) {
            body.add(Box.createVerticalStrut(5));
            body.add(centeredText(movie.description(), 14, new Color(190, 205, 224), 250, 42));
        }

        card.selectButton = new Btn("SELECT MOVIE", new Color(40, 145, 105));
        card.selectButton.setFont(new Font("SansSerif", Font.BOLD, 17));
        card.selectButton.setPreferredSize(new Dimension(220, 46));
        card.selectButton.setMaximumSize(new Dimension(240, 46));
        card.selectButton.setAlignmentX(Component.CENTER_ALIGNMENT);
        card.selectButton.addActionListener(e -> {
            if (!draggedGesture) selectIfAvailable(movie);
        });
        body.add(Box.createVerticalStrut(8));
        body.add(card.selectButton);
        body.add(Box.createVerticalGlue());
        card.fitHeight();
        installCarouselGestures(card, null);
        return card;
    }

    private JPanel movieListItem(MovieCard card) {
        JPanel item = new JPanel(new BorderLayout(20, 0));
        item.setOpaque(true);
        item.setBackground(new Color(12, 19, 34));
        item.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(72, 92, 122)),
                BorderFactory.createEmptyBorder(12, 16, 12, 16)));
        item.setPreferredSize(new Dimension(900, 210));
        item.setMinimumSize(new Dimension(650, 210));
        item.setMaximumSize(new Dimension(Integer.MAX_VALUE, 210));

        JLabel poster = new JLabel();
        poster.setHorizontalAlignment(SwingConstants.CENTER);
        poster.setPreferredSize(new Dimension(128, 160));
        if (card.posterIcon != null) {
            Image image = card.posterIcon.getImage()
                    .getScaledInstance(128, 160, Image.SCALE_SMOOTH);
            poster.setIcon(new ImageIcon(image));
            poster.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            poster.setToolTipText("Click to zoom; scroll to zoom and drag to move");
            poster.addMouseListener(new MouseAdapter() {
                public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() == 1) openPosterZoom(card);
                }
            });
        } else {
            poster.setText(card.poster.getText());
            poster.setForeground(card.poster.getForeground());
        }
        item.add(poster, BorderLayout.WEST);

        JPanel details = new JPanel();
        details.setOpaque(false);
        details.setLayout(new BoxLayout(details, BoxLayout.Y_AXIS));
        JLabel title = new JLabel(card.movie.title());
        title.setFont(new Font("SansSerif", Font.BOLD, 22));
        title.setForeground(new Color(255, 220, 150));
        title.setToolTipText(card.movie.title());
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        title.setMaximumSize(new Dimension(Integer.MAX_VALUE, title.getPreferredSize().height));
        details.add(title);
        details.add(Box.createVerticalStrut(8));

        String endTime = TIME.format(card.movie.endAt().toLocalTime());
        if (!card.movie.endAt().toLocalDate().equals(card.movie.date())) endTime += " (next day)";
        JLabel schedule = new JLabel(DATE.format(card.movie.date()) + "  |  "
                + TIME.format(card.movie.time()) + " - " + endTime + "  |  " + card.movie.room());
        schedule.setForeground(new Color(225, 235, 248));
        schedule.setFont(new Font("SansSerif", Font.BOLD, 15));
        schedule.setAlignmentX(Component.LEFT_ALIGNMENT);
        schedule.setMaximumSize(new Dimension(Integer.MAX_VALUE, schedule.getPreferredSize().height));
        details.add(schedule);

        if (card.movie.description() != null && !card.movie.description().isBlank()) {
            details.add(Box.createVerticalStrut(8));
            details.add(listText(card.movie.description(), 14, new Color(190, 205, 224), 3));
        }
        item.add(details, BorderLayout.CENTER);

        Btn select = new Btn("SELECT MOVIE", new Color(40, 145, 105));
        select.setFont(new Font("SansSerif", Font.BOLD, 16));
        select.setPreferredSize(new Dimension(170, 54));
        select.addActionListener(e -> {
            if (!draggedGesture) selectIfAvailable(card.movie);
        });
        JPanel buttonSlot = new JPanel(new GridBagLayout());
        buttonSlot.setOpaque(false);
        buttonSlot.add(select);
        item.add(buttonSlot, BorderLayout.EAST);
        return item;
    }

    private JTextArea listText(String text, int size, Color color, int rows) {
        JTextArea area = new JTextArea(text, rows, 32);
        area.setEditable(false);
        area.setFocusable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        area.setBorder(null);
        area.setForeground(color);
        area.setFont(new Font("SansSerif", Font.BOLD, size));
        area.setAlignmentX(Component.LEFT_ALIGNMENT);
        area.setMaximumSize(new Dimension(Integer.MAX_VALUE, area.getPreferredSize().height));
        return area;
    }

    private void openPosterZoom(MovieCard card) {
        try {
            BufferedImage poster = MoviePosterStorage.readSaved(card.movie.coverPath());
            if (poster == null) {
                JOptionPane.showMessageDialog(this, "The poster file is no longer available.",
                        "Poster unavailable", JOptionPane.ERROR_MESSAGE);
                return;
            }
            showPosterZoom(poster);
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Could not load the poster: " + e.getMessage(),
                    "Poster unavailable", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void showPosterZoom(BufferedImage poster) {
        Window owner = SwingUtilities.getWindowAncestor(this);
        if (owner == null) return;

        JDialog dialog = new JDialog(owner);
        dialog.setUndecorated(true);
        dialog.setModalityType(Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        PosterZoomCanvas canvas = new PosterZoomCanvas(poster, dialog::dispose);
        JSlider zoom = new JSlider(100, 400, 100);
        JLabel zoomLabel = new JLabel("ZOOM");
        JLabel zoomValue = new JLabel("100%");
        JLabel hint = new JLabel("SCROLL TO ZOOM  |  DRAG TO MOVE  |  CLICK TO CLOSE",
                SwingConstants.CENTER);

        zoom.setOpaque(false);
        zoom.setMajorTickSpacing(100);
        zoom.setPaintTicks(true);
        zoom.addChangeListener(e -> {
            canvas.setZoomPercent(zoom.getValue());
            zoomValue.setText(zoom.getValue() + "%");
        });
        zoom.addMouseWheelListener(e -> {
            zoom.setValue(Math.max(100, Math.min(400, zoom.getValue() - e.getWheelRotation() * 10)));
            e.consume();
        });
        canvas.addMouseWheelListener(e -> {
            zoom.setValue(Math.max(100, Math.min(400, zoom.getValue() - e.getWheelRotation() * 10)));
            e.consume();
        });

        JPanel zoomRow = new JPanel(new BorderLayout(14, 0));
        zoomRow.setOpaque(false);
        zoomLabel.setForeground(new Color(235, 243, 255));
        zoomValue.setForeground(new Color(235, 243, 255));
        zoomRow.add(zoomLabel, BorderLayout.WEST);
        zoomRow.add(zoom, BorderLayout.CENTER);
        zoomRow.add(zoomValue, BorderLayout.EAST);

        JPanel controls = new JPanel(new BorderLayout(0, 8));
        controls.setOpaque(true);
        controls.setBackground(new Color(5, 11, 23));
        controls.setBorder(BorderFactory.createEmptyBorder(10, 28, 12, 28));
        hint.setForeground(new Color(190, 205, 224));
        hint.setFont(new Font("SansSerif", Font.BOLD, 13));
        controls.add(hint, BorderLayout.NORTH);
        controls.add(zoomRow, BorderLayout.CENTER);

        BufferedImage background = blurredBackground();
        JPanel backdrop = new JPanel(new BorderLayout()) {
            protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                graphics.drawImage(background, 0, 0, getWidth(), getHeight(), null);
            }
        };
        backdrop.setOpaque(true);
        backdrop.add(canvas, BorderLayout.CENTER);
        backdrop.add(controls, BorderLayout.SOUTH);

        MouseAdapter closeOnClick = new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                dialog.dispose();
            }
        };
        backdrop.addMouseListener(closeOnClick);
        controls.addMouseListener(closeOnClick);
        zoomRow.addMouseListener(closeOnClick);
        zoomLabel.addMouseListener(closeOnClick);
        zoomValue.addMouseListener(closeOnClick);
        hint.addMouseListener(closeOnClick);
        dialog.setContentPane(backdrop);
        dialog.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke("ESCAPE"), "close-poster");
        dialog.getRootPane().getActionMap().put("close-poster", new AbstractAction() {
            public void actionPerformed(java.awt.event.ActionEvent e) {
                dialog.dispose();
            }
        });
        dialog.setBounds(owner.getBounds());
        dialog.setVisible(true);
    }

    private BufferedImage blurredBackground() {
        BufferedImage image = new BufferedImage(getWidth(), getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        paint(graphics);
        graphics.dispose();

        float[] weights = {1, 4, 6, 4, 1};
        float[] kernel = new float[25];
        for (int y = 0; y < weights.length; y++) {
            for (int x = 0; x < weights.length; x++) {
                kernel[y * weights.length + x] = weights[x] * weights[y] / 256f;
            }
        }
        ConvolveOp blur = new ConvolveOp(new Kernel(5, 5, kernel), ConvolveOp.EDGE_NO_OP, null);
        for (int i = 0; i < 2; i++) {
            BufferedImage blurred = new BufferedImage(getWidth(), getHeight(), BufferedImage.TYPE_INT_RGB);
            blur.filter(image, blurred);
            image = blurred;
        }
        Graphics2D darken = image.createGraphics();
        darken.setColor(new Color(0, 0, 0, 55));
        darken.fillRect(0, 0, image.getWidth(), image.getHeight());
        darken.dispose();
        return image;
    }

    private JTextPane centeredTitle(String text) {
        Font font = new Font("SansSerif", Font.BOLD, 23);
        FontMetrics metrics = getFontMetrics(font);
        List<String> lines = wrapTitle(text, metrics, 250, 2);
        int height = Math.max(56, lines.size() * metrics.getHeight() + 6);
        JTextPane title = centeredText(String.join("\n", lines), 23,
                new Color(255, 220, 150), 250, height);
        title.setToolTipText(text);
        return title;
    }

    private List<String> wrapTitle(String text, FontMetrics metrics, int maxWidth) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.trim().split("\\s+")) {
            if (word.isEmpty()) continue;
            if (line.length() > 0 && metrics.stringWidth(line + " " + word) > maxWidth) {
                lines.add(line.toString());
                line.setLength(0);
            }
            StringBuilder part = new StringBuilder();
            for (int i = 0; i < word.length(); i++) {
                char character = word.charAt(i);
                if (part.length() > 0 && metrics.stringWidth(part.toString() + character) > maxWidth) {
                    if (line.length() > 0) lines.add(line.toString());
                    else lines.add(part.toString());
                    line.setLength(0);
                    part.setLength(0);
                }
                part.append(character);
            }
            if (part.length() > 0) {
                if (line.length() > 0) line.append(' ');
                line.append(part);
            }
        }
        if (line.length() > 0) lines.add(line.toString());
        return lines.isEmpty() ? List.of("") : lines;
    }

    private List<String> wrapTitle(String text, FontMetrics metrics, int maxWidth, int maxLines) {
        List<String> lines = wrapTitle(text, metrics, maxWidth);
        if (lines.size() <= maxLines) return lines;
        lines = new ArrayList<>(lines.subList(0, maxLines));
        String last = lines.get(maxLines - 1);
        while (!last.isEmpty() && metrics.stringWidth(last + "...") > maxWidth) {
            last = last.substring(0, last.length() - 1).stripTrailing();
        }
        lines.set(maxLines - 1, last + "...");
        return lines;
    }

    private JTextPane centeredText(String text, int size, Color color, int width, int height) {
        JTextPane area = new JTextPane();
        area.setText(text);
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setMargin(new Insets(0, 0, 0, 0));
        area.setForeground(color);
        area.setFont(new Font("SansSerif", Font.BOLD, size));
        area.setPreferredSize(new Dimension(width, height));
        area.setMaximumSize(new Dimension(width, height));
        area.setAlignmentX(Component.CENTER_ALIGNMENT);
        javax.swing.text.SimpleAttributeSet centered = new javax.swing.text.SimpleAttributeSet();
        javax.swing.text.StyleConstants.setAlignment(centered, javax.swing.text.StyleConstants.ALIGN_CENTER);
        area.getStyledDocument().setParagraphAttributes(0, area.getDocument().getLength(), centered, false);
        return area;
    }

    private static JButton navigationButton(String text, String description) {
        JButton button = new JButton(text);
        button.setFont(new Font("SansSerif", Font.BOLD, 40));
        button.setForeground(new Color(235, 243, 255));
        button.setBackground(new Color(17, 29, 48));
        button.setPreferredSize(new Dimension(64, 64));
        button.setBorder(BorderFactory.createLineBorder(new Color(70, 145, 215), 2, true));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setToolTipText(description);
        return button;
    }

    private void installCarouselGestures(Component component, Runnable onClick) {
        MouseAdapter gestures = new MouseAdapter() {
            public void mousePressed(MouseEvent e) {
                draggedGesture = false;
                dragStartScreenX = e.getXOnScreen();
                dragStartScreenY = e.getYOnScreen();
            }

            public void mouseDragged(MouseEvent e) {
                int dx = e.getXOnScreen() - dragStartScreenX;
                int dy = e.getYOnScreen() - dragStartScreenY;
                if (Math.max(Math.abs(dx), Math.abs(dy)) > 12) draggedGesture = true;
            }

            public void mouseReleased(MouseEvent e) {
                int dx = e.getXOnScreen() - dragStartScreenX;
                int dy = e.getYOnScreen() - dragStartScreenY;
                if (!draggedGesture || listMode) return;
                if (Math.abs(dx) >= Math.abs(dy)) showMovieAt(currentIndex + (dx < 0 ? 1 : -1), dx < 0 ? 1 : -1);
                else showMovieAt(currentIndex + (dy < 0 ? 1 : -1), dy < 0 ? 1 : -1);
            }

            public void mouseClicked(MouseEvent e) {
                if (!draggedGesture && onClick != null) onClick.run();
            }

            public void mouseWheelMoved(MouseWheelEvent e) {
                if (!listMode && e.getWheelRotation() != 0) {
                    int direction = Integer.signum(e.getWheelRotation());
                    showMovieAt(currentIndex + direction, direction);
                    e.consume();
                }
            }
        };
        component.addMouseListener(gestures);
        component.addMouseMotionListener(gestures);
        component.addMouseWheelListener(gestures);
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) installCarouselGestures(child, onClick);
        }
    }

    private void showMovieAt(int index) {
        if (movieCards.isEmpty()) return;
        int targetIndex = (index % movieCards.size() + movieCards.size()) % movieCards.size();
        int forward = (targetIndex - currentIndex + movieCards.size()) % movieCards.size();
        int backward = (currentIndex - targetIndex + movieCards.size()) % movieCards.size();
        showMovieAt(index, forward <= backward ? 1 : -1);
    }

    private void showMovieAt(int index, int direction) {
        if (movieCards.isEmpty()) return;
        if (slideAnimation.isRunning()) {
            pendingSteps = Math.max(-movieCards.size(),
                    Math.min(movieCards.size(), pendingSteps + direction));
            return;
        }
        int targetIndex = (index % movieCards.size() + movieCards.size()) % movieCards.size();
        if (targetIndex == currentIndex && !carouselViews.isEmpty()) return;
        boolean animate = !carouselViews.isEmpty() && cards.getWidth() > 0;
        displayMovieAt(targetIndex, animate, direction);
    }

    private void displayMovieAt(int targetIndex, boolean animate, int direction) {
        CardSnapshot previousCard = animate ? snapshotComponent(movieCards.get(currentIndex)) : null;
        CardSnapshot incomingPreview = animate
                ? snapshotComponent(findPreview(carouselViews, direction < 0))
                : null;
        CardSnapshot exitingPreview = animate
                ? snapshotComponent(findPreview(carouselViews, direction > 0))
                : null;
        currentIndex = targetIndex;
        cards.removeAll();
        animationLayer.clear();
        for (MovieCard card : movieCards) card.resetForCarousel();

        MovieCard selected = movieCards.get(currentIndex);
        selected.setFocused(!animate);
        List<Component> newViews = new ArrayList<>();
        if (movieCards.size() == 2) {
            int neighborIndex = (currentIndex + 1) % movieCards.size();
            boolean previous = currentIndex == 1;
            newViews.add(moviePreview(movieCards.get(neighborIndex),
                    () -> showMovieAt(neighborIndex, previous ? -1 : 1), previous));
        } else if (movieCards.size() > 2) {
            int previousIndex = (currentIndex - 1 + movieCards.size()) % movieCards.size();
            int nextIndex = (currentIndex + 1) % movieCards.size();
            newViews.add(moviePreview(movieCards.get(previousIndex),
                    () -> showMovieAt(previousIndex, -1), true));
            newViews.add(moviePreview(movieCards.get(nextIndex),
                    () -> showMovieAt(nextIndex, 1), false));
        }
        newViews.add(selected);
        carouselViews = newViews;
        for (Component component : carouselViews) cards.add(component);
        previousMovie.setVisible(movieCards.size() > 1);
        nextMovie.setVisible(movieCards.size() > 1);
        cards.add(previousMovie);
        cards.add(nextMovie);
        layoutCarousel();
        cards.setComponentZOrder(previousMovie, 0);
        cards.setComponentZOrder(nextMovie, 0);
        cards.setComponentZOrder(selected, 2);
        if (animate) {
            CardSnapshot selectedSnapshot = snapshotComponent(selected);
            CardSnapshot enteringPreview = snapshotComponent(
                    findPreview(carouselViews, direction < 0));
            CardSnapshot settledPreview = snapshotComponent(
                    findPreview(carouselViews, direction > 0));
            startSlide(previousCard, incomingPreview, selectedSnapshot, exitingPreview,
                    enteringPreview, settledPreview, direction);
        }
        cards.revalidate();
        cards.repaint();
        if (!animate && !cardAnimation.isRunning()) cardAnimation.start();
    }

    private void startSlide(CardSnapshot previousCard, CardSnapshot incomingPreview,
                            CardSnapshot selected, CardSnapshot exitingPreview,
                            CardSnapshot enteringPreview, CardSnapshot settledPreview, int direction) {
        if (previousCard == null || incomingPreview == null || selected == null || settledPreview == null) {
            for (Component component : carouselViews) component.setVisible(true);
            movieCards.get(currentIndex).setFocused(true);
            if (!cardAnimation.isRunning()) cardAnimation.start();
            return;
        }
        for (Component component : carouselViews) component.setVisible(false);
        animationLayer.start(previousCard, incomingPreview, selected, exitingPreview,
                enteringPreview, settledPreview, direction);
        cards.add(animationLayer);
        cards.setComponentZOrder(animationLayer, 2);
        slideStartedAt = System.nanoTime();
        slideAnimation.start();
    }

    private void animateSlide() {
        double progress = Math.min(1,
                (System.nanoTime() - slideStartedAt) / (double) SLIDE_DURATION_NANOS);
        double eased = progress < 0.5
                ? 4 * progress * progress * progress
                : 1 - Math.pow(-2 * progress + 2, 3) / 2;
        animationLayer.setProgress(eased);
        cards.repaint();
        if (progress < 1) return;

        cards.remove(animationLayer);
        animationLayer.clear();
        slideAnimation.stop();
        for (Component component : carouselViews) component.setVisible(true);
        movieCards.get(currentIndex).setFocused(true);
        layoutCarousel();
        cards.revalidate();
        cards.repaint();
        if (!cardAnimation.isRunning()) cardAnimation.start();
        if (pendingSteps != 0) {
            int step = Integer.signum(pendingSteps);
            pendingSteps -= step;
            showMovieAt(currentIndex + step, step);
        }
    }

    private CardSnapshot snapshotComponent(Component component) {
        if (component == null || !component.isVisible()) return null;
        if (component instanceof MoviePreview preview) {
            return new CardSnapshot(preview.cardImage.image,
                    new Rectangle(component.getX(), component.getY(), component.getWidth(), component.getHeight()));
        }
        component.doLayout();
        if (component instanceof MovieCard card) card.body.doLayout();
        int width = component.getWidth();
        int height = component.getHeight();
        if (width <= 0 || height <= 0) return null;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        component.paint(g);
        g.dispose();
        return new CardSnapshot(image, new Rectangle(
                component.getX(), component.getY(), width, height));
    }

    private CardSnapshot snapshotMovieCard(MovieCard card) {
        int width = 340;
        int height = card.getPreferredSize().height;
        Rectangle originalBounds = card.getBounds();
        double originalGlow = card.glow;
        double originalTargetGlow = card.targetGlow;
        boolean originalFocus = card.focused;

        card.setBounds(0, 0, width, height);
        card.glow = 0;
        card.targetGlow = 0;
        card.focused = false;
        card.doLayout();
        card.body.doLayout();

        Rectangle buttonBounds = new Rectangle(
                card.body.getX() + card.selectButton.getX(),
                card.body.getY() + card.selectButton.getY(),
                card.selectButton.getWidth(), card.selectButton.getHeight());
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        card.paint(g);
        g.setColor(card.body.getBackground());
        g.fillRect(buttonBounds.x - 2, buttonBounds.y - 2,
                buttonBounds.width + 4, buttonBounds.height + 4);
        g.dispose();

        card.setBounds(originalBounds);
        card.glow = originalGlow;
        card.targetGlow = originalTargetGlow;
        card.focused = originalFocus;
        card.doLayout();
        card.body.doLayout();
        return new CardSnapshot(image, new Rectangle(0, 0, width, height));
    }

    private MoviePreview findPreview(List<Component> views, boolean previous) {
        for (Component component : views) {
            if (component instanceof MoviePreview preview && preview.isPrevious == previous) return preview;
        }
        return null;
    }

    private static final class CardSnapshot {
        private final BufferedImage image;
        private final Rectangle bounds;

        CardSnapshot(BufferedImage image, Rectangle bounds) {
            this.image = image;
            this.bounds = bounds;
        }
    }

    private final class CarouselAnimationLayer extends JComponent {
        private static final double HANDOFF_POINT = 0.44;
        private static final double LEAVE_END = 0.82;
        private CardSnapshot previousCard;
        private CardSnapshot incomingPreview;
        private CardSnapshot selected;
        private CardSnapshot exitingPreview;
        private CardSnapshot enteringPreview;
        private CardSnapshot settledPreview;
        private int direction;
        private double progress;

        CarouselAnimationLayer() {
            setOpaque(false);
            setEnabled(false);
        }

        void start(CardSnapshot previousCard, CardSnapshot incomingPreview,
                   CardSnapshot selected, CardSnapshot exitingPreview,
                   CardSnapshot enteringPreview, CardSnapshot settledPreview, int direction) {
            this.previousCard = previousCard;
            this.incomingPreview = incomingPreview;
            this.selected = selected;
            this.exitingPreview = exitingPreview;
            this.enteringPreview = enteringPreview;
            this.settledPreview = settledPreview;
            this.direction = direction;
            progress = 0;
            setBounds(0, 0, cards.getWidth(), cards.getHeight());
            setVisible(true);
        }

        void setProgress(double progress) {
            this.progress = progress;
            repaint();
        }

        void clear() {
            previousCard = null;
            incomingPreview = null;
            selected = null;
            exitingPreview = null;
            enteringPreview = null;
            settledPreview = null;
            setVisible(false);
        }

        protected void paintComponent(Graphics graphics) {
            if (previousCard == null || selected == null || settledPreview == null) return;
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            if (enteringPreview != null) drawEnteringPreview(g);
            if (exitingPreview != null) drawExitingPreview(g);
            drawIncomingCard(g);
            drawOutgoingCard(g);
            g.dispose();
        }

        private void drawIncomingCard(Graphics2D graphics) {
            Rectangle start = incomingPreview == null ? selected.bounds : incomingPreview.bounds;
            double approachProgress = Math.min(1, progress / HANDOFF_POINT);
            Rectangle bounds = movingBounds(start, selected.bounds,
                    easeOut(approachProgress), progress, 1 - 0.14 * Math.sin(Math.PI * progress));
            CardSnapshot image = progress < HANDOFF_POINT ? incomingPreview : selected;
            drawSnapshot(graphics, image, bounds);
        }

        private void drawOutgoingCard(Graphics2D graphics) {
            double leaveProgress = progress <= HANDOFF_POINT
                    ? 0
                    : Math.min(1, (progress - HANDOFF_POINT) / (LEAVE_END - HANDOFF_POINT));
            double easedLeave = smoothStep(leaveProgress);
            Rectangle bounds = movingBounds(previousCard.bounds, settledPreview.bounds,
                    easedLeave, easedLeave, 1);
            CardSnapshot snapshot = progress > HANDOFF_POINT ? settledPreview : previousCard;
            drawSnapshot(graphics, snapshot, bounds);
        }

        private void drawExitingPreview(Graphics2D graphics) {
            Rectangle start = exitingPreview.bounds;
            Rectangle end = new Rectangle(start);
            end.x = direction > 0 ? -start.width : getWidth();
            drawSnapshot(graphics, exitingPreview, movingBounds(start, end, progress, 0, 1));
        }

        private void drawEnteringPreview(Graphics2D graphics) {
            Rectangle end = enteringPreview.bounds;
            Rectangle start = new Rectangle(end);
            start.x = (int) Math.round(selected.bounds.getCenterX() - start.width / 2.0);
            start.y = (int) Math.round(selected.bounds.getCenterY() - start.height / 2.0);
            double enterProgress = progress <= HANDOFF_POINT
                    ? 0
                    : smoothStep((progress - HANDOFF_POINT) / (1 - HANDOFF_POINT));
            drawSnapshot(graphics, enteringPreview,
                    movingBounds(start, end, enterProgress, enterProgress, 1));
        }

        private Rectangle movingBounds(Rectangle start, Rectangle end,
                                       double positionProgress, double sizeProgress, double scale) {
            double centerX = lerp(start.getCenterX(), end.getCenterX(), positionProgress);
            double centerY = lerp(start.getCenterY(), end.getCenterY(), positionProgress);
            int width = (int) Math.round(lerp(start.width, end.width, sizeProgress) * scale);
            int height = (int) Math.round(lerp(start.height, end.height, sizeProgress) * scale);
            return new Rectangle((int) Math.round(centerX - width / 2.0),
                    (int) Math.round(centerY - height / 2.0), width, height);
        }

        private void drawSnapshot(Graphics2D graphics, CardSnapshot snapshot, Rectangle bounds) {
            graphics.drawImage(snapshot.image, bounds.x, bounds.y, bounds.width, bounds.height, null);
        }

        private double easeOut(double value) {
            return 1 - Math.pow(1 - value, 3);
        }

        private double smoothStep(double value) {
            double clamped = Math.max(0, Math.min(1, value));
            return clamped * clamped * (3 - 2 * clamped);
        }

        private double lerp(double start, double end, double progress) {
            return start + (end - start) * progress;
        }
    }

    private MoviePreview moviePreview(MovieCard movieCard, Runnable onClick, boolean previous) {
        MoviePreview preview = new MoviePreview(movieCard, snapshotMovieCard(movieCard), previous);
        installCarouselGestures(preview, onClick);
        return preview;
    }

    private void layoutCarousel() {
        if (listMode || movieCards.isEmpty() || cards.getWidth() <= 0 || cards.getHeight() <= 0) return;
        int width = cards.getWidth();
        int height = cards.getHeight();
        MovieCard selected = movieCards.get(currentIndex);
        int arrowSpace = 76;
        int gap = 18;
        int usable = Math.max(0, width - arrowSpace * 2 - 24);
        int centerWidth = Math.min(350, usable);
        int sideWidth = Math.min(250, Math.max(0, (usable - centerWidth - gap * 2) / 2));
        boolean showSides = movieCards.size() > 1 && sideWidth >= 205;
        if (!showSides) {
            sideWidth = 0;
            centerWidth = Math.min(350, usable);
        }

        int centerHeight = Math.min(height - 16,
                (int) Math.ceil(selected.baseBodyHeight * 1.07) + 20);
        centerHeight = Math.max(0, centerHeight);
        int centerX = (width - centerWidth) / 2;
        int centerY = (height - centerHeight) / 2;
        selected.setBounds(centerX, centerY, centerWidth, centerHeight);
        selected.doLayout();
        selected.body.doLayout();

        for (Component component : carouselViews) {
            if (component instanceof MoviePreview preview) {
                int previewWidth = sideWidth;
                double scale = previewWidth / (double) preview.cardImage.image.getWidth();
                int previewHeight = (int) Math.round(preview.cardImage.image.getHeight() * scale);
                if (previewHeight > height - 28) {
                    previewHeight = height - 28;
                    previewWidth = (int) Math.round(
                            preview.cardImage.image.getWidth()
                                    * previewHeight / (double) preview.cardImage.image.getHeight());
                }
                int previewY = (height - previewHeight) / 2;
                int leftX = centerX - gap - previewWidth;
                int rightX = centerX + centerWidth + gap;
                preview.setVisible(showSides);
                if (preview.isPrevious) {
                    preview.setBounds(leftX, previewY, previewWidth, previewHeight);
                } else {
                    preview.setBounds(rightX, previewY, previewWidth, previewHeight);
                }
            }
        }
        previousMovie.setBounds(12, height / 2 - 32, 64, 64);
        nextMovie.setBounds(width - 76, height / 2 - 32, 64, 64);
    }

    private void animateCards() {
        boolean keepAnimating = false;
        for (MovieCard card : movieCards) keepAnimating |= card.animateFrame();
        if (!keepAnimating) cardAnimation.stop();
    }

    private final class PosterZoomCanvas extends JPanel {
        private final BufferedImage image;
        private final Runnable onClick;
        private int zoomPercent = 100;
        private int offsetX;
        private int offsetY;
        private int dragStartX;
        private int dragStartY;
        private int dragOffsetX;
        private int dragOffsetY;
        private boolean dragged;

        PosterZoomCanvas(BufferedImage image, Runnable onClick) {
            this.image = image;
            this.onClick = onClick;
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter mouse = new MouseAdapter() {
                public void mousePressed(MouseEvent e) {
                    dragged = false;
                    dragStartX = e.getX();
                    dragStartY = e.getY();
                    dragOffsetX = offsetX;
                    dragOffsetY = offsetY;
                }

                public void mouseDragged(MouseEvent e) {
                    int dx = e.getX() - dragStartX;
                    int dy = e.getY() - dragStartY;
                    if (Math.max(Math.abs(dx), Math.abs(dy)) > 4) dragged = true;
                    if (zoomPercent <= 100) return;
                    Rectangle bounds = imageBounds();
                    offsetX = clampOffset(dragOffsetX + dx, bounds.width, getWidth());
                    offsetY = clampOffset(dragOffsetY + dy, bounds.height, getHeight());
                    repaint();
                }

                public void mouseClicked(MouseEvent e) {
                    if (!dragged) onClick.run();
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
        }

        void setZoomPercent(int value) {
            zoomPercent = value;
            if (zoomPercent <= 100) {
                offsetX = 0;
                offsetY = 0;
            } else {
                Rectangle bounds = imageBounds();
                offsetX = clampOffset(offsetX, bounds.width, getWidth());
                offsetY = clampOffset(offsetY, bounds.height, getHeight());
            }
            repaint();
        }

        private Rectangle imageBounds() {
            int availableWidth = Math.max(1, getWidth() - 100);
            int availableHeight = Math.max(1, getHeight() - 100);
            double fit = Math.min(availableWidth / (double) image.getWidth(),
                    availableHeight / (double) image.getHeight());
            int width = Math.max(1, (int) Math.round(image.getWidth() * fit * zoomPercent / 100.0));
            int height = Math.max(1, (int) Math.round(image.getHeight() * fit * zoomPercent / 100.0));
            return new Rectangle((getWidth() - width) / 2 + offsetX,
                    (getHeight() - height) / 2 + offsetY, width, height);
        }

        private int clampOffset(int offset, int imageSize, int viewSize) {
            int centered = (viewSize - imageSize) / 2;
            int minimum = 50 - centered - imageSize;
            int maximum = viewSize - 50 - centered;
            return Math.max(minimum, Math.min(maximum, offset));
        }

        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Rectangle bounds = imageBounds();
            g.drawImage(image, bounds.x, bounds.y, bounds.width, bounds.height, null);
            g.dispose();
        }
    }

    private final class MoviePreview extends JPanel {
        private final MovieCard movieCard;
        private final CardSnapshot cardImage;
        private final boolean isPrevious;

        MoviePreview(MovieCard movieCard, CardSnapshot cardImage, boolean isPrevious) {
            this.movieCard = movieCard;
            this.cardImage = cardImage;
            this.isPrevious = isPrevious;
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText("Show " + movieCard.movie.title());
        }

        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(cardImage.image, 0, 0, getWidth(), getHeight(), null);
            g.dispose();
        }

    }

    private final class MovieCard extends JPanel {
        private final MovieShowing movie;
        private final JPanel body = new JPanel();
        private ImageIcon posterIcon;
        private JLabel poster;
        private JButton selectButton;
        private int baseBodyHeight = 390;
        private double glow;
        private double targetGlow;
        private boolean focused;

        MovieCard(MovieShowing movie) {
            super(null);
            this.movie = movie;
            setOpaque(false);
            setAlignmentX(Component.CENTER_ALIGNMENT);
            setPreferredSize(new Dimension(340, 500));
            setMinimumSize(new Dimension(250, 500));
            setMaximumSize(new Dimension(360, 500));
            body.setOpaque(true);
            body.setBackground(new Color(12, 19, 34));
            body.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(72, 92, 122)),
                    BorderFactory.createEmptyBorder(8, 12, 8, 12)));
            add(body);
        }

        void fitHeight() {
            baseBodyHeight = Math.max(baseBodyHeight, body.getPreferredSize().height);
            int slotHeight = (int) Math.ceil(baseBodyHeight * 1.07) + 20;
            setPreferredSize(new Dimension(340, slotHeight));
            setMinimumSize(new Dimension(250, slotHeight));
            setMaximumSize(new Dimension(360, slotHeight));
        }

        void setFocused(boolean value) {
            focused = value;
            targetGlow = value ? 1 : 0;
        }

        void resetForCarousel() {
            focused = false;
            glow = 0;
            targetGlow = 0;
        }

        boolean animateFrame() {
            glow += (targetGlow - glow) * 0.24;
            if (Math.abs(targetGlow - glow) < 0.01) glow = targetGlow;
            doLayout();
            body.doLayout();
            repaint();
            return focused || glow != targetGlow;
        }

        public void doLayout() {
            int width = Math.min(getWidth() - 16, 320);
            int height = Math.min(getHeight() - 8, baseBodyHeight);
            width = Math.max(0, width);
            height = Math.max(0, height);
            body.setBounds((getWidth() - width) / 2, (getHeight() - height) / 2, width, height);
            body.doLayout();
        }

        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (glow <= 0.01) return;
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double pulse = focused ? 0.7 + 0.3 * Math.sin(System.nanoTime() / 220_000_000.0) : 0;
            Rectangle bounds = body.getBounds();
            for (int stroke = 10; stroke >= 2; stroke -= 2) {
                int alpha = (int) (glow * pulse * (12 - stroke) * 9);
                g.setColor(new Color(70, 165, 255, Math.max(0, Math.min(150, alpha))));
                g.setStroke(new BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.drawRoundRect(bounds.x - stroke / 2, bounds.y - stroke / 2,
                        bounds.width + stroke, bounds.height + stroke, 18, 18);
            }
            g.dispose();
        }
    }
}
