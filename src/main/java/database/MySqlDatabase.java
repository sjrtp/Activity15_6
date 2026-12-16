import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

final class MySqlDatabase {
    static final String NAME = "cinema_reservation";

    private MySqlDatabase() {}

    static void initialize() throws SQLException {
        Settings settings = settings();
        try (Connection connection = settings.getConnection("");
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE IF NOT EXISTS `" + NAME
                    + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
        }
        try (Connection connection = settings.getConnection(NAME);
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS movie_showings ("
                    + "id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,"
                    + "movie_title VARCHAR(200) NOT NULL,"
                    + "description TEXT NULL,"
                    + "show_date DATE NOT NULL,"
                    + "show_time TIME NOT NULL,"
                    + "show_end_at DATETIME NULL,"
                    + "room_name VARCHAR(80) NOT NULL,"
                    + "cover_path VARCHAR(500) NULL,"
                    + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,"
                    + "INDEX idx_movie_showings_schedule (show_date, show_time)"
                    + ") CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            if (!hasEndTimeColumn(connection)) {
                statement.execute("ALTER TABLE movie_showings ADD COLUMN show_end_at DATETIME NULL AFTER show_time");
            }
            statement.executeUpdate("UPDATE movie_showings SET show_end_at = "
                    + "DATE_ADD(TIMESTAMP(show_date, show_time), INTERVAL 120 MINUTE) WHERE show_end_at IS NULL");
            addColumnIfMissing(connection, "movie_showings", "archived",
                    "BOOLEAN NOT NULL DEFAULT FALSE");
            statement.execute("CREATE TABLE IF NOT EXISTS admin_users ("
                    + "id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,"
                    + "username VARCHAR(64) NOT NULL UNIQUE,"
                    + "password_hash BINARY(32) NOT NULL,"
                    + "password_salt BINARY(16) NOT NULL,"
                    + "hash_iterations INT NOT NULL,"
                    + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP"
                    + ") CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            statement.execute("CREATE TABLE IF NOT EXISTS seat_prices ("
                    + "seat_code VARCHAR(5) NOT NULL PRIMARY KEY,"
                    + "price DECIMAL(10,2) NOT NULL"
                    + ") CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            statement.execute("CREATE TABLE IF NOT EXISTS ticket_bookings ("
                    + "id INT NOT NULL AUTO_INCREMENT PRIMARY KEY,"
                    + "showing_id BIGINT NOT NULL,"
                    + "ticket_type VARCHAR(32) NOT NULL,"
                    + "seat_price DECIMAL(10,2) NOT NULL,"
                    + "amount_paid DECIMAL(10,2) NOT NULL,"
                    + "booking_status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',"
                    + "cancelled_at DATETIME NULL,"
                    + "cancelled_seats TEXT NULL,"
                    + "created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,"
                    + "INDEX idx_ticket_bookings_showing (showing_id),"
                    + "CONSTRAINT fk_ticket_bookings_showing FOREIGN KEY (showing_id) "
                    + "REFERENCES movie_showings(id) ON DELETE RESTRICT"
                    + ") CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            ensureBookingArchiveColumns(connection);
            statement.execute("CREATE TABLE IF NOT EXISTS booking_seats ("
                    + "booking_id INT NOT NULL,"
                    + "showing_id BIGINT NOT NULL,"
                    + "seat_row TINYINT UNSIGNED NOT NULL,"
                    + "seat_col TINYINT UNSIGNED NOT NULL,"
                    + "PRIMARY KEY (booking_id, seat_row, seat_col),"
                    + "UNIQUE KEY uq_booking_showing_seat (showing_id, seat_row, seat_col),"
                    + "CONSTRAINT fk_booking_seats_booking FOREIGN KEY (booking_id) "
                    + "REFERENCES ticket_bookings(id) ON DELETE CASCADE,"
                    + "CONSTRAINT fk_booking_seats_showing FOREIGN KEY (showing_id) "
                    + "REFERENCES movie_showings(id) ON DELETE RESTRICT"
                    + ") CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            statement.execute("CREATE TABLE IF NOT EXISTS booking_payment_events ("
                    + "id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,"
                    + "booking_id INT NOT NULL,"
                    + "event_type VARCHAR(32) NOT NULL,"
                    + "amount DECIMAL(10,2) NOT NULL,"
                    + "created_at DATETIME NOT NULL,"
                    + "INDEX idx_booking_payment_events_booking (booking_id),"
                    + "CONSTRAINT fk_booking_payment_events_booking FOREIGN KEY (booking_id) "
                    + "REFERENCES ticket_bookings(id) ON DELETE CASCADE"
                    + ") CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            statement.execute("CREATE TABLE IF NOT EXISTS daily_cash_reconciliations ("
                    + "business_date DATE NOT NULL PRIMARY KEY,"
                    + "opening_float DECIMAL(10,2) NOT NULL,"
                    + "cash_expenses DECIMAL(10,2) NOT NULL,"
                    + "counted_closing_cash DECIMAL(10,2) NOT NULL,"
                    + "notes VARCHAR(500) NULL,"
                    + "updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP "
                    + "ON UPDATE CURRENT_TIMESTAMP"
                    + ") CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
        }
        SeatPriceRepository.addMissingDefaults();
        Booking.setSeatPrices(SeatPriceRepository.load());
        checkConnection(settings);
    }

    private static boolean hasEndTimeColumn(Connection connection) throws SQLException {
        String sql = "SELECT 1 FROM information_schema.columns "
                + "WHERE table_schema = ? AND table_name = 'movie_showings' AND column_name = 'show_end_at'";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, NAME);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private static void ensureBookingArchiveColumns(Connection connection) throws SQLException {
        addColumnIfMissing(connection, "ticket_bookings", "booking_status",
                "VARCHAR(16) NOT NULL DEFAULT 'ACTIVE'");
        addColumnIfMissing(connection, "ticket_bookings", "cancelled_at", "DATETIME NULL");
        addColumnIfMissing(connection, "ticket_bookings", "cancelled_seats", "TEXT NULL");
        ensureCancelledSeatsCapacity(connection);
    }

    private static void ensureCancelledSeatsCapacity(Connection connection) throws SQLException {
        String sql = "SELECT data_type FROM information_schema.columns "
                + "WHERE table_schema = ? AND table_name = 'ticket_bookings' "
                + "AND column_name = 'cancelled_seats'";
        String dataType;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, NAME);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) throw new SQLException("The cancelled_seats column was not created.");
                dataType = result.getString("data_type");
            }
        }
        if ("text".equalsIgnoreCase(dataType)
                || "mediumtext".equalsIgnoreCase(dataType)
                || "longtext".equalsIgnoreCase(dataType)) return;
        try (Statement statement = connection.createStatement()) {
            statement.execute("ALTER TABLE ticket_bookings "
                    + "MODIFY COLUMN cancelled_seats TEXT NULL");
        }
    }

    private static void addColumnIfMissing(Connection connection, String table, String column,
                                           String definition) throws SQLException {
        String sql = "SELECT 1 FROM information_schema.columns "
                + "WHERE table_schema = ? AND table_name = ? AND column_name = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, NAME);
            statement.setString(2, table);
            statement.setString(3, column);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) return;
            }
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
        }
    }

    static Connection connect() throws SQLException {
        return settings().getConnection(NAME);
    }

    static void checkConnection() throws SQLException {
        checkConnection(settings());
    }

    private static void checkConnection(Settings settings) throws SQLException {
        try (Connection connection = settings.getConnection(NAME);
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT 1")) {
            if (!result.next()) throw new SQLException("MySQL connection check returned no result.");
        }
    }

    private static Settings settings() {
        String host = setting("CINEMA_DB_HOST", "127.0.0.1");
        String portValue = setting("CINEMA_DB_PORT", "3306");
        int port;
        try {
            port = Integer.parseInt(portValue);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("CINEMA_DB_PORT must be a number.", e);
        }
        if (port < 1 || port > 65535) throw new IllegalArgumentException("CINEMA_DB_PORT must be from 1 to 65535.");

        return new Settings(host, port, setting("CINEMA_DB_USER", "root"),
                setting("CINEMA_DB_PASSWORD", ""));
    }

    private record Settings(String host, int port, String user, String password) {
        String url(String database) {
            return "jdbc:mysql://" + host + ":" + port + "/" + database
                    + "?connectTimeout=3000&socketTimeout=3000&useSSL=false&allowPublicKeyRetrieval=true";
        }

        Connection getConnection(String database) throws SQLException {
            return DriverManager.getConnection(url(database), user, password);
        }
    }

    private static String setting(String name, String fallback) {
        String value = System.getenv(name);
        return value == null ? fallback : value;
    }
}
