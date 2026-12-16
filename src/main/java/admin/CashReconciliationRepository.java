import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Optional;

record DailyCashReconciliation(LocalDate date, double openingFloat, double cashExpenses,
                               double countedClosingCash, String notes) {}

final class CashReconciliationRepository {
    Optional<DailyCashReconciliation> find(LocalDate date) throws SQLException {
        String sql = "SELECT opening_float, cash_expenses, counted_closing_cash, notes "
                + "FROM daily_cash_reconciliations WHERE business_date = ?";
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setDate(1, java.sql.Date.valueOf(date));
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) return Optional.empty();
                return Optional.of(new DailyCashReconciliation(date,
                        result.getDouble("opening_float"),
                        result.getDouble("cash_expenses"),
                        result.getDouble("counted_closing_cash"),
                        result.getString("notes")));
            }
        }
    }

    void save(DailyCashReconciliation reconciliation) throws SQLException {
        String sql = "INSERT INTO daily_cash_reconciliations "
                + "(business_date, opening_float, cash_expenses, counted_closing_cash, notes) "
                + "VALUES (?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE "
                + "opening_float = VALUES(opening_float), cash_expenses = VALUES(cash_expenses), "
                + "counted_closing_cash = VALUES(counted_closing_cash), notes = VALUES(notes)";
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setDate(1, java.sql.Date.valueOf(reconciliation.date()));
            statement.setDouble(2, reconciliation.openingFloat());
            statement.setDouble(3, reconciliation.cashExpenses());
            statement.setDouble(4, reconciliation.countedClosingCash());
            statement.setString(5, reconciliation.notes());
            statement.executeUpdate();
        }
    }
}
