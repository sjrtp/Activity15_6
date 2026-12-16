import javax.swing.*;
import javax.swing.Timer;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.function.BiConsumer;

// the cinema: room, screen, seats, people and camera controls
class Cinema3D extends Engine3D {
    static final int MAP = 0, FLY = 1, VIEW = 2, ROWS = 12, COLS = 22;
    static final int SHOW_ALL_SEATS = 0, SHOW_OCCUPIED_SEATS = 1, SHOW_AVAILABLE_SEATS = 2;
    static final double SEAT = 0.62, AISLE = 1.0, HALF = 10.25, BACK = 24, TX = 0, TY = 1.0, TZ = 12, DEFAULT_EL = 1.15;
    static final double SCREEN_HALF = 8.75, SCREEN_BOTTOM = 0.8, SCREEN_TOP = SCREEN_BOTTOM + 2 * SCREEN_HALF * 9 / 16;
    static final double CEIL = SCREEN_TOP + 0.36, PROJECTOR_Y = CEIL - 0.25, PROJECTOR_Z = BACK - 3.5;
    static final double CEILING_LIGHT_Y = CEIL - 0.02;
    static final double[] WALL_Z = {3.5, 7.5, 11.5, 15.5, 19.5, 22};
    static final double[] CEILING_LIGHT_X = {-4.0, 4.0};
    static final double[] CEILING_LIGHT_Z = {3.5, 7.5, 11.5, 15.5, 19.5};
    static final Color[] SCREEN_SKY = {new Color(14, 18, 56), new Color(120, 60, 110), new Color(240, 120, 80), new Color(255, 200, 125)};
    static final double[] SKY_STOPS = {0, 0.5, 0.74, 1};

    final BookingRepository repo;
    int mode = MAP, selR = -1, selC = -1, hoverR = -1, hoverC = -1, previousHoverR = -1, previousHoverC = -1;
    final LinkedHashSet<Booking.Seat> selection = new LinkedHashSet<>();
    final LinkedHashSet<Booking.Seat> priceDragVisited = new LinkedHashSet<>();
    final SelectedSeatsPanel selectedSeatsPanel = new SelectedSeatsPanel();
    double t, dir, az, el = DEFAULT_EL, dist = 24, lookYaw, lookPitch, blend;
    double selectionPanelOpen;
    int selectionPanelTarget;
    boolean dragging, dragged, locked, twoDView = true, chairPreview, hideSeatNumbers, houseLights = true,
            initial3DFrameReady, priceSelectionMode;
    boolean readOnlyHistory;
    boolean priceDragActive, priceDragSelect;
    int seatVisibilityMode = SHOW_ALL_SEATS;
    boolean wideSeatSpacing;
    Booking.Seat priceDragStart;
    int priceDragLastRow = -1, priceDragLastCol = -1;
    double seatFromX, seatFromZ, seatFromFloor, seatToX, seatToZ, seatToFloor;
    long seatSwitchStarted;
    String selectionMessage = "";
    boolean menuAnimating;
    int pressX, pressY, lastX, lastY, mouseX, mouseY;
    BiConsumer<Integer, Integer> onPick;
    Runnable onMode, onCameraChange;
    Timer anim, tween, particleTimer, selectionPanelTimer, seatSwitchTimer, viewTransitionTimer;
    long last, hoverStarted, viewTransitionStarted;
    double viewTransitionAlpha;
    Runnable viewTransitionChange;
    boolean viewTransitionSwitched;
    double flightDuration = 1.2e9;
    final double[][] screenStars = new double[64][2];
    final double[][] particleTargets = new double[18][3];

