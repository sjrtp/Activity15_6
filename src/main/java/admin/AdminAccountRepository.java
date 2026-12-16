import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;

final class AdminAccountRepository {
    private static final int ITERATIONS = 310_000;
    private static final int SALT_SIZE = 16;
    private static final int HASH_SIZE = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private AdminAccountRepository() {}

    static boolean hasAdmin() throws SQLException {
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM admin_users LIMIT 1");
             ResultSet result = statement.executeQuery()) {
            return result.next();
        }
    }

    static void create(String username, char[] password) throws SQLException, GeneralSecurityException {
        String cleanUsername = username.trim();
        if (cleanUsername.length() < 3 || cleanUsername.length() > 64) {
            throw new IllegalArgumentException("Username must be between 3 and 64 characters.");
        }
        if (password.length < 8) throw new IllegalArgumentException("Password must be at least 8 characters.");
        if (hasAdmin()) throw new SQLException("An admin account already exists.");

        byte[] salt = new byte[SALT_SIZE];
        RANDOM.nextBytes(salt);
        byte[] hash = hash(password, salt, ITERATIONS);
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO admin_users (username, password_hash, password_salt, hash_iterations) VALUES (?, ?, ?, ?)")) {
            statement.setString(1, cleanUsername);
            statement.setBytes(2, hash);
            statement.setBytes(3, salt);
            statement.setInt(4, ITERATIONS);
            statement.executeUpdate();
        } finally {
            Arrays.fill(hash, (byte) 0);
            Arrays.fill(salt, (byte) 0);
        }
    }

    static boolean authenticate(String username, char[] password) throws SQLException, GeneralSecurityException {
        String sql = "SELECT password_hash, password_salt, hash_iterations FROM admin_users WHERE username = ?";
        try (Connection connection = MySqlDatabase.connect();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, username.trim());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) return false;
                byte[] expected = result.getBytes("password_hash");
                byte[] salt = result.getBytes("password_salt");
                int iterations = result.getInt("hash_iterations");
                byte[] actual = hash(password, salt, iterations);
                try {
                    return MessageDigest.isEqual(expected, actual);
                } finally {
                    Arrays.fill(expected, (byte) 0);
                    Arrays.fill(salt, (byte) 0);
                    Arrays.fill(actual, (byte) 0);
                }
            }
        }
    }

    private static byte[] hash(char[] password, byte[] salt, int iterations) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, HASH_SIZE * 8);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }
}
