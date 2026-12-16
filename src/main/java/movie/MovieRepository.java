import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Date;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class MovieRepository {
    private static final String SQL = """
            SELECT id, movie_title, description, show_date, show_time, show_end_at, room_name, cover_path, archived
            FROM movie_showings
            WHERE archived = FALSE AND show_end_at > ?
            ORDER BY show_date, show_time, movie_title
            """;

    private MovieRepository() {}

    static List<MovieShowing> scheduled() throws SQLException {
        List<MovieShowing> movies = new ArrayList<>();
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement statement = connection.prepareStatement(SQL)) {
            statement.setTimestamp(1, Timestamp.valueOf(LocalDateTime.now()));
            try (ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                MovieShowing movie = new MovieShowing(
                        result.getLong("id"),
                        result.getString("movie_title"),
                        result.getString("description"),
                        result.getDate("show_date").toLocalDate(),
                        result.getTime("show_time").toLocalTime(),
                        result.getTimestamp("show_end_at").toLocalDateTime(),
                        result.getString("room_name"),
                        result.getString("cover_path"),
                        result.getBoolean("archived"));
                if (movie.isAvailableNow()) movies.add(movie);
            }
            }
        }
        return movies;
    }

    static List<MovieShowing> all() throws SQLException {
        List<MovieShowing> movies = new ArrayList<>();
        String sql = """
                SELECT id, movie_title, description, show_date, show_time, show_end_at, room_name, cover_path, archived
                FROM movie_showings
                ORDER BY show_date DESC, show_time, movie_title
                """;
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                movies.add(new MovieShowing(
                        result.getLong("id"),
                        result.getString("movie_title"),
                        result.getString("description"),
                        result.getDate("show_date").toLocalDate(),
                        result.getTime("show_time").toLocalTime(),
                        result.getTimestamp("show_end_at").toLocalDateTime(),
                        result.getString("room_name"),
                        result.getString("cover_path"),
                        result.getBoolean("archived")));
            }
        }
        return movies;
    }

    static Map<Long, Integer> bookedSeatCounts(List<MovieShowing> showings) throws SQLException {
        if (showings.isEmpty()) return Map.of();
        StringBuilder sql = new StringBuilder(
                "SELECT showing_id, COUNT(*) AS booked_seats FROM booking_seats WHERE showing_id IN (");
        for (int i = 0; i < showings.size(); i++) {
            if (i > 0) sql.append(", ");
            sql.append('?');
        }
        sql.append(") GROUP BY showing_id");

        Map<Long, Integer> counts = new LinkedHashMap<>();
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            for (int i = 0; i < showings.size(); i++) {
                statement.setLong(i + 1, showings.get(i).id());
            }
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    counts.put(result.getLong("showing_id"),
                            Math.toIntExact(result.getLong("booked_seats")));
                }
            }
        }
        return counts;
    }

    static String findConflict(String room, LocalDate date, LocalTime start,
                               LocalDateTime end) throws SQLException {
        return findConflict(room, date, start, end, List.of());
    }

    static String findConflict(String room, LocalDate date, LocalTime start,
                               LocalDateTime end, List<Long> excludedShowingIds) throws SQLException {
        StringBuilder sql = new StringBuilder("""
                SELECT movie_title, show_date, show_time, show_end_at
                FROM movie_showings
                WHERE room_name = ?
                  AND archived = FALSE
                  AND show_end_at > ?
                  AND TIMESTAMP(show_date, show_time) < ?
                """);
        if (!excludedShowingIds.isEmpty()) {
            sql.append(" AND id NOT IN (");
            for (int i = 0; i < excludedShowingIds.size(); i++) {
                if (i > 0) sql.append(", ");
                sql.append('?');
            }
            sql.append(')');
        }
        sql.append(" ORDER BY show_time LIMIT 1");
        LocalDateTime startAt = LocalDateTime.of(date, start);
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            statement.setString(1, room);
             statement.setTimestamp(2, Timestamp.valueOf(startAt));
             statement.setTimestamp(3, Timestamp.valueOf(end));
            for (int i = 0; i < excludedShowingIds.size(); i++) {
                 statement.setLong(4 + i, excludedShowingIds.get(i));
            }
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) return null;
                String title = result.getString("movie_title");
                java.time.LocalTime existingStart = result.getTime("show_time").toLocalTime();
                java.time.LocalDateTime existingEnd =
                        result.getTimestamp("show_end_at").toLocalDateTime();
                return title + "  |  " + java.time.format.DateTimeFormatter
                        .ofPattern("h:mm a").format(existingStart) + " - "
                        + java.time.format.DateTimeFormatter.ofPattern("h:mm a")
                        .format(existingEnd.toLocalTime());
            }
        }
    }

    static boolean hasActiveBookings(long id) throws SQLException {
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement check = connection.prepareStatement(
                     "SELECT 1 FROM ticket_bookings WHERE showing_id = ? "
                             + "AND booking_status <> 'CANCELLED' LIMIT 1")) {
            check.setLong(1, id);
            try (ResultSet result = check.executeQuery()) {
                return result.next();
            }
        }
    }

    static boolean hasBookingHistory(long id) throws SQLException {
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement check = connection.prepareStatement(
                     "SELECT 1 FROM ticket_bookings WHERE showing_id = ? LIMIT 1")) {
            check.setLong(1, id);
            try (ResultSet result = check.executeQuery()) {
                return result.next();
            }
        }
    }

    static void archive(long id) throws SQLException {
        try (Connection connection = MySqlDatabase.connect()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement lock = connection.prepareStatement(
                        "SELECT id FROM movie_showings WHERE id = ? FOR UPDATE")) {
                    lock.setLong(1, id);
                    try (ResultSet result = lock.executeQuery()) {
                        if (!result.next()) throw new SQLException("The movie schedule no longer exists.");
                    }
                }
                try (PreparedStatement check = connection.prepareStatement(
                        "SELECT 1 FROM ticket_bookings WHERE showing_id = ? "
                                + "AND booking_status <> 'CANCELLED' LIMIT 1")) {
                    check.setLong(1, id);
                    try (ResultSet result = check.executeQuery()) {
                        if (result.next()) {
                            throw new SQLException("A showing with active bookings cannot be archived.");
                        }
                    }
                }
                try (PreparedStatement statement = connection.prepareStatement(
                        "UPDATE movie_showings SET archived = TRUE WHERE id = ?")) {
                    statement.setLong(1, id);
                    statement.executeUpdate();
                }
                connection.commit();
            } catch (SQLException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            }
        }
    }

    static void deleteIfUnbooked(long id) throws SQLException {
        try (Connection connection = MySqlDatabase.connect()) {
            try (PreparedStatement check = connection.prepareStatement(
                    "SELECT 1 FROM ticket_bookings WHERE showing_id = ? LIMIT 1")) {
                check.setLong(1, id);
                try (ResultSet result = check.executeQuery()) {
                    if (result.next()) {
                        throw new SQLException("This showing has bookings and cannot be removed.");
                    }
                }
            }
            try (PreparedStatement delete = connection.prepareStatement(
                    "DELETE FROM movie_showings WHERE id = ?")) {
                delete.setLong(1, id);
                delete.executeUpdate();
            }
        }
    }

    static void save(MovieShowing movie) throws SQLException {
        String sql = movie.id() == 0
                ? "INSERT INTO movie_showings (movie_title, description, show_date, show_time, show_end_at, room_name, cover_path) VALUES (?, ?, ?, ?, ?, ?, ?)"
                : "UPDATE movie_showings SET movie_title = ?, description = ?, show_date = ?, show_time = ?, show_end_at = ?, room_name = ?, cover_path = ? WHERE id = ? AND archived = FALSE";
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, movie.title());
            statement.setString(2, movie.description());
            statement.setDate(3, Date.valueOf(movie.date()));
            statement.setTime(4, Time.valueOf(movie.time()));
            statement.setTimestamp(5, Timestamp.valueOf(movie.endAt()));
            statement.setString(6, movie.room());
            statement.setString(7, movie.coverPath());
            if (movie.id() != 0) statement.setLong(8, movie.id());
            if (statement.executeUpdate() == 0) throw new SQLException("The movie schedule no longer exists.");
        }
    }

    static void delete(long id) throws SQLException {
        if (isArchived(id)) throw new SQLException("Archived showings are kept for booking history.");
        if (hasActiveBookings(id)) {
            throw new SQLException("Cancel this showing's bookings before removing it.");
        }
        if (hasBookingHistory(id)) {
            archive(id);
            return;
        }
        try (Connection connection = MySqlDatabase.connect()) {
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM movie_showings WHERE id = ?")) {
                statement.setLong(1, id);
                if (statement.executeUpdate() == 0) throw new SQLException("The movie schedule no longer exists.");
            }
        } catch (SQLException e) {
            if (e.getErrorCode() == 1451) {
                throw new SQLException("This showing has booking history and cannot be deleted.", e);
            }
            throw e;
        }
    }

    private static boolean isArchived(long id) throws SQLException {
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT archived FROM movie_showings WHERE id = ?")) {
            statement.setLong(1, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() && result.getBoolean("archived");
            }
        }
    }
}