    Cinema3D(BookingRepository repo) {
        this.repo = repo;
        setLayout(null);
        add(selectedSeatsPanel);
        selectedSeatsPanel.onPreviewSeat = this::changePreviewSeat;
        selectedSeatsPanel.setVisible(false);
        setPreferredSize(new Dimension(1000, 700));
        updateLamps();
        sun = new double[]{0, (SCREEN_BOTTOM + SCREEN_TOP) / 2, 0};
        Random stars = new Random(10);
        for (double[] star : screenStars) {
            star[0] = stars.nextDouble();
            star[1] = stars.nextDouble() * 0.58;
        }
        Random particles = new Random(23);
        for (double[] particle : particleTargets) {
            particle[0] = (particles.nextDouble() * 2 - 1) * SCREEN_HALF;
            particle[1] = lerp(SCREEN_BOTTOM + 0.2, SCREEN_TOP - 0.2, particles.nextDouble());
            particle[2] = particles.nextDouble();
        }
        particleTimer = new Timer(33, e -> { if (isShowing()) repaint(); });
        particleTimer.start();
        MouseAdapter m = new MouseAdapter() {
            public void mousePressed(MouseEvent e) {
                pressX = lastX = e.getX();
                pressY = lastY = e.getY();
                dragged = false;
                priceDragActive = priceSelectionMode && twoDView && mode == MAP && !locked
                        && SwingUtilities.isLeftMouseButton(e);
                priceDragStart = null;
                priceDragLastRow = priceDragLastCol = -1;
                priceDragVisited.clear();
                if (priceDragActive) {
                    int[] seat = seatAt(e.getX(), e.getY());
                    if (seat != null) {
                        priceDragStart = new Booking.Seat(seat[0], seat[1]);
                        priceDragSelect = !selection.contains(priceDragStart);
                    }
                }
            }

            public void mouseDragged(MouseEvent e) {
                if (Math.abs(e.getX() - pressX) + Math.abs(e.getY() - pressY) > 5) dragged = true;
                if (priceDragActive && dragged) {
                    dragSelectPrices(e.getX(), e.getY());
                    return;
                }
                if (!dragged || mode == FLY || twoDView) return;
                double dx = e.getX() - lastX, dy = e.getY() - lastY;
                lastX = e.getX(); lastY = e.getY();
                if (mode == MAP) { az -= dx * 0.008; el = clamp(el + dy * 0.006, 0.2, 1.45); }
                else { lookYaw = clamp(lookYaw + dx * 0.004, -1.3, 1.3); lookPitch = clamp(lookPitch - dy * 0.003, -0.5, 0.6); }
                if (onCameraChange != null) onCameraChange.run();
                repaint();
            }

            public void mouseMoved(MouseEvent e) {
                if (mode != MAP) return;
                mouseX = e.getX();
                mouseY = e.getY();
                int[] s = seatAt(e.getX(), e.getY());
                int r = s == null ? -1 : s[0], c = s == null ? -1 : s[1];
                if (r != hoverR || c != hoverC) {
                    previousHoverR = hoverR;
                    previousHoverC = hoverC;
                    hoverR = r; hoverC = c;
                    hoverStarted = System.nanoTime();
                    setCursor(Cursor.getPredefinedCursor(s == null ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
                    repaint();
                }
            }

            public void mouseExited(MouseEvent e) {
                if (hoverR < 0) return;
                previousHoverR = hoverR;
                previousHoverC = hoverC;
                hoverR = hoverC = -1;
                hoverStarted = System.nanoTime();
                setCursor(Cursor.getDefaultCursor());
                repaint();
            }

            public void mouseReleased(MouseEvent e) {
                if (priceDragActive && dragged) {
                    dragSelectPrices(e.getX(), e.getY());
                    priceDragActive = false;
                    priceDragStart = null;
                    return;
                }
                priceDragActive = false;
                priceDragStart = null;
                if (dragged || mode != MAP || locked) return;
                int[] s = seatAt(e.getX(), e.getY());
                if (s == null) return;
                if (SwingUtilities.isRightMouseButton(e)) {
                    rightClickSeat(s[0], s[1]);
                    return;
                }
                if (!priceSelectionMode && !twoDView && e.getClickCount() > 1) {
                    Booking booked = repo.at(s[0], s[1]);
                    if (booked != null) selectBooking(booked);
                    else if (!selection.contains(new Booking.Seat(s[0], s[1]))) toggleSeat(s[0], s[1]);
                    if (selection.contains(new Booking.Seat(s[0], s[1]))) {
                        selR = s[0];
                        selC = s[1];
                        chairPreview = false;
                        go(1);
                    }
                } else toggleSeat(s[0], s[1]);
            }

            public void mouseWheelMoved(MouseWheelEvent e) {
                if (mode == MAP && !twoDView) {
                    dist = clamp(dist + e.getWheelRotation() * 0.8, 12, 26);
                    if (onCameraChange != null) onCameraChange.run();
                    repaint();
                }
            }
        };
        addMouseListener(m); addMouseMotionListener(m); addMouseWheelListener(m);
    }

    // controls
    double seatX(int c) { return (c - (COLS - 1) / 2.0) * SEAT + (c < COLS / 2 ? -AISLE / 2 : AISLE / 2); }
    double zOf(int r) { return 6.5 + r * 1.1; }
    double floorOf(int r) { return r * 0.25; }
    double seatHoverScale(int r, int c) {
        double p = clamp((System.nanoTime() - hoverStarted) / 180_000_000.0, 0, 1);
        double eased = p * p * (3 - 2 * p);
        if (r == hoverR && c == hoverC) return 1 + 0.12 * eased;
        if (r == previousHoverR && c == previousHoverC) return 1 + 0.12 * (1 - eased);
        return 1;
    }

    void transitionView(Runnable change) {
        if (viewTransitionTimer != null) viewTransitionTimer.stop();
        viewTransitionChange = change;
        viewTransitionStarted = System.nanoTime();
        viewTransitionAlpha = 0;
        viewTransitionSwitched = false;
        viewTransitionTimer = new Timer(16, e -> {
            double progress = clamp((System.nanoTime() - viewTransitionStarted) / 420_000_000.0, 0, 1);
            viewTransitionAlpha = 0.5 * (progress < 0.5 ? progress * 2 : (1 - progress) * 2);
            if (progress >= 0.5 && !viewTransitionSwitched) {
                viewTransitionSwitched = true;
                viewTransitionChange.run();
            }
            if (progress >= 1) {
                viewTransitionAlpha = 0;
                viewTransitionTimer.stop();
                viewTransitionChange = null;
            }
            requestRepaint(false);
        });
        viewTransitionTimer.start();
    }

    void drawViewTransition(Graphics2D g) {
        if (viewTransitionAlpha <= 0) return;
        g.setColor(new Color(0, 0, 0, (int) (viewTransitionAlpha * 255)));
        g.fillRect(0, 0, getWidth(), getHeight());
    }

    void setMode(int m) { mode = m; if (onMode != null) onMode.run(); }

    void toggleView() {
        if (mode != MAP) return;
        transitionView(this::toggleViewNow);
    }

    void toggleViewNow() {
        boolean useWarmFrame = twoDView && initial3DFrameReady && selection.isEmpty() && !dirty;
        chairPreview = twoDView && !selection.isEmpty();
        if (chairPreview) setPreviewSeatTarget();
        twoDView = !twoDView;
        if (useWarmFrame) initial3DFrameReady = false;
        hoverR = hoverC = previousHoverR = previousHoverC = -1;
        layoutSelectedSeatsPanel();
        if (onMode != null) onMode.run();
        if (twoDView) repaint();
        else if (!selection.isEmpty()) go(1);
        else if (useWarmFrame) requestRepaint(false);
        else repaint();
    }

    void show3DOverview() {
        if (mode != MAP || !twoDView) return;
        transitionView(this::show3DOverviewNow);
    }

    void show3DOverviewNow() {
        boolean useWarmFrame = initial3DFrameReady && !dirty;
        twoDView = false;
        chairPreview = false;
        if (useWarmFrame) initial3DFrameReady = false;
        hoverR = hoverC = previousHoverR = previousHoverC = -1;
        layoutSelectedSeatsPanel();
        if (onMode != null) onMode.run();
        if (useWarmFrame) requestRepaint(false);
        else repaint();
    }

    void returnTo2D() {
        if (twoDView) {
            returnTo2DNow();
            return;
        }
        transitionView(this::returnTo2DNow);
    }

    void returnTo2DNow() {
        if (anim != null) anim.stop();
        if (tween != null) tween.stop();
        stopSeatSwitch();
        t = 0;
        dir = 0;
        az = 0;
        el = DEFAULT_EL;
        dist = 24;
        lookYaw = 0;
        lookPitch = 0;
        twoDView = true;
        chairPreview = false;
        initial3DFrameReady = false;
        setMode(MAP);
        layoutSelectedSeatsPanel();
        if (onCameraChange != null) onCameraChange.run();
        repaint();
    }

    void previewSelection() {
        if (mode != MAP || selection.isEmpty()) return;
        chairPreview = false;
        setPreviewSeatTarget();
        hoverR = hoverC = previousHoverR = previousHoverC = -1;
        go(1);
    }

    void setPreviewSeatTarget() {
        Booking.Seat seat = selectedSeatsPanel.previewSeat();
        if (seat != null && selection.contains(seat)) {
            selR = seat.row();
            selC = seat.col();
        }
    }

    void rightClickSeat(int row, int col) {
        Booking.Seat seat = new Booking.Seat(row, col);
        Booking booked = repo.at(row, col);
        if (booked != null) {
            if (selection.isEmpty() || selection.contains(seat)) {
                selectBooking(booked);
                selectedSeatsPanel.setPreviewSeat(seat);
                selR = row;
                selC = col;
                if (onPick != null) onPick.accept(selR, selC);
            } else {
                selectionMessage = "That seat is already booked.";
            }
            repaint();
            return;
        }
        if (!selection.isEmpty() && repo.at(selR, selC) != null) {
            selectionMessage = "Clear booked group first.";
            repaint();
            return;
        }
        if (!selection.contains(seat)) {
            selection.add(seat);
            updateSelectedSeatsPanel();
        }
        selectedSeatsPanel.setPreviewSeat(seat);
        selR = row;
        selC = col;
        selectionMessage = "";
        if (onPick != null) onPick.accept(selR, selC);
        repaint();
    }

    void changePreviewSeat(Booking.Seat seat) {
        if (!selection.contains(seat)) return;
        if (twoDView || mode == MAP) {
            selR = seat.row();
            selC = seat.col();
            repaint();
            return;
        }
        if (mode == FLY && dir < 0) {
            selR = seat.row();
            selC = seat.col();
            repaint();
            return;
        }
        if (mode == VIEW && seatSwitchTimer == null && selR == seat.row() && selC == seat.col()) return;

        double fromX = seatX(selC), fromZ = zOf(selR), fromFloor = floorOf(selR);
        if (seatSwitchTimer != null) {
            double progress = Math.min(1, (System.nanoTime() - seatSwitchStarted) / 420_000_000.0);
            double eased = progress * progress * (3 - 2 * progress);
            fromX = lerp(seatFromX, seatToX, eased);
            fromZ = lerp(seatFromZ, seatToZ, eased);
            fromFloor = lerp(seatFromFloor, seatToFloor, eased);
            seatSwitchTimer.stop();
        }
        seatFromX = fromX;
        seatFromZ = fromZ;
        seatFromFloor = fromFloor;
        selR = seat.row();
        selC = seat.col();
        seatToX = seatX(selC);
        seatToZ = zOf(selR);
        seatToFloor = floorOf(selR);
        seatSwitchStarted = System.nanoTime();
        Timer animation = new Timer(16, e -> {
            double progress = Math.min(1, (System.nanoTime() - seatSwitchStarted) / 420_000_000.0);
            if (progress >= 1) {
                Timer timer = (Timer) e.getSource();
                timer.stop();
                if (seatSwitchTimer == timer) seatSwitchTimer = null;
            }
            repaint();
        });
        seatSwitchTimer = animation;
        animation.start();
    }

    void stopSeatSwitch() {
        if (seatSwitchTimer != null) {
            seatSwitchTimer.stop();
            seatSwitchTimer = null;
        }
    }

    public void repaint() {
        if (twoDView && mode == MAP && initial3DFrameReady) requestRepaint(false);
        else super.repaint();
    }

    void invalidate3D() {
        dirty = true;
        if (twoDView) requestRepaint(false);
        else repaint();
    }

    void setHouseLights(boolean on) {
        if (houseLights == on) return;
        houseLights = on;
        updateLamps();
        invalidate3D();
    }

    void updateLamps() {
        int wallCount = WALL_Z.length * 2;
        int ceilingCount = CEILING_LIGHT_X.length * CEILING_LIGHT_Z.length;
        lamps = new double[wallCount + ceilingCount][];
        for (int i = 0; i < wallCount; i++) {
            lamps[i] = new double[]{(i % 2 == 0 ? -1 : 1) * (HALF - 0.1), 2.4, WALL_Z[i / 2]};
        }
        for (int x = 0; x < CEILING_LIGHT_X.length; x++) {
            for (int z = 0; z < CEILING_LIGHT_Z.length; z++) {
                lamps[wallCount + x * CEILING_LIGHT_Z.length + z] =
                        new double[]{CEILING_LIGHT_X[x], CEILING_LIGHT_Y, CEILING_LIGHT_Z[z], houseLights ? 0.35 : 0};
            }
        }
    }

    public void doLayout() {
        layoutSelectedSeatsPanel();
    }

    void layoutSelectedSeatsPanel() {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        int x = getWidth() - 254;
        int width = 236;
        int y = readOnlyHistory || twoDView ? 150 + 86 + 8 : 198 + 86 + 8;
        int height = Math.max(120, getHeight() - y - 100);
        x += (int) (width * (1 - selectionPanelOpen));
        selectedSeatsPanel.setBounds(x, y, width, height);
        selectedSeatsPanel.setVisible(selectionPanelTarget == 1 || selectionPanelOpen > 0);
    }

    void updateSelectedSeatsPanel() {
        selectedSeatsPanel.setSeats(selection);
        Booking.Seat previewSeat = selectedSeatsPanel.previewSeat();
        if (previewSeat != null) {
            selR = previewSeat.row();
            selC = previewSeat.col();
        }
        selectedSeatsPanel.revalidate();
        int target = selection.isEmpty() ? 0 : 1;
        if (selectionPanelTarget == target) {
            layoutSelectedSeatsPanel();
            repaint();
            return;
        }
        selectionPanelTarget = target;
        if (target == 1) selectedSeatsPanel.setVisible(true);
        if (selectionPanelTimer != null) selectionPanelTimer.stop();
        double from = selectionPanelOpen;
        long start = System.nanoTime();
        Timer animation = new Timer(16, e -> {
            double progress = Math.min(1, (System.nanoTime() - start) / 220_000_000.0);
            double eased = progress * progress * (3 - 2 * progress);
            selectionPanelOpen = from + (target - from) * eased;
            if (progress >= 1) {
                selectionPanelOpen = target;
                selectionPanelTimer.stop();
                if (target == 0) selectedSeatsPanel.setVisible(false);
            }
            layoutSelectedSeatsPanel();
            repaint();
        });
        selectionPanelTimer = animation;
        animation.start();
    }

    void stopAnimations() {
        for (Timer timer : new Timer[]{anim, tween, particleTimer, selectionPanelTimer,
                seatSwitchTimer, viewTransitionTimer}) {
            if (timer != null) timer.stop();
        }
    }

    boolean cameraMoved() {
        if (mode == MAP) return Math.abs(az) > 0.01 || Math.abs(el - DEFAULT_EL) > 0.01 || Math.abs(dist - 24) > 0.15;
        if (mode == FLY && dir < 0) return true;
        if (mode == VIEW) return Math.abs(lookYaw) > 0.01 || Math.abs(lookPitch) > 0.01;
        return false;
    }

    boolean canLeave() { return !chairPreview && (mode == VIEW || mode == FLY && dir > 0); }

    void leave() {
        if (!canLeave()) return;
        stopSeatSwitch();
        chairPreview = false;
        go(-1);
    }

    void select(int r, int c) {
        selection.clear();
        if (r >= 0 && c >= 0) selection.add(new Booking.Seat(r, c));
        selR = r; selC = c;
        selectionMessage = "";
        updateSelectedSeatsPanel();
        if (onPick != null) onPick.accept(r, c);
        repaint();
    }

    void selectBooking(Booking booking) {
        selection.clear();
        selection.addAll(booking.seats);
        selR = booking.row;
        selC = booking.col;
        selectionMessage = "";
        updateSelectedSeatsPanel();
        if (onPick != null) onPick.accept(selR, selC);
        repaint();
    }

    void clearSelection() {
        selection.clear();
        selR = selC = -1;
        selectionMessage = "";
        updateSelectedSeatsPanel();
        if (onPick != null) onPick.accept(-1, -1);
        repaint();
    }

    void toggleSeat(int row, int col) {
        Booking.Seat seat = new Booking.Seat(row, col);
        Booking booked = repo.at(row, col);
        if (booked != null) {
            if (selection.isEmpty() || selection.contains(seat)) selectBooking(booked);
            else selectionMessage = "That seat is already booked.";
            repaint();
            return;
        }
        if (!selection.isEmpty() && repo.at(selR, selC) != null) {
            selectionMessage = "Clear booked group first.";
            repaint();
            return;
        }
        selectionMessage = "";
        if (selection.contains(seat)) {
            selection.remove(seat);
        } else {
            selection.add(seat);
        }
        updateSelectedSeatsPanel();
        if (selection.contains(seat)) {
            selectedSeatsPanel.setPreviewSeat(seat);
            selR = row;
            selC = col;
        } else if (selectedSeatsPanel.previewSeat() != null) {
            Booking.Seat active = selectedSeatsPanel.previewSeat();
            selR = active.row();
            selC = active.col();
        } else {
            selR = selC = -1;
        }
        if (onPick != null) onPick.accept(selR, selC);
        repaint();
    }

    void setMenuAnimating(boolean active) {
        if (menuAnimating == active) return;
        menuAnimating = active;
        if (active) particleTimer.stop();
        else particleTimer.start();
    }

    // smooth return to the default view (top view, or the seat view when sitting)
    void reset() {
        if (mode == FLY && dir > 0) return;
        boolean exiting = mode == FLY && dir < 0;
        boolean sit = mode == VIEW;
        if (exiting) flightDuration = 5e8;
        double a0 = az - 2 * Math.PI * Math.round(az / (2 * Math.PI)), e0 = el, d0 = dist, y0 = lookYaw, p0 = lookPitch;
        long start = System.nanoTime();
        if (tween != null) tween.stop();
        tween = new Timer(4, ev -> {
            double p = Math.min(1, (System.nanoTime() - start) / 7e8), k = p * p * (3 - 2 * p);
            if (sit) { lookYaw = lerp(y0, 0, k); lookPitch = lerp(p0, 0, k); }
            else {
                az = lerp(a0, 0, k); el = lerp(e0, DEFAULT_EL, k); dist = lerp(d0, 24, k);
                if (exiting) { lookYaw = lerp(y0, 0, k); lookPitch = lerp(p0, 0, k); }
            }
            if (p >= 1) tween.stop();
            if (onCameraChange != null) onCameraChange.run();
            repaint();
        });
        tween.start();
    }

    // flight into the seat (1) or back to the top view (-1)
    void go(int d) {
        boolean reversing = mode == FLY;
        dir = d;
        flightDuration = 1.2e9;
        if (!reversing) t = d > 0 ? 0 : 1;
        if (d > 0 && !reversing) { lookYaw = 0; lookPitch = 0; }
        setMode(FLY);
        if (anim != null) anim.stop();
        last = System.nanoTime();
        anim = new Timer(4, ev -> {
            long now = System.nanoTime();
            t += dir * (now - last) / flightDuration;
            last = now;
            if (t >= 1) { t = 1; setMode(VIEW); anim.stop(); }
            else if (t <= 0) { t = 0; setMode(MAP); anim.stop(); }
            repaint();
        });
        anim.start();
    }

    // camera
    void camera(int w, int h) {
        double e = selR < 0 || mode == MAP ? 0 : mode == VIEW ? 1 : t * t * (3 - 2 * t);
        blend = e;
        double X = seatX(selC), Z = zOf(selR), F = floorOf(selR), ce = Math.cos(el);
        if (seatSwitchTimer != null) {
            double progress = Math.min(1, (System.nanoTime() - seatSwitchStarted) / 420_000_000.0);
            double eased = progress * progress * (3 - 2 * progress);
            X = lerp(seatFromX, seatToX, eased);
            Z = lerp(seatFromZ, seatToZ, eased);
            F = lerp(seatFromFloor, seatToFloor, eased);
        }
        double ox = clamp(TX + dist * Math.sin(az) * ce, -HALF + 0.7, HALF - 0.7);
        double oz = clamp(TZ + dist * Math.cos(az) * ce, 0.8, BACK - 0.7);
        double platform = 0;
        for (int r = 0; r < ROWS && oz >= zOf(r) - 0.525; r++) platform = floorOf(r);
        double oy = clamp(CEIL - 0.5 + dist * (Math.sin(el) - Math.sin(DEFAULT_EL)),
                Math.max(1.6, platform + 1.3), CEIL + 4);
        cx = lerp(ox, X, e); cy = lerp(oy, F + 1.3, e); cz = lerp(oz, Z - 0.15, e);
        double dx = lerp(TX, 0, e) - cx, dy = lerp(TY, F + 1.3, e) - cy, dz = lerp(TZ, 0, e) - cz, len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double yaw = Math.atan2(-dx, -dz) + lookYaw * e, pitch = Math.asin(-dy / len) + lookPitch * e;
        double overviewBlend = twoDView ? 0 : 1 - e;
        pitch -= 0.2 * overviewBlend;
        sinP = Math.sin(pitch); cosP = Math.cos(pitch); sinY = Math.sin(yaw); cosY = Math.cos(yaw);
        double overviewScale = 0.62;
        double overviewCenter = 0.5 + 0.02 * overviewBlend;
        foc = lerp(h * overviewScale, h * 0.56, e); midX = w / 2.0; midY = lerp(h * overviewCenter, h * 0.56, e);
        ambient = houseLights ? 0.18 : 0.08;
        house = houseLights ? lerp(0.82, 0.68, e) : lerp(0.55, 0.35, e);
    }

    int[] seatAt(int mx, int my) {
        if (twoDView) return seatAt2D(mx, my);
        return seatAt3D(mx, my);
    }

    int[] seatAt3D(int mx, int my) {
        double bestLabel = Double.POSITIVE_INFINITY;
        int[] labelSeat = null;
        for (double[] label : seatLabels(false)) {
            int r = (int) label[0], c = (int) label[1];
            double wd = label[5] * label[7], ht = wd * 0.62;
            if (Math.abs(mx - label[3]) <= wd / 2 + 3 && Math.abs(my - label[4]) <= ht / 2 + 3
                    && label[2] < bestLabel) {
                bestLabel = label[2];
                labelSeat = new int[]{r, c};
            }
        }
        return labelSeat != null ? labelSeat : seatRayHit(mx, my);
    }

    int[] seatRayHit(int mx, int my) {
        double nx = (mx - midX) / foc, ny = (midY - my) / foc;
        double d0 = ny * sinP + cosP;
        double dx = nx * cosY - d0 * sinY, dy = ny * cosP - sinP, dz = -nx * sinY - d0 * cosY;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        dx /= length; dy /= length; dz /= length;
        double nearest = Double.POSITIVE_INFINITY;
        int[] seat = null;
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++) {
                double x = seatX(c), z = zOf(r), floor = floorOf(r);
                double distance = rayBox(cx, cy, cz, dx, dy, dz,
                        x - 0.31, x + 0.31, floor + 0.18, floor + 1.1, z - 0.26, z + 0.3);
                if (distance < nearest) {
                    nearest = distance;
                    seat = new int[]{r, c};
                }
            }
        return seat;
    }

    double rayBox(double ox, double oy, double oz, double dx, double dy, double dz,
                  double minX, double maxX, double minY, double maxY, double minZ, double maxZ) {
        double[] range = {0, Double.POSITIVE_INFINITY};
        if (!rayAxis(ox, dx, minX, maxX, range)
                || !rayAxis(oy, dy, minY, maxY, range)
                || !rayAxis(oz, dz, minZ, maxZ, range)) return Double.POSITIVE_INFINITY;
        return range[0] > NEAR ? range[0] : range[1] > NEAR ? range[1] : Double.POSITIVE_INFINITY;
    }

    boolean rayAxis(double origin, double direction, double min, double max, double[] range) {
        if (Math.abs(direction) < 1e-8) return origin >= min && origin <= max;
        double a = (min - origin) / direction, b = (max - origin) / direction;
        double near = Math.min(a, b), far = Math.max(a, b);
        range[0] = Math.max(range[0], near);
        range[1] = Math.min(range[1], far);
        return range[0] <= range[1];
    }

    double seatLabelWidth(double depth) {
        return el >= 1.35 ? clamp(24 * 24 / dist, 20, 28) : clamp(foc * 0.42 / depth, 18, 38);
    }

    List<double[]> seatLabels(boolean rendering) {
        List<double[]> labels = new ArrayList<>();
        if (!rendering && hideSeatNumbers) return labels;
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++) {
                if (!isSeatVisible(r, c)) continue;
                boolean sel = selection.contains(new Booking.Seat(r, c)), hov = r == hoverR && c == hoverC;
                if (rendering && hideSeatNumbers && !hov && !sel) continue;
                double[] q = cam(seatX(c), floorOf(r) + 1.75, zOf(r));
                if (q[2] < NEAR) continue;
                labels.add(new double[]{r, c, q[2], midX + foc * q[0] / q[2],
                        midY - foc * q[1] / q[2], seatLabelWidth(q[2]), 0, seatHoverScale(r, c)});
            }
        labels.sort((a, b) -> Double.compare(b[2], a[2]));
        return labels;
    }

