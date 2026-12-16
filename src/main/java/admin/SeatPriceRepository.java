import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

final class SeatPriceRepository {
    private SeatPriceRepository() {}

    static void addMissingDefaults() throws SQLException {
        String sql = "INSERT IGNORE INTO seat_prices (seat_code, price) VALUES (?, ?)";
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int row = 0; row < Cinema3D.ROWS; row++) {
                for (int col = 0; col < Cinema3D.COLS; col++) {
                    statement.setString(1, Booking.label(row, col));
                    statement.setBigDecimal(2, BigDecimal.valueOf(Booking.defaultRowPrice(row)));
                    statement.addBatch();
                }
            }
            statement.executeBatch();
        }
    }

    static double[][] load() throws SQLException {
        double[][] prices = Booking.defaultSeatPrices();
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement statement = connection.prepareStatement("SELECT seat_code, price FROM seat_prices");
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                String code = result.getString("seat_code");
                int row = code.charAt(0) - 'A';
                int col = Integer.parseInt(code.substring(1)) - 1;
                if (row >= 0 && row < Cinema3D.ROWS && col >= 0 && col < Cinema3D.COLS) {
                    prices[row][col] = result.getBigDecimal("price").doubleValue();
                }
            }
        }
        return prices;
    }

    static void save(double[][] prices) throws SQLException {
        String sql = "UPDATE seat_prices SET price = ? WHERE seat_code = ?";
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            connection.setAutoCommit(false);
            for (int row = 0; row < Cinema3D.ROWS; row++) {
                for (int col = 0; col < Cinema3D.COLS; col++) {
                    statement.setBigDecimal(1, BigDecimal.valueOf(prices[row][col]));
                    statement.setString(2, Booking.label(row, col));
                    statement.addBatch();
                }
            }
            try {
                statement.executeBatch();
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
}
