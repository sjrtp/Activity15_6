import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

final class MySqlBookingRepository extends MemoryBookingRepository {
    void loadAll() throws SQLException {
        Map<Integer, BookingData> data = new LinkedHashMap<>();
        String sql = """
                SELECT b.id, b.showing_id, b.ticket_type, b.seat_price, b.amount_paid,
                       b.booking_status, b.cancelled_at, b.cancelled_seats,
                       s.seat_row, s.seat_col
                FROM ticket_bookings b
                LEFT JOIN booking_seats s ON s.booking_id = b.id
                ORDER BY b.id, s.seat_row, s.seat_col
                """;
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                int id = result.getInt("id");
                BookingData booking = data.get(id);
                if (booking == null) {
                    booking = new BookingData(id, result.getLong("showing_id"),
                            result.getString("ticket_type"), result.getDouble("seat_price"),
                            result.getDouble("amount_paid"), result.getString("booking_status"),
                            result.getTimestamp("cancelled_at") == null ? null
                                    : result.getTimestamp("cancelled_at").toLocalDateTime(),
                            result.getString("cancelled_seats"));
                    data.put(id, booking);
                }
                int row = result.getInt("seat_row");
                if (!result.wasNull()) booking.seats.add(new Booking.Seat(row, result.getInt("seat_col")));
            }
        }

        Map<Integer, List<Booking.Payment>> payments = new LinkedHashMap<>();
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT booking_id, event_type, amount, created_at FROM booking_payment_events ORDER BY id");
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                payments.computeIfAbsent(result.getInt("booking_id"), key -> new ArrayList<>())
                        .add(new Booking.Payment(result.getString("event_type"), result.getDouble("amount"),
                                result.getTimestamp("created_at").toLocalDateTime()));
            }
        }

        List<Booking> bookings = new ArrayList<>();
        for (BookingData saved : data.values()) {
            if (saved.seats.isEmpty()) throw new SQLException("A saved booking has no seats.");
            Booking booking = new Booking(saved.showingId, saved.seats, Ticket.of(saved.ticketType),
                    saved.paid, saved.price);
            booking.id = saved.id;
            booking.cancelled = saved.cancelled;
            booking.cancelledAt = saved.cancelledAt;
            List<Booking.Payment> history = payments.get(saved.id);
            if (history == null || history.isEmpty()) {
                double legacyChange = booking.change();
                if (booking.paid > 0) booking.recordPayment("CASH RECEIVED", booking.paid);
                if (legacyChange >= 0.005) booking.recordPayment("CHANGE GIVEN", legacyChange);
            } else {
                booking.paymentHistory.addAll(history);
            }
            bookings.add(booking);
        }
        replaceAll(bookings);
    }

    @Override
    public void add(Booking booking) {
        requireShowing(booking);
        String sql = "INSERT INTO ticket_bookings (showing_id, ticket_type, seat_price, amount_paid) VALUES (?, ?, ?, ?)";
        try (Connection connection = MySqlDatabase.connect()) {
            connection.setAutoCommit(false);
            try {
                requireActiveShowing(connection, booking.showingId);
                try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    statement.setLong(1, booking.showingId);
                    statement.setString(2, booking.ticket.name());
                    statement.setDouble(3, booking.price());
                    statement.setDouble(4, booking.paid);
                    statement.executeUpdate();
                    try (ResultSet keys = statement.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("The database did not return a booking ID.");
                        booking.id = keys.getInt(1);
                    }
                    insertSeats(connection, booking);
                    insertPayments(connection, booking);
                    connection.commit();
                }
            } catch (SQLException e) {
                rollback(connection, e);
                throw e;
            }
        } catch (SQLException e) {
            throw bookingError(e);
        }
        super.add(booking);
    }

    @Override
    public void save(Booking booking) {
        requireShowing(booking);
        String sql = "UPDATE ticket_bookings SET showing_id = ?, ticket_type = ?, seat_price = ?, amount_paid = ? WHERE id = ?";
        try (Connection connection = MySqlDatabase.connect()) {
            connection.setAutoCommit(false);
            try {
                requireActiveShowing(connection, booking.showingId);
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    statement.setLong(1, booking.showingId);
                    statement.setString(2, booking.ticket.name());
                    statement.setDouble(3, booking.price());
                    statement.setDouble(4, booking.paid);
                    statement.setInt(5, booking.id);
                    if (statement.executeUpdate() == 0) throw new SQLException("The booking no longer exists.");
                    try (PreparedStatement delete = connection.prepareStatement(
                            "DELETE FROM booking_seats WHERE booking_id = ?")) {
                        delete.setInt(1, booking.id);
                        delete.executeUpdate();
                    }
                    insertSeats(connection, booking);
                    try (PreparedStatement delete = connection.prepareStatement(
                            "DELETE FROM booking_payment_events WHERE booking_id = ?")) {
                        delete.setInt(1, booking.id);
                        delete.executeUpdate();
                    }
                    insertPayments(connection, booking);
                    connection.commit();
                }
            } catch (SQLException e) {
                rollback(connection, e);
                throw e;
            }
        } catch (SQLException e) {
            throw bookingError(e);
        }
        super.save(booking);
    }

    @Override
    public void remove(int id) {
        try (Connection connection = MySqlDatabase.connect()) {
            connection.setAutoCommit(false);
            String select = "SELECT ticket_type, seat_price, booking_status FROM ticket_bookings WHERE id = ?";
            String status;
            double refund;
            try (PreparedStatement statement = connection.prepareStatement(select)) {
                statement.setInt(1, id);
                try (ResultSet result = statement.executeQuery()) {
                    if (!result.next()) throw new SQLException("The booking no longer exists.");
                    status = result.getString("booking_status");
                    refund = Ticket.of(result.getString("ticket_type"))
                            .total(result.getDouble("seat_price"));
                }
            }
            if ("CANCELLED".equals(status)) {
                connection.commit();
                super.remove(id);
                return;
            }
            String labels = cancelledSeatLabels(connection, id);
            try (PreparedStatement update = connection.prepareStatement(
                    "UPDATE ticket_bookings SET booking_status = 'CANCELLED', cancelled_at = ?, "
                            + "cancelled_seats = ? WHERE id = ?")) {
                update.setTimestamp(1, Timestamp.valueOf(java.time.LocalDateTime.now()));
                update.setString(2, labels);
                update.setInt(3, id);
                update.executeUpdate();
            }
            try (PreparedStatement delete = connection.prepareStatement(
                    "DELETE FROM booking_seats WHERE booking_id = ?")) {
                delete.setInt(1, id);
                delete.executeUpdate();
            }
            try (PreparedStatement payment = connection.prepareStatement(
                    "INSERT INTO booking_payment_events "
                            + "(booking_id, event_type, amount, created_at) "
                            + "VALUES (?, 'CANCELLATION REFUND', ?, ?)")) {
                payment.setInt(1, id);
                payment.setDouble(2, refund);
                payment.setTimestamp(3, Timestamp.valueOf(java.time.LocalDateTime.now()));
                payment.executeUpdate();
            }
            connection.commit();
        } catch (SQLException e) {
            throw bookingError(e);
        }
        super.remove(id);
    }

    private String cancelledSeatLabels(Connection connection, int id) throws SQLException {
        StringJoiner labels = new StringJoiner(", ");
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT seat_row, seat_col FROM booking_seats WHERE booking_id = ? "
                        + "ORDER BY seat_row, seat_col")) {
            statement.setInt(1, id);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    labels.add(Booking.label(result.getInt("seat_row"), result.getInt("seat_col")));
                }
            }
        }
        return labels.toString();
    }

    private void insertSeats(Connection connection, Booking booking) throws SQLException {
        String sql = "INSERT INTO booking_seats (booking_id, showing_id, seat_row, seat_col) VALUES (?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (Booking.Seat seat : booking.seats) {
                statement.setInt(1, booking.id);
                statement.setLong(2, booking.showingId);
                statement.setInt(3, seat.row());
                statement.setInt(4, seat.col());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private void insertPayments(Connection connection, Booking booking) throws SQLException {
        String sql = "INSERT INTO booking_payment_events (booking_id, event_type, amount, created_at) VALUES (?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (Booking.Payment payment : booking.paymentHistory) {
                statement.setInt(1, booking.id);
                statement.setString(2, payment.type());
                statement.setDouble(3, payment.amount());
                statement.setTimestamp(4, Timestamp.valueOf(payment.time()));
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private void requireShowing(Booking booking) {
        if (booking.showingId <= 0) throw new IllegalArgumentException("Select a movie showing before booking seats.");
        if (booking.seats.isEmpty()) throw new IllegalArgumentException("A booking must include at least one seat.");
    }

    private void requireActiveShowing(Connection connection, long showingId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT archived FROM movie_showings WHERE id = ? FOR UPDATE")) {
            statement.setLong(1, showingId);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next() || result.getBoolean("archived")) {
                    throw new SQLException("This movie showing is no longer available for booking.");
                }
            }
        }
    }

    private RuntimeException bookingError(SQLException error) {
        if (error.getErrorCode() == 1062) {
            return new IllegalStateException("A seat is already booked for this movie showing.", error);
        }
        return new IllegalStateException("Could not save the booking: " + error.getMessage(), error);
    }

    private void rollback(Connection connection, SQLException cause) {
        try {
            connection.rollback();
        } catch (SQLException rollbackError) {
            cause.addSuppressed(rollbackError);
        }
    }

    private static final class BookingData {
        final int id;
        final long showingId;
        final String ticketType;
        final double price;
        final double paid;
        final boolean cancelled;
        final java.time.LocalDateTime cancelledAt;
        final List<Booking.Seat> seats = new ArrayList<>();

        BookingData(int id, long showingId, String ticketType, double price, double paid) {
            this(id, showingId, ticketType, price, paid, "ACTIVE", null, null);
        }

        BookingData(int id, long showingId, String ticketType, double price, double paid,
                    String status, java.time.LocalDateTime cancelledAt, String cancelledSeats) {
            this.id = id;
            this.showingId = showingId;
            this.ticketType = ticketType;
            this.price = price;
            this.paid = paid;
            this.cancelled = "CANCELLED".equals(status);
            this.cancelledAt = cancelledAt;
            if (this.cancelled && cancelledSeats != null && !cancelledSeats.isBlank()) {
                for (String label : cancelledSeats.split(",")) {
                    String seatLabel = label.trim();
                    if (seatLabel.length() < 2) continue;
                    int row = seatLabel.charAt(0) - 'A';
                    int col;
                    try {
                        col = Integer.parseInt(seatLabel.substring(1)) - 1;
                    } catch (NumberFormatException e) {
                        continue;
                    }
                    if (row >= 0 && row < Cinema3D.ROWS
                            && col >= 0 && col < Cinema3D.COLS) {
                        this.seats.add(new Booking.Seat(row, col));
                    }
                }
            }
        }
    }
}