    Rectangle2D seatBounds(int row, int col) {
        double seatW;
        double gap;
        double aisle;
        if (readOnlyHistory) {
            seatW = Math.max(19, Math.min(24, (getWidth() - 82.0) / (COLS + 7.0)));
            gap = 12;
            aisle = 24;
        } else {
            seatW = Math.max(19, Math.min(34, (getWidth() - 210.0) / (COLS + 7.0)));
            gap = wideSeatSpacing
                    ? Math.max(14, seatW * 0.36)
                    : Math.max(2, seatW * 0.12);
            aisle = wideSeatSpacing ? seatW * 1.20 : seatW * 0.85;
        }
        double total = COLS * seatW + (COLS - 1) * gap + aisle;
        double start = (getWidth() - total) / 2.0;
        if (!priceSelectionMode && !readOnlyHistory) {
            start += Math.min(0, getWidth() - 254 - 8 - (start + total));
        }
        if (readOnlyHistory) start = Math.max(start, 58);
        double x = start + col * (seatW + gap) + (col >= COLS / 2 ? aisle : 0);
        double rowGap = priceSelectionMode
                ? Math.min(29, Math.max(12, (getHeight() - 232.0) / (ROWS - 1)))
                : wideSeatSpacing
                ? Math.max(34, Math.min(38, (getHeight() - 230.0) / (ROWS - 1)))
                : Math.max(29, (getHeight() - 360.0) / (ROWS - 1));
        double y = (priceSelectionMode ? 205 : wideSeatSpacing ? 180 : 214) + row * rowGap;
        double seatH = priceSelectionMode
                ? Math.max(8, Math.min(25, rowGap - 3))
                : Math.min(31, rowGap - 7);
        return new Rectangle2D.Double(x, y, seatW, seatH);
    }

