package com.atm;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class DatabaseManager {
    private static final String DB_URL = "jdbc:h2:./database/atm_db;DB_CLOSE_DELAY=-1;AUTO_SERVER=TRUE";
    private static final String DB_USER = "sa";
    private static final String DB_PASSWORD = "";

    static {
        try {
            Class.forName("org.h2.Driver");
        } catch (ClassNotFoundException e) {
            System.err.println("H2 Driver not found in classpath!");
            e.printStackTrace();
        }
    }

    public static Connection getConnection() throws Exception {
        return DriverManager.getConnection(DB_URL, DB_USER, DB_PASSWORD);
    }

    public static void initializeDatabase() {
        try (Connection conn = getConnection(); Statement stmt = conn.createStatement()) {
            // Create Accounts Table
            stmt.execute("CREATE TABLE IF NOT EXISTS accounts (" +
                    "card_number VARCHAR(16) PRIMARY KEY, " +
                    "pin VARCHAR(4) NOT NULL, " +
                    "account_holder VARCHAR(100) NOT NULL, " +
                    "balance DECIMAL(15, 2) NOT NULL DEFAULT 0.00, " +
                    "status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE', " +
                    "attempts INT NOT NULL DEFAULT 0" +
                    ")");

            // Create Transactions Table
            stmt.execute("CREATE TABLE IF NOT EXISTS transactions (" +
                    "id INT AUTO_INCREMENT PRIMARY KEY, " +
                    "card_number VARCHAR(16) NOT NULL, " +
                    "transaction_type VARCHAR(20) NOT NULL, " +
                    "amount DECIMAL(15, 2) NOT NULL, " +
                    "timestamp TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, " +
                    "description VARCHAR(255), " +
                    "FOREIGN KEY (card_number) REFERENCES accounts(card_number) ON DELETE CASCADE" +
                    ")");

            System.out.println("H2 Tables created or checked successfully.");

            // Check if seeding is required
            ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM accounts");
            if (rs.next() && rs.getInt(1) == 0) {
                System.out.println("Seeding initial mock accounts database...");
                
                // Account 1: John Doe (Active, $5000)
                seedAccount(conn, "1234567890123456", "1234", "John Doe", 5000.00, "ACTIVE");
                // Account 2: Jane Smith (Active, $10000)
                seedAccount(conn, "9876543210987654", "4321", "Jane Smith", 10000.00, "ACTIVE");
                // Account 3: Alice Cooper (Active, $250.50)
                seedAccount(conn, "1111222233334444", "1111", "Alice Cooper", 250.50, "ACTIVE");
                // Account 4: Bob Marley (Blocked Demo, $15)
                seedAccount(conn, "5555666677778888", "8888", "Bob Marley", 15.00, "BLOCKED");

                System.out.println("Database seeding completed.");
            }
        } catch (Exception e) {
            System.err.println("Error initializing database: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private static void seedAccount(Connection conn, String card, String pin, String holder, double balance, String status) throws Exception {
        String sql = "INSERT INTO accounts (card_number, pin, account_holder, balance, status, attempts) VALUES (?, ?, ?, ?, ?, 0)";
        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, card);
            pstmt.setString(2, pin);
            pstmt.setString(3, holder);
            pstmt.setDouble(4, balance);
            pstmt.setString(5, status);
            pstmt.executeUpdate();
        }
        
        // Add a seeding transaction
        String transSql = "INSERT INTO transactions (card_number, transaction_type, amount, description) VALUES (?, 'DEPOSIT', ?, 'Initial Account Opening Deposit')";
        try (PreparedStatement pstmt = conn.prepareStatement(transSql)) {
            pstmt.setString(1, card);
            pstmt.setDouble(2, balance);
            pstmt.executeUpdate();
        }
    }
}
