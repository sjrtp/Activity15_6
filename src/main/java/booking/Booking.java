import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.StringJoiner;

// one booking can contain several tickets
class Booking extends Entity {
    private static volatile double[][] seatPrices = defaultSeatPrices();
    record Payment(String type, double amount, LocalDateTime time) {}

    record Seat(int row, int col) {
        String label() { return Booking.label(row, col); }
    }

    long showingId;
    int row, col;
    List<Seat> seats;
    Ticket ticket;
    double paid;
    boolean cancelled;
    LocalDateTime cancelledAt;
    private final double price;
    final List<Payment> paymentHistory = new ArrayList<>();

    Booking(long showingId, List<Seat> seats, Ticket ticket, double paid) {
        this(showingId, seats, ticket, paid, currentSeatPrice(seats));
    }

    Booking(long showingId, List<Seat> seats, Ticket ticket, double paid, double price) {
        this.showingId = showingId;
        this.seats = new ArrayList<>(seats);
        this.seats.sort(Comparator.comparingInt(Seat::row).thenComparingInt(Seat::col));
        this.row = this.seats.get(0).row();
        this.col = this.seats.get(0).col();
        this.ticket = ticket;
        this.paid = paid;
        this.price = price;
    }

    private static double currentSeatPrice(List<Seat> selected) {
        double total = 0;
        for (Seat seat : selected) total += seatPrice(seat.row(), seat.col());
        return total;
    }

    double price() { return price; }

    double discount() { return ticket.discount(price()); }
    double total() { return ticket.total(price()); }
    double change() { return paymentHistory.isEmpty() ? paid - total() : initialChange(); }
    double netPaid() {
        double total = 0;
        for (Payment payment : paymentHistory) {
            if (payment.type().equals("CASH RECEIVED") || payment.type().equals("ADDITIONAL PAYMENT")) {
                total += payment.amount();
            } else if (payment.type().equals("CHANGE GIVEN") || payment.type().equals("REFUND")
                    || payment.type().equals("CANCELLATION REFUND")) {
                total -= payment.amount();
            }
        }
        return total;
    }

    void recordPayment(String type, double amount) {
        if (!Double.isFinite(amount) || amount <= 0) throw new IllegalArgumentException("Payment amount must be positive.");
        double rounded = Math.round(amount * 100.0) / 100.0;
        if (rounded > 0) paymentHistory.add(new Payment(type, rounded, LocalDateTime.now()));
    }

    void recordAdjustment(double difference) {
        if (difference >= 0.005) recordPayment("ADDITIONAL PAYMENT", difference);
        else if (difference <= -0.005) recordPayment("REFUND", -difference);
    }

    Payment lastPayment() {
        for (int i = paymentHistory.size() - 1; i >= 0; i--) {
            Payment payment = paymentHistory.get(i);
            if (payment.type().equals("CASH RECEIVED") || payment.type().equals("ADDITIONAL PAYMENT")) return payment;
        }
        return null;
    }

    Payment lastAdjustment() {
        for (int i = paymentHistory.size() - 1; i >= 0; i--) {
            Payment payment = paymentHistory.get(i);
            if (payment.type().equals("ADDITIONAL PAYMENT") || payment.type().equals("REFUND")) return payment;
        }
        return null;
    }

    double initialChange() {
        double change = 0;
        for (Payment payment : paymentHistory) {
            if (payment.type().equals("CHANGE GIVEN")) change += payment.amount();
        }
        return change;
    }
    int ticketCount() { return seats.size(); }
    String reference() { return String.format("B-%06d", id); }
    String ticketSummary() { return ticket.name() + " x" + ticketCount(); }
    boolean hasSeat(int row, int col) { return seats.contains(new Seat(row, col)); }

    String seat() {
        StringJoiner labels = new StringJoiner(", ");
        for (Seat seat : seats) labels.add(seat.label());
        return labels.toString();
    }

    static double seatPrice(int row, int col) { return seatPrices[row][col]; }

    static void setSeatPrices(double[][] prices) {
        if (prices.length != Cinema3D.ROWS) throw new IllegalArgumentException("Invalid seat price row count.");
        double[][] copy = new double[Cinema3D.ROWS][Cinema3D.COLS];
        for (int row = 0; row < Cinema3D.ROWS; row++) {
            if (prices[row].length != Cinema3D.COLS) throw new IllegalArgumentException("Invalid seat price column count.");
            for (int col = 0; col < Cinema3D.COLS; col++) {
                double price = prices[row][col];
                if (!Double.isFinite(price) || price <= 0 || price > 100000) {
                    throw new IllegalArgumentException("Seat price must be greater than 0 and no more than 100,000.");
                }
                copy[row][col] = price;
            }
        }
        seatPrices = copy;
    }

    static double[][] defaultSeatPrices() {
        double[][] prices = new double[Cinema3D.ROWS][Cinema3D.COLS];
        for (int row = 0; row < Cinema3D.ROWS; row++) {
            double price = defaultRowPrice(row);
            for (int col = 0; col < Cinema3D.COLS; col++) prices[row][col] = price;
        }
        return prices;
    }

    static double defaultRowPrice(int row) { return row < 4 ? 150 : row < 8 ? 250 : 200; }

    static String label(int r, int c) { return (char) ('A' + r) + "" + (c + 1); }
    static String money(double v) { return String.format("\u20B1%,.2f", v); }
}