    boolean isSeatVisible(int row, int col) {
        if (seatVisibilityMode == SHOW_ALL_SEATS) return true;
        boolean occupied = repo.at(row, col) != null;
        if (seatVisibilityMode == SHOW_OCCUPIED_SEATS) return occupied;
        return !occupied;
    }

    int[] seatAt2D(int mx, int my) {
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < COLS; c++)
                if (isSeatVisible(r, c) && seatBounds(r, c).contains(mx, my)) return new int[]{r, c};
        return null;
    }

    void dragSelectPrices(int mx, int my) {
        int[] current = seatAt(mx, my);
        if (current == null) return;
        if (priceDragVisited.isEmpty() && priceDragStart != null) {
            selectPriceDragSeat(priceDragStart.row(), priceDragStart.col());
            priceDragLastRow = priceDragStart.row();
            priceDragLastCol = priceDragStart.col();
        }
        if (priceDragLastRow < 0) {
            selectPriceDragSeat(current[0], current[1]);
        } else {
            int rowDelta = current[0] - priceDragLastRow;
            int colDelta = current[1] - priceDragLastCol;
            int steps = Math.max(Math.abs(rowDelta), Math.abs(colDelta));
            for (int step = 1; step <= steps; step++) {
                int row = priceDragLastRow + (int) Math.round((double) rowDelta * step / steps);
                int col = priceDragLastCol + (int) Math.round((double) colDelta * step / steps);
                selectPriceDragSeat(row, col);
            }
        }
        priceDragLastRow = current[0];
        priceDragLastCol = current[1];
    }

    void selectPriceDragSeat(int row, int col) {
        Booking.Seat seat = new Booking.Seat(row, col);
        if (!priceDragVisited.add(seat)) return;
        if (priceDragVisited.size() == 1 && priceDragStart == null) {
            priceDragSelect = !selection.contains(seat);
        }
        if (priceDragSelect) selection.add(seat);
        else selection.remove(seat);
        selectionMessage = "";
        updateSelectedSeatsPanel();
        if (selection.contains(seat)) {
            selR = row;
            selC = col;
        } else if (selection.isEmpty()) {
            selR = selC = -1;
        }
        if (onPick != null) onPick.accept(selR, selC);
        repaint();
    }

    protected void paintComponent(Graphics g0) {
        if (!twoDView || mode != MAP) {
            super.paintComponent(g0);
            return;
        }
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        drawSeatPlan(g);
        drawViewTransition(g);
        g.dispose();
    }

    void drawSeatPlan(Graphics2D g) {
        int w = getWidth(), h = getHeight();
        g.setPaint(new GradientPaint(0, 0, new Color(12, 19, 34), 0, h, new Color(5, 8, 17)));
        g.fillRect(0, 0, w, h);
        Rectangle2D firstSeat = seatBounds(0, 0);
        Rectangle2D lastSeat = seatBounds(ROWS - 1, COLS - 1);
        int planX = (int) Math.floor(firstSeat.getX() - 42);
        int planY = (int) Math.floor(firstSeat.getY() - 34);
        int planRight = (int) Math.ceil(lastSeat.getMaxX() + 18);
        int planBottom = (int) Math.ceil(lastSeat.getMaxY() + 24);
        g.setColor(new Color(28, 38, 57, 150));
        g.fillRoundRect(planX, planY, planRight - planX, planBottom - planY, 30, 30);
        g.setColor(new Color(130, 165, 205, 48));
        g.drawRoundRect(planX, planY, planRight - planX - 1, planBottom - planY - 1, 30, 30);

        int screenW = Math.max(260, planRight - planX - 48);
        double seatCenter = (firstSeat.getCenterX() + lastSeat.getCenterX()) / 2;
        int screenX = (int) Math.round(seatCenter - screenW / 2.0);
        g.setColor(new Color(72, 152, 255, 24));
        int screenY = readOnlyHistory ? 92 : 124;
        g.fillRoundRect(screenX - 10, screenY - 6, screenW + 20, 42, 18, 18);
        g.setPaint(new GradientPaint(screenX, 126, new Color(95, 190, 245), screenX, 164, new Color(35, 83, 158)));
        g.setPaint(new GradientPaint(screenX, screenY, new Color(95, 190, 245),
                screenX, screenY + 34, new Color(35, 83, 158)));
        g.fillRoundRect(screenX, screenY, screenW, 28, 12, 12);
        g.setFont(new Font("SansSerif", Font.BOLD, (int) clamp(screenW * 0.022, 10, 16)));
        g.setColor(Color.WHITE);
        String screenText = "SCREEN";
        g.drawString(screenText, screenX + (screenW - g.getFontMetrics().stringWidth(screenText)) / 2,
                screenY + 19);

        g.setFont(new Font("SansSerif", Font.BOLD, 10));
        g.setColor(new Color(194, 210, 230));
        FontMetrics columnMetrics = g.getFontMetrics();
        for (int c = 0; c < COLS; c++) {
            Rectangle2D seat = seatBounds(0, c);
            String column = String.valueOf(c + 1);
            g.drawString(column, (float) (seat.getCenterX() - columnMetrics.stringWidth(column) / 2.0),
                    (float) seat.getY() - 6);
        }

        for (int r = 0; r < ROWS; r++) {
            Rectangle2D first = seatBounds(r, 0);
            g.setFont(new Font("SansSerif", Font.BOLD, 12));
            g.setColor(new Color(194, 210, 230));
            String row = String.valueOf((char) ('A' + r));
            g.drawString(row, (float) first.getX() - 28, (float) first.getCenterY() + 4);
            for (int c = 0; c < COLS; c++) {
                Rectangle2D rect = seatBounds(r, c);
                Booking.Seat seat = new Booking.Seat(r, c);
                Booking booking = repo.at(r, c);
                if (!isSeatVisible(r, c)) continue;
                boolean selected = selection.contains(seat), hover = r == hoverR && c == hoverC;
                double scale = seatHoverScale(r, c);
                double seatW = rect.getWidth() * scale, seatH = rect.getHeight() * scale;
                double seatX = rect.getCenterX() - seatW / 2, seatY = rect.getCenterY() - seatH / 2;
                Color fill = selected ? new Color(246, 184, 55) :
                        booking != null ? new Color(176, 55, 70) :
                                hover ? new Color(75, 195, 160) : new Color(32, 132, 108);
                g.setColor(new Color(0, 0, 0, 70));
                g.fillRoundRect((int) seatX, (int) seatY + 3, (int) seatW, (int) seatH, 9, 9);
                g.setColor(fill);
                g.fillRoundRect((int) seatX, (int) seatY, (int) seatW, (int) seatH, 9, 9);
                g.setColor(selected || hover ? Color.WHITE : new Color(215, 232, 240, 150));
                g.drawRoundRect((int) seatX, (int) seatY, (int) seatW, (int) seatH, 9, 9);
                int labelSize = (int) clamp(rect.getWidth() * 0.32, 8, 10);
                g.setFont(new Font("SansSerif", Font.BOLD, labelSize).deriveFont((float) (labelSize * scale)));
                g.setColor(selected ? new Color(37, 29, 13) : Color.WHITE);
                String label = Booking.label(r, c);
                g.drawString(label, (float) (rect.getCenterX() - g.getFontMetrics().stringWidth(label) / 2.0),
                        (float) (rect.getCenterY() + g.getFontMetrics().getAscent() / 3.2));
                boolean marker = selected && r == selR && c == selC;
                if (marker) drawSelectedMarker(g, rect.getCenterX(), rect.getCenterY(), rect.getHeight());
            }
        }
        drawInfoCard(g);
        drawHelpTips(g);
        if (hoverR >= 0 && !selection.contains(new Booking.Seat(hoverR, hoverC))) {
            Rectangle2D rect = seatBounds(hoverR, hoverC);
            double scale = seatHoverScale(hoverR, hoverC);
            double seatW = rect.getWidth() * scale, seatH = rect.getHeight() * scale;
            drawHoverPrice(g, rect.getCenterX(), rect.getCenterY() - seatH / 2, seatW, seatH, hoverR, hoverC);
        }
    }

    void drawInfoCard(Graphics2D g) {
        int x = getWidth() - 254;
        int y = priceSelectionMode || readOnlyHistory ? 8 : twoDView ? 150 : 198;
        int width = 236, height = 86;
        g.setColor(new Color(5, 11, 23, 222));
        g.fillRoundRect(x, y, width, height, 18, 18);
        g.setColor(new Color(125, 170, 212, 90));
        g.drawRoundRect(x, y, width - 1, height - 1, 18, 18);
        g.setFont(new Font("SansSerif", Font.BOLD, 12));
        g.setColor(new Color(232, 242, 255));
        g.drawString("SEAT GUIDE", x + 14, y + 22);
        g.setFont(new Font("SansSerif", Font.PLAIN, 11));
        g.setColor(new Color(190, 205, 224));
        String status = readOnlyHistory
                ? "Showing history (read-only)"
                : selectionMessage.isEmpty()
                ? (selection.isEmpty() ? "Select available seats"
                : selection.size() + (selection.size() == 1 ? " seat selected" : " seats selected"))
                : selectionMessage;
        g.drawString(status, x + 14, y + 43);
        String priceText;
        if (readOnlyHistory) {
            priceText = "Use the filters above to view seats";
        } else if (hoverR >= 0) {
            priceText = "HOVER " + Booking.label(hoverR, hoverC) + "  "
                    + Booking.money(Booking.seatPrice(hoverR, hoverC));
        } else if (selection.isEmpty()) {
            priceText = "Hover a seat to see its price";
        } else {
            double total = 0;
            for (Booking.Seat seat : selection) total += Booking.seatPrice(seat.row(), seat.col());
            priceText = "SELECTED TOTAL  " + Booking.money(total);
        }
        g.drawString(priceText, x + 14, y + 62);
        Color[] colors = readOnlyHistory
                ? new Color[]{new Color(32, 132, 108), new Color(176, 55, 70)}
                : new Color[]{new Color(32, 132, 108), new Color(176, 55, 70), new Color(246, 184, 55)};
        String[] names = readOnlyHistory
                ? new String[]{"Available", "Booked"}
                : new String[]{"Available", "Booked", "Selected"};
        for (int i = 0; i < colors.length; i++) {
            int sx = x + 14 + i * (readOnlyHistory ? 100 : 70);
            g.setColor(colors[i]);
            int sy = y + 69;
            g.fillRoundRect(sx, sy, 12, 12, 4, 4);
            g.setColor(new Color(205, 216, 230));
            g.drawString(names[i], sx + 17, sy + 10);
        }
    }

    void drawHelpTips(Graphics2D g) {
        int x = 16;
        int y = priceSelectionMode || readOnlyHistory ? 8 : 62;
        int width = priceSelectionMode ? 235 : twoDView ? 204 : 250;
        int height = priceSelectionMode ? 116 : 134;
        g.setColor(new Color(5, 11, 23, twoDView ? 255 : 222));
        g.fillRoundRect(x, y, width, height, 14, 14);
        g.setColor(new Color(145, 172, 209, 130));
        g.drawRoundRect(x, y, width - 1, height - 1, 14, 14);
        g.setColor(new Color(246, 184, 55));
        g.fillRoundRect(x + 12, y + 12, 4, 14, 4, 4);
        g.setFont(new Font("SansSerif", Font.BOLD, 14));
        g.setColor(new Color(255, 215, 125));
        g.drawString("QUICK GUIDE", x + 23, y + 24);
        g.setFont(new Font("SansSerif", Font.PLAIN, 12));
        g.setColor(new Color(190, 205, 224));
        if (readOnlyHistory) {
            g.drawString("Read-only seat history.", x + 12, y + 48);
            g.drawString("Occupied seats are shown in red.", x + 12, y + 67);
            g.drawString("Use ALL / OCCUPIED / AVAILABLE.", x + 12, y + 86);
            g.drawString(twoDView ? "3D Preview: Explore the cinema." : "Drag: Rotate the camera.",
                    x + 12, y + 105);
        } else if (priceSelectionMode && twoDView) {
            g.drawString("Click: Select or deselect.", x + 12, y + 48);
            g.drawString("Click and drag: Select many seats.", x + 12, y + 67);
            g.drawString("Drag across rows for bulk pricing.", x + 12, y + 86);
            g.drawString("3D Preview: Change the seat view.", x + 12, y + 105);
        } else if (priceSelectionMode) {
            g.drawString("Left-click: Select or deselect.", x + 12, y + 48);
            g.drawString("Click and drag: Rotate the camera.", x + 12, y + 67);
            g.drawString("Scroll: Zoom the cinema view.", x + 12, y + 86);
            g.drawString("2D Seat Map: Drag-select seats.", x + 12, y + 105);
        } else if (twoDView) {
            g.drawString("Left-click: Select or deselect.", x + 12, y + 48);
            g.drawString("Right-click: Select for preview.", x + 12, y + 67);
            g.drawString("3D Preview: Explore the cinema.", x + 12, y + 86);
            g.drawString("Preview Selected Seat:", x + 12, y + 105);
            g.drawString("Open this seat's view in 3D.", x + 12, y + 124);
        } else {
            g.drawString("Left-click: Select or deselect.", x + 12, y + 48);
            g.drawString("Right-click: Select for preview.", x + 12, y + 67);
            g.drawString("Double-click a seat: Enter seat view.", x + 12, y + 86);
            g.drawString("Click and drag: Rotate the camera.", x + 12, y + 105);
        }
    }

    // scene
    void scene(Graphics2D g) {
        if (!gpuFrame) {
            g.setColor(new Color(4, 4, 8));
            g.fillRect(0, 0, getWidth(), getHeight());
        }
        room(g);
        stage(g);
        crowd(g);
        projectorParticles(g);
    }

    // wall rectangle: o = {x, y, z, ux, uz, nx, nz}
    void wall(Graphics2D g, Color c, boolean lit, double[] o, double u0, double v0, double u1, double v1, double off) {
        double[][] uv = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
        double[] p = new double[12];
        for (int i = 0; i < 4; i++) { p[3 * i] = o[0] + o[3] * uv[i][0] + o[5] * off; p[3 * i + 1] = o[1] + uv[i][1]; p[3 * i + 2] = o[2] + o[4] * uv[i][0] + o[6] * off; }
        if (lit) face(g, c, o[5], 0, o[6], p); else fill(g, c, p);
    }

    double[] wallPt(double[] o, double u, double v, double off) { return new double[]{o[0] + o[3] * u + o[5] * off, o[1] + v, o[2] + o[4] * u + o[6] * off}; }

    double[] scr(double[] p) {
        double[] q = cam(p[0], p[1], p[2]);
        return q[2] < NEAR ? null : new double[]{midX + foc * q[0] / q[2], midY - foc * q[1] / q[2]};
    }

    // double door
    void door(Graphics2D g, double[] o, Color glass) {
        wall(g, new Color(20, 18, 22), true, o, -0.1, 0, 1.9, 2.5, 0.01);
        for (int k = 0; k < 2; k++) {
            double u0 = k * 0.9 + 0.03, u1 = k * 0.9 + 0.87;
            wall(g, new Color(45, 34, 32), true, o, u0, 0.02, u1, 2.4, 0.03);
            wall(g, glass, false, o, u0 + 0.15, 1.35, u1 - 0.15, 2.2, 0.04);
            wall(g, new Color(205, 205, 215), false, o, k == 0 ? 0.76 : 0.94, 0.9, k == 0 ? 0.8 : 0.98, 1.4, 0.05);
        }
    }

    // wall speaker that floats on brackets
    void speaker(Graphics2D g, double x, double y, double z, double dx, double dz) {
        double ax = dx != 0 ? 0.2 : 0.32, az = dx != 0 ? 0.32 : 0.2;
        Color body = new Color(26, 26, 32), cone = new Color(78, 78, 90), dark = new Color(30, 30, 36);
        box(g, x - ax, x + ax, y - 0.5, y + 0.5, z - az, z + az, body);
        double fx = x + dx * (ax + 0.005), fz = z + dz * (az + 0.005);
        ball(g, fx, y - 0.14, fz, dx != 0 ? 0.02 : 0.19, 0.19, dz != 0 ? 0.02 : 0.19, cone, 7, 10, false);
        ball(g, fx, y - 0.14, fz, dx != 0 ? 0.03 : 0.07, 0.07, dz != 0 ? 0.03 : 0.07, dark, 4, 8, false);
        ball(g, fx, y + 0.3, fz, dx != 0 ? 0.02 : 0.07, 0.07, dz != 0 ? 0.02 : 0.07, cone, 4, 8, false);
        for (int k = -1; k <= 1; k += 2)
            limb(g, x - dx * ax, y + k * 0.3, z - dz * az, x - dx * (ax + 0.3), y + k * 0.3, z - dz * (az + 0.3), 0.03, 0.03, dark);
    }

    // ceiling projector
    void projector(Graphics2D g) {
        double dx = cx, dy = cy - PROJECTOR_Y, dz = cz - (PROJECTOR_Z - 0.45);
        if (blend > 0.6 || dx * dx + dy * dy + dz * dz < 9) return;
        Color body = new Color(70, 72, 82);
        double x = 0;
        limb(g, x, CEIL, PROJECTOR_Z, x, PROJECTOR_Y + 0.17, PROJECTOR_Z, 0.03, 0.03, body);
        box(g, x - 0.3, x + 0.3, PROJECTOR_Y - 0.18, PROJECTOR_Y + 0.18, PROJECTOR_Z - 0.4, PROJECTOR_Z + 0.4, body);
        ball(g, x, PROJECTOR_Y, PROJECTOR_Z - 0.45, 0.1, 0.1, 0.07, new Color(150, 185, 225), 6, 10, false);
        projectorGlow(g);
    }

    void projectorGlow(Graphics2D g) {
        double x = 0, y = PROJECTOR_Y, z = PROJECTOR_Z - 0.43;
        double dx = cx - x, dy = cy - y, dz = cz - z;
        if (blend > 0.6 || dx * dx + dy * dy + dz * dz < 9) return;
        glowSquare(g, x, y, z, 0.32, new Color(120, 175, 255, 24));
        glowSquare(g, x, y, z + 0.002, 0.21, new Color(170, 210, 255, 42));
        glowSquare(g, x, y, z + 0.004, 0.1, new Color(225, 240, 255, 88));
    }

    void glowSquare(Graphics2D g, double x, double y, double z, double r, Color color) {
        fill(g, color, x - r, y - r, z, x + r, y - r, z,
                x + r, y + r, z, x - r, y + r, z);
    }

    // room
    void room(Graphics2D g) {
        if (cy <= CEIL) face(g, houseLights ? new Color(42, 40, 47) : new Color(24, 22, 32),
                0, -1, 0, -HALF, CEIL, -0.3, HALF, CEIL, -0.3, HALF, CEIL, BACK, -HALF, CEIL, BACK);
        ceilingLights(g);
        for (int s = -1; s <= 1; s += 2) {
            double x = s * HALF;
            for (int i = 0; i < BACK; i++) {
                face(g, i % 2 == 0 ? new Color(74, 26, 40) : new Color(54, 17, 31), -s, 0, 0, x, 1.16, i, x, CEIL, i, x, CEIL, i + 1, x, 1.16, i + 1);
                face(g, new Color(46, 32, 38), -s, 0, 0, x, 0, i, x, 1.1, i, x, 1.1, i + 1, x, 0, i + 1);
                fill(g, new Color(90, 68, 48), x - s * 0.02, 1.6, i + 0.5, x - s * 0.02, CEIL - 0.8, i + 0.5, x - s * 0.02, CEIL - 0.8, i + 0.55, x - s * 0.02, 1.6, i + 0.55);
            }
            fill(g, new Color(76, 58, 34), x, 1.1, 0, x, 1.16, 0, x, 1.16, BACK, x, 1.1, BACK);
            for (double z : new double[]{4.5, 9.5, 14.5, 19.5}) speaker(g, s * (HALF - 0.5), 5.2, z, -s, 0);
            speaker(g, s * (HALF - 1.1), 5.5, BACK - 0.5, 0, -1);
        }
        for (int i = 0; i < 20; i++) {
            double x0 = -HALF + i * HALF * 0.1;
            double x1 = x0 + HALF * 0.1;
            Color panel = i % 2 == 0 ? new Color(38, 18, 28) : new Color(30, 14, 23);
            face(g, panel, 0, 0, -1, x0, 1.0, BACK, x1, 1.0, BACK, x1, CEIL, BACK, x0, CEIL, BACK);
        }
        door(g, new double[]{-HALF, 0, 0.9, 0, 1, 1, 0}, new Color(14, 32, 25));
        door(g, new double[]{HALF, 0, 2.7, 0, -1, -1, 0}, new Color(14, 32, 25));
        projector(g);
        face(g, new Color(52, 20, 34), 0, 1, 0, -HALF, 0, -0.3, HALF, 0, -0.3, HALF, 0, zOf(0) - 0.525, -HALF, 0, zOf(0) - 0.525);
    }

    void ceilingLights(Graphics2D g) {
        for (double x : CEILING_LIGHT_X) {
            for (double z : CEILING_LIGHT_Z) {
                ceilingDisc(g, x, CEILING_LIGHT_Y, z, 0.09, new Color(54, 58, 66));
                ceilingDisc(g, x, CEILING_LIGHT_Y + 0.005, z, 0.065,
                        houseLights ? new Color(255, 244, 216) : new Color(85, 89, 96));
                ceilingDisc(g, x, CEILING_LIGHT_Y + 0.008, z, 0.035,
                        houseLights ? new Color(255, 255, 242) : new Color(58, 61, 67));
            }
        }
    }

    void ceilingDisc(Graphics2D g, double x, double y, double z, double radius, Color color) {
        double[] p = cam(x, y, z);
        if (p[2] < NEAR) return;
        double[] points = new double[16 * 3];
        for (int i = 0; i < 16; i++) {
            double angle = 2 * Math.PI * i / 16;
            double px = p[0] + Math.cos(angle) * radius;
            double py = p[1] + Math.sin(angle) * radius;
            double d0 = py * sinP + p[2] * cosP;
            points[i * 3] = cx + px * cosY - d0 * sinY;
            points[i * 3 + 1] = cy + py * cosP - p[2] * sinP;
            points[i * 3 + 2] = cz - px * sinY - d0 * cosY;
        }
        fill(g, color, points);
    }

    // stage: curtains, screen, light cone
    void stage(Graphics2D g) {
        face(g, new Color(14, 10, 14), 0, 0, 1, -HALF, 0, -0.3, HALF, 0, -0.3, HALF, CEIL, -0.3, -HALF, CEIL, -0.3);
        Color[] vel = {new Color(112, 18, 34), new Color(70, 10, 22)};
        double pw = (HALF - SCREEN_HALF) / 4;
        for (int i = 0; i < 4; i++)
            for (int s = -1; s <= 1; s += 2)
                face(g, vel[i % 2], 0, 0, 1, s * (SCREEN_HALF + i * pw), 0, -0.05, s * (SCREEN_HALF + (i + 1) * pw), 0, -0.05, s * (SCREEN_HALF + (i + 1) * pw), CEIL, -0.05, s * (SCREEN_HALF + i * pw), CEIL, -0.05);
        for (int i = 0; i < 24; i++) {
            double x0 = -SCREEN_HALF + i * SCREEN_HALF / 12;
            face(g, vel[i % 2], 0, 0, 1, x0, SCREEN_TOP + 0.12, -0.05, x0 + SCREEN_HALF / 12, SCREEN_TOP + 0.12, -0.05, x0 + SCREEN_HALF / 12, CEIL, -0.05, x0, CEIL, -0.05);
        }
        face(g, new Color(5, 5, 8), 0, 0, 1,
                -SCREEN_HALF - 0.18, SCREEN_BOTTOM - 0.18, -0.01,
                SCREEN_HALF + 0.18, SCREEN_BOTTOM - 0.18, -0.01,
                SCREEN_HALF + 0.18, SCREEN_TOP + 0.18, -0.01,
                -SCREEN_HALF - 0.18, SCREEN_TOP + 0.18, -0.01);
        if (screen(-SCREEN_HALF, SCREEN_BOTTOM, 0.02, SCREEN_HALF, SCREEN_BOTTOM, 0.02,
                SCREEN_HALF, SCREEN_TOP, 0.02, -SCREEN_HALF, SCREEN_TOP, 0.02) != null) {
            for (int i = 0; i < 96; i++) {
                double top = lerp(SCREEN_TOP, SCREEN_BOTTOM, i / 96.0);
                double bottom = lerp(SCREEN_TOP, SCREEN_BOTTOM, (i + 1) / 96.0);
                fill(g, skyColor((i + 0.5) / 96), -SCREEN_HALF, top, 0.02, SCREEN_HALF, top, 0.02,
                        SCREEN_HALF, bottom, 0.02, -SCREEN_HALF, bottom, 0.02);
            }
            for (double[] star : screenStars) {
                double x = lerp(-SCREEN_HALF, SCREEN_HALF, star[0]);
                double y = lerp(SCREEN_TOP, SCREEN_BOTTOM, star[1]);
                fill(g, new Color(164, 170, 215), x - 0.018, y - 0.018, 0.021,
                        x + 0.018, y - 0.018, 0.021, x + 0.018, y + 0.018, 0.021, x - 0.018, y + 0.018, 0.021);
            }
            double sunX = SCREEN_HALF * 0.24, sunY = lerp(SCREEN_TOP, SCREEN_BOTTOM, 0.66);
            screenDisc(g, new Color(255, 246, 212), sunX, sunY, 0.68, 0.022);
            double[][][] hills = {{{0, .72}, {.12, .64}, {.25, .70}, {.4, .58}, {.55, .70}, {.7, .62}, {.85, .72}, {1, .66}, {1, 1}, {0, 1}},
                    {{0, .86}, {.18, .78}, {.32, .88}, {.5, .80}, {.68, .90}, {.85, .82}, {1, .88}, {1, 1}, {0, 1}}};
            Color[] hillColors = {new Color(86, 50, 100), new Color(22, 16, 40)};
            for (int k = 0; k < hills.length; k++) {
                double[] points = new double[hills[k].length * 3];
                for (int i = 0; i < hills[k].length; i++) {
                    points[3 * i] = lerp(-SCREEN_HALF, SCREEN_HALF, hills[k][i][0]);
                    points[3 * i + 1] = lerp(SCREEN_TOP, SCREEN_BOTTOM, hills[k][i][1]);
                    points[3 * i + 2] = 0.023 + k * 0.001;
                }
                fill(g, hillColors[k], points);
            }
            projectionBeam(g);
            screenGlow(g);
            screenWash(g);
        }
    }

    void projectionBeam(Graphics2D g) {
        if (blend > 0.6) return;
        double x = 0, y = PROJECTOR_Y, z = PROJECTOR_Z - 0.45;
        double[][] screen = {{-SCREEN_HALF, SCREEN_BOTTOM, 0.04}, {SCREEN_HALF, SCREEN_BOTTOM, 0.04},
                {SCREEN_HALF, SCREEN_TOP, 0.04}, {-SCREEN_HALF, SCREEN_TOP, 0.04}};
        Color beam = new Color(205, 220, 255, 8);
        for (int i = 0; i < screen.length; i++) {
            double[] a = screen[i], b = screen[(i + 1) % screen.length];
            fill(g, beam, x, y, z, a[0], a[1], a[2], b[0], b[1], b[2]);
        }
    }

    void screenGlow(Graphics2D g) {
        double edge = Math.min(0.72, CEIL - SCREEN_TOP - 0.02);
        screenGlowBand(g, edge, 0.033, new Color(130, 165, 255, 28));
        screenGlowBand(g, edge * 0.5, 0.036, new Color(170, 200, 255, 64));
    }

    void screenGlowBand(Graphics2D g, double edge, double z, Color glow) {
        fill(g, glow, -SCREEN_HALF - edge, SCREEN_BOTTOM - edge, z, -SCREEN_HALF, SCREEN_BOTTOM - edge, z,
                -SCREEN_HALF, SCREEN_TOP + edge, z, -SCREEN_HALF - edge, SCREEN_TOP + edge, z);
        fill(g, glow, SCREEN_HALF, SCREEN_BOTTOM - edge, z, SCREEN_HALF + edge, SCREEN_BOTTOM - edge, z,
                SCREEN_HALF + edge, SCREEN_TOP + edge, z, SCREEN_HALF, SCREEN_TOP + edge, z);
        fill(g, glow, -SCREEN_HALF, SCREEN_TOP, z, SCREEN_HALF, SCREEN_TOP, z,
                SCREEN_HALF, SCREEN_TOP + edge, z, -SCREEN_HALF, SCREEN_TOP + edge, z);
        fill(g, glow, -SCREEN_HALF, SCREEN_BOTTOM - edge, z, SCREEN_HALF, SCREEN_BOTTOM - edge, z,
                SCREEN_HALF, SCREEN_BOTTOM, z, -SCREEN_HALF, SCREEN_BOTTOM, z);
    }

    void screenWash(Graphics2D g) {
        fill(g, new Color(155, 185, 255, 10), -6.5, 0.025, 0.05, 6.5, 0.025, 0.05,
                4.4, 0.025, 6.2, -4.4, 0.025, 6.2);
        fill(g, new Color(175, 200, 255, 12), -5.2, 0.027, 0.05, 5.2, 0.027, 0.05,
                3.4, 0.027, 4.8, -3.4, 0.027, 4.8);
        fill(g, new Color(205, 220, 255, 16), -3.8, 0.029, 0.05, 3.8, 0.029, 0.05,
                2.5, 0.029, 3.2, -2.5, 0.029, 3.2);
    }

    void projectorParticles(Graphics2D g) {
        double time = System.nanoTime() * 1e-9;
        double sourceX = 0, sourceY = PROJECTOR_Y, sourceZ = PROJECTOR_Z - 0.43;
        double dx = cx - sourceX, dy = cy - sourceY, dz = cz - sourceZ;
        if (blend > 0.6 || dx * dx + dy * dy + dz * dz < 9) return;
        for (double[] target : particleTargets) {
            double progress = (time * 0.28 + target[2]) % 1;
            double x = lerp(sourceX, target[0], progress), y = lerp(sourceY, target[1], progress);
            double z = lerp(sourceZ, 0.06, progress), r = 0.018 + progress * 0.018;
            glowSquare(g, x, y, z, r * 2.2, new Color(140, 185, 255, 26));
            glowSquare(g, x, y, z + 0.001, r, new Color(200, 225, 255, 90));
            glowSquare(g, x, y, z + 0.002, r * 0.35, new Color(255, 255, 245, 220));
        }
    }

    Color skyColor(double t) {
        int i = 0;
        while (i < SKY_STOPS.length - 2 && t > SKY_STOPS[i + 1]) i++;
        double f = (t - SKY_STOPS[i]) / (SKY_STOPS[i + 1] - SKY_STOPS[i]);
        Color a = SCREEN_SKY[i], b = SCREEN_SKY[i + 1];
        return new Color((int) lerp(a.getRed(), b.getRed(), f), (int) lerp(a.getGreen(), b.getGreen(), f),
                (int) lerp(a.getBlue(), b.getBlue(), f));
    }

    void screenDisc(Graphics2D g, Color color, double x, double y, double radius, double z) {
        double[] points = new double[36 * 3];
        for (int i = 0; i < 36; i++) {
            double a = 2 * Math.PI * i / 36;
            points[3 * i] = x + radius * Math.cos(a);
            points[3 * i + 1] = y + radius * Math.sin(a);
            points[3 * i + 2] = z;
        }
        fill(g, color, points);
    }

    Runnable[] seatParts(Graphics2D g, int r, int c) {
        double X = seatX(c), Z = zOf(r), F = floorOf(r);
        boolean sel = selection.contains(new Booking.Seat(r, c)), hov = mode == MAP && r == hoverR && c == hoverC;
        Color velvet = sel ? new Color(230, 175, 40) : hov ? new Color(200, 70, 84) : new Color(128, 22, 38), dark = new Color(30, 30, 36);
        Runnable cushion = () -> box(g, X - 0.25, X + 0.25, F + 0.18, F + 0.45, Z - 0.26, Z + 0.18, velvet);
        Runnable leftArm = () -> box(g, X - 0.31, X - 0.25, F + 0.43, F + 0.62, Z - 0.24, Z + 0.28, dark);
        Runnable rightArm = () -> box(g, X + 0.25, X + 0.31, F + 0.43, F + 0.62, Z - 0.24, Z + 0.28, dark);
        Runnable back = () -> {
            box(g, X - 0.25, X + 0.25, F + 0.45, F + 1.1, Z + 0.17, Z + 0.3, velvet);
            if (cz < Z + 0.17) {
                Color panel = sel ? new Color(205, 155, 44) : hov ? new Color(158, 44, 58) : new Color(112, 21, 34);
                face(g, panel, 0, 0, -1,
                        X - 0.15, F + 0.57, Z + 0.158,
                        X + 0.15, F + 0.57, Z + 0.158,
                        X + 0.17, F + 0.61, Z + 0.158,
                        X + 0.17, F + 0.98, Z + 0.158,
                        X + 0.14, F + 1.02, Z + 0.158,
                        X - 0.14, F + 1.02, Z + 0.158,
                        X - 0.17, F + 0.98, Z + 0.158,
                        X - 0.17, F + 0.61, Z + 0.158);
                fill(g, new Color(190, 86, 96), X - 0.1, F + 0.95, Z + 0.157,
                        X + 0.1, F + 0.95, Z + 0.157, X + 0.1, F + 0.958, Z + 0.157,
                        X - 0.1, F + 0.958, Z + 0.157);
            }
        };
        Runnable top = () -> seatTop(g, X, F, Z, velvet);
        return new Runnable[]{cushion, leftArm, rightArm, back, top};
    }

    void seatTop(Graphics2D g, double x, double floor, double z, Color color) {
        double[] bx = {x - 0.205, x + 0.205, x + 0.25, x + 0.25, x + 0.205, x - 0.205, x - 0.25, x - 0.25};
        double[] bz = {z + 0.17, z + 0.17, z + 0.215, z + 0.255, z + 0.30, z + 0.30, z + 0.255, z + 0.215};
        double[] tx = {x - 0.17, x + 0.17, x + 0.21, x + 0.21, x + 0.17, x - 0.17, x - 0.21, x - 0.21};
        double[] tz = {z + 0.19, z + 0.19, z + 0.22, z + 0.25, z + 0.28, z + 0.28, z + 0.25, z + 0.22};
        double bottom = floor + 1.1, top = floor + 1.22;
        double[] cap = new double[24];
        for (int i = 0; i < 8; i++) {
            int j = (i + 1) % 8;
            double mx = (bx[i] + bx[j] + tx[i] + tx[j]) / 4 - x;
            double mz = (bz[i] + bz[j] + tz[i] + tz[j]) / 4 - (z + 0.235);
            double n = Math.hypot(mx, mz);
            face(g, color, mx / n, 0, mz / n, bx[i], bottom, bz[i], bx[j], bottom, bz[j],
                    tx[j], top, tz[j], tx[i], top, tz[i]);
            cap[i * 3] = tx[i]; cap[i * 3 + 1] = top; cap[i * 3 + 2] = tz[i];
        }
        face(g, color, 0, 1, 0, cap);
    }

    // steps and seats, painted far to near
    void crowd(Graphics2D g) {
        class Item { double d; Runnable r; Item(double d, Runnable r) { this.d = d; this.r = r; } }
        java.util.List<Item> items = new java.util.ArrayList<>();
        Color carpet = new Color(52, 20, 34);
        int lastRow = ROWS - 1;
        items.add(new Item(depth(0, floorOf(lastRow) / 2, (zOf(lastRow) + 0.525 + BACK) / 2) + 0.4, () -> box(g, -HALF, HALF, 0, floorOf(lastRow), zOf(lastRow) + 0.525, BACK, carpet)));
        for (int r = 0; r < ROWS; r++) {
            final int row = r;
            items.add(new Item(depth(0, floorOf(r) / 2, zOf(r)) + 0.4, () -> {
                box(g, -HALF, HALF, 0, floorOf(row), zOf(row) - 0.525, zOf(row) + 0.525, carpet);
                double floor = floorOf(row), z = zOf(row);
                stepLight(g, 0, floor, z);
                stepLight(g, -8.0, floor, z);
                stepLight(g, 8.0, floor, z);
                for (int s = -1; s <= 1; s += 2) {
                    fill(g, new Color(160, 115, 55), s * 7.5, floorOf(row) + 0.012, zOf(row) - 0.53, s * (HALF - 0.1), floorOf(row) + 0.012, zOf(row) - 0.53, s * (HALF - 0.1), floorOf(row) + 0.012, zOf(row) - 0.48, s * 7.5, floorOf(row) + 0.012, zOf(row) - 0.48);
                }
                fill(g, new Color(160, 115, 55), -AISLE / 2, floorOf(row) + 0.012, zOf(row) - 0.53, AISLE / 2, floorOf(row) + 0.012, zOf(row) - 0.53, AISLE / 2, floorOf(row) + 0.012, zOf(row) - 0.48, -AISLE / 2, floorOf(row) + 0.012, zOf(row) - 0.48);
            }));
            for (int c = 0; c < COLS; c++) {
                final int col = c;
                if (!isSeatVisible(row, col)) continue;
                double X = seatX(c), Z = zOf(r), F = floorOf(r);
                double d = depth(X, F + 0.6, Z);
                if (d > -0.8) {
                    Runnable[] parts = seatParts(g, row, col);
                    items.add(new Item(depth(X, F + 0.315, Z - 0.04), parts[0]));
                    items.add(new Item(depth(X - 0.28, F + 0.525, Z + 0.02), parts[1]));
                    items.add(new Item(depth(X + 0.28, F + 0.525, Z + 0.02), parts[2]));
                    items.add(new Item(depth(X, F + 0.775, Z + 0.235), parts[3]));
                    items.add(new Item(depth(X, F + 1.11, Z + 0.235), parts[4]));
                    if (repo.at(row, col) != null && d > 0.35) {
                        boolean behind = depth(X, F + 0.8, Z + 0.24) < depth(X, F + 0.8, Z - 0.05);
                        items.add(new Item(depth(X, F + 0.9, Z + 0.05), () -> Person3D.of(this, X, F, Z, row * COLS + col + 3).draw(g, behind)));
                    }
                }
            }
        }
        items.sort((a, b) -> Double.compare(b.d, a.d));
        for (Item it : items) it.r.run();
    }

    void stepLight(Graphics2D g, double x, double floor, double z) {
        double y = floor + 0.014;
        fill(g, new Color(48, 34, 25), x - 0.14, y, z - 0.50, x + 0.14, y, z - 0.50,
                x + 0.14, y, z - 0.40, x - 0.14, y, z - 0.40);
        fill(g, new Color(238, 153, 63), x - 0.105, y + 0.001, z - 0.49, x + 0.105, y + 0.001, z - 0.49,
                x + 0.105, y + 0.001, z - 0.41, x - 0.105, y + 0.001, z - 0.41);
        fill(g, new Color(255, 218, 132), x - 0.055, y + 0.002, z - 0.475, x + 0.055, y + 0.002, z - 0.475,
                x + 0.055, y + 0.002, z - 0.425, x - 0.055, y + 0.002, z - 0.425);
    }

    // vignette, seat labels, hints
    @Override
    void overlay(Graphics2D g) {
        int w = getWidth(), h = getHeight();
        g.setPaint(new RadialGradientPaint(new Point2D.Double(midX, h * 0.55), (float) (Math.max(w, h) * 0.8), new float[]{0.5f, 1f}, new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, (int) (70 + 130 * blend))}));
        g.fillRect(0, 0, w, h);
        if (blend >= 0.6) {
            drawViewTransition(g);
            return;
        }
        double fade = Math.max(0, 1 - blend * 1.7);
        double angleFade = clamp((el - 0.3) / 0.35, 0, 1);
        double zoomFade = 1 - 0.7 * clamp((dist - 24) / 2, 0, 1);
        Composite old = g.getComposite();
        List<double[]> labels = fade < 0.02 ? new ArrayList<>() : seatLabels(true);
        for (double[] label : labels) {
                int r = (int) label[0], c = (int) label[1];
                boolean sel = selection.contains(new Booking.Seat(r, c)), hov = r == hoverR && c == hoverC;
                double labelFade = angleFade * zoomFade;
                g.setComposite(AlphaComposite.SrcOver.derive((float) (fade * labelFade)));
                double sx = label[3], sy = label[4];
                double scale = label[7];
                double wd = label[5] * scale, ht = wd * 0.62;
                g.setColor(sel ? new Color(255, 200, 40) : repo.at(r, c) != null ? new Color(205, 55, 62) : new Color(44, 170, 112));
                g.fill(new RoundRectangle2D.Double(sx - wd / 2, sy - ht / 2, wd, ht, 8, 8));
                g.setStroke(new BasicStroke(hov ? 2.5f : 1f)); g.setColor(hov ? Color.WHITE : new Color(255, 255, 255, 80));
                g.draw(new RoundRectangle2D.Double(sx - wd / 2, sy - ht / 2, wd, ht, 8, 8));
                g.setColor(sel ? Color.BLACK : Color.WHITE);
                int labelSize = (int) clamp(ht * 0.68, 9, 14);
                g.setFont(new Font("SansSerif", Font.BOLD, labelSize).deriveFont((float) (labelSize * scale)));
                String s = Booking.label(r, c);
                g.drawString(s, (float) (sx - g.getFontMetrics().stringWidth(s) / 2.0), (float) (sy + g.getFontMetrics().getAscent() / 2.6));
                boolean marker = sel && r == selR && c == selC;
                if (marker) drawSelectedMarker(g, sx, sy, ht);
                if (hov && !sel) drawHoverPrice3D(g, sx, sy - ht / 2, wd, ht, r, c, (float) (fade * labelFade));
        }
        g.setComposite(AlphaComposite.SrcOver.derive((float) fade));
        drawInfoCard(g);
        drawHelpTips(g);
        g.setComposite(old);
        drawViewTransition(g);
    }

    void drawHoverPrice(Graphics2D g, double seatX, double seatY, double seatW, double seatH, int r, int c) {
        double p = clamp((System.nanoTime() - hoverStarted) / 180_000_000.0, 0, 1);
        double eased = p * p * (3 - 2 * p);
        double scale = 0.86 + 0.14 * eased;
        String text = Booking.label(r, c) + "  " + Booking.money(Booking.seatPrice(r, c));
        g.setFont(new Font("SansSerif", Font.BOLD, 10));
        FontMetrics fm = g.getFontMetrics();
        int width = fm.stringWidth(text) + 18, height = 30;
        int x = (int) clamp(seatX - width * scale / 2, 8, getWidth() - width * scale - 8);
        int y = r == 0
                ? (int) (seatY + seatH + 8)
                : (int) (seatY - height - 10);
        if (y < 178) y = (int) (seatY + seatH + 8);
        if (y + height > getHeight() - 8) y = (int) (seatY - height - 10);
        x = (int) clamp(x, 8, getWidth() - width - 8);
        y = (int) clamp(y, 178, getHeight() - height - 8);

        Graphics2D bubble = (Graphics2D) g.create();
        bubble.setComposite(AlphaComposite.SrcOver.derive((float) eased));
        bubble.translate(x + width / 2.0, y + height / 2.0);
        bubble.scale(scale, scale);
        bubble.translate(-width / 2.0, -height / 2.0);
        bubble.setColor(new Color(5, 11, 23, 238));
        bubble.fillRoundRect(0, 0, width, height, 10, 10);
        bubble.setColor(new Color(246, 184, 55));
        bubble.fillRoundRect(0, 0, 4, height, 4, 4);
        bubble.setColor(new Color(255, 220, 135));
        bubble.drawString(text, 10, (height + fm.getAscent() - fm.getDescent()) / 2);
        bubble.dispose();
    }

    void drawHoverPrice3D(Graphics2D g, double sx, double sy, double wd, double ht, int r, int c, float opacity) {
        double p = clamp((System.nanoTime() - hoverStarted) / 180_000_000.0, 0, 1);
        double eased = p * p * (3 - 2 * p);
        String text = Booking.label(r, c) + "  " + Booking.money(Booking.seatPrice(r, c));
        g.setFont(new Font("SansSerif", Font.BOLD, 10));
        FontMetrics fm = g.getFontMetrics();
        int width = fm.stringWidth(text) + 16, height = 28;
        int x = (int) clamp(sx - width / 2.0, 8, getWidth() - width - 8);
        int y = (int) (sy - height - 8);
        if (y < 178) y = (int) (sy + ht + 8);

        Graphics2D bubble = (Graphics2D) g.create();
        bubble.setComposite(AlphaComposite.SrcOver.derive(opacity * (float) (0.25f + 0.75f * eased)));
        bubble.setColor(new Color(5, 11, 23, 238));
        bubble.fillRoundRect(x, y, width, height, 10, 10);
        bubble.setColor(new Color(246, 184, 55));
        bubble.drawRoundRect(x, y, width - 1, height - 1, 10, 10);
        bubble.setColor(new Color(255, 220, 135));
        bubble.drawString(text, x + (width - fm.stringWidth(text)) / 2, y + (height + fm.getAscent() - fm.getDescent()) / 2);
        bubble.dispose();
    }

    void drawSelectedMarker(Graphics2D g, double sx, double sy, double ht) {
        Font old = g.getFont();
        g.setFont(new Font("SansSerif", Font.BOLD, 9));
        FontMetrics fm = g.getFontMetrics();
        String text = "SELECTED";
        int width = fm.stringWidth(text) + 10, height = fm.getHeight();
        int x = (int) Math.round(sx - width / 2.0);
        int y = (int) Math.round(sy - ht / 2 - height - 4);
        g.setColor(new Color(246, 184, 55));
        g.fillRoundRect(x, y, width, height, 7, 7);
        g.setColor(new Color(33, 27, 15));
        g.drawString(text, x + 5, y + fm.getAscent());
        int tipY = (int) Math.round(sy - ht / 2 - 1);
        Polygon arrow = new Polygon(
                new int[]{(int) sx - 4, (int) sx + 4, (int) sx},
                new int[]{y + height - 1, y + height - 1, tipY},
                3);
        g.setColor(new Color(246, 184, 55));
        g.fillPolygon(arrow);
        g.setFont(old);
    }
}
