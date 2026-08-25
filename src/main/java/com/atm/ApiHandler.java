package com.atm;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ApiHandler implements HttpHandler {

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();

        // Add CORS headers for testing
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");

        if (method.equalsIgnoreCase("OPTIONS")) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }

        if (!method.equalsIgnoreCase("POST")) {
            sendResponse(exchange, 405, "{\"status\":\"error\",\"message\":\"Method Not Allowed\"}");
            return;
        }

        String body = readRequestBody(exchange);
        String responseJson = "{\"status\":\"error\",\"message\":\"Endpoint not found\"}";
        int responseCode = 404;

        try {
            if (path.equals("/api/card/insert")) {
                String card = getJsonString(body, "cardNumber");
                responseJson = handleCardInsert(card);
                responseCode = 200;
            } else if (path.equals("/api/card/verify-pin")) {
                String card = getJsonString(body, "cardNumber");
                String pin = getJsonString(body, "pin");
                responseJson = handleVerifyPin(card, pin);
                responseCode = 200;
            } else if (path.equals("/api/account/balance")) {
                String card = getJsonString(body, "cardNumber");
                responseJson = handleGetBalance(card);
                responseCode = 200;
            } else if (path.equals("/api/account/withdraw")) {
                String card = getJsonString(body, "cardNumber");
                Double amount = getJsonDouble(body, "amount");
                responseJson = handleWithdraw(card, amount);
                responseCode = 200;
            } else if (path.equals("/api/account/deposit")) {
                String card = getJsonString(body, "cardNumber");
                Double amount = getJsonDouble(body, "amount");
                responseJson = handleDeposit(card, amount);
                responseCode = 200;
            } else if (path.equals("/api/account/change-pin")) {
                String card = getJsonString(body, "cardNumber");
                String oldPin = getJsonString(body, "oldPin");
                String newPin = getJsonString(body, "newPin");
                responseJson = handleChangePin(card, oldPin, newPin);
                responseCode = 200;
            } else if (path.equals("/api/account/transactions")) {
                String card = getJsonString(body, "cardNumber");
                responseJson = handleGetTransactions(card);
                responseCode = 200;
            } else if (path.equals("/api/card/eject")) {
                responseJson = "{\"status\":\"success\",\"message\":\"Card ejected\"}";
                responseCode = 200;
            }
        } catch (Exception e) {
            e.printStackTrace();
            responseJson = "{\"status\":\"error\",\"message\":\"Internal Server Error: " + escapeJson(e.getMessage()) + "\"}";
            responseCode = 500;
        }

        sendResponse(exchange, responseCode, responseJson);
    }

    private String handleCardInsert(String card) throws Exception {
        if (card == null || card.length() != 16) {
            return "{\"status\":\"error\",\"message\":\"Invalid card layout. Must be 16 digits.\"}";
        }

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT account_holder, status, attempts FROM accounts WHERE card_number = ?")) {
            ps.setString(1, card);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String holder = rs.getString("account_holder");
                    String status = rs.getString("status");
                    int attempts = rs.getInt("attempts");

                    if (status.equalsIgnoreCase("BLOCKED")) {
                        return "{\"status\":\"blocked\",\"message\":\"This card is blocked due to security reasons. Please contact client support.\"}";
                    }

                    int attemptsLeft = 3 - attempts;
                    if (attemptsLeft <= 0) {
                        return "{\"status\":\"blocked\",\"message\":\"This card is blocked. Pin attempts exceeded.\"}";
                    }

                    return "{\"status\":\"success\",\"holder\":\"" + escapeJson(holder) + "\",\"attemptsLeft\":" + attemptsLeft + "}";
                } else {
                    return "{\"status\":\"error\",\"message\":\"Card not recognized by our system.\"}";
                }
            }
        }
    }

    private String handleVerifyPin(String card, String pin) throws Exception {
        if (card == null || pin == null || pin.length() != 4) {
            return "{\"status\":\"error\",\"message\":\"Invalid request params.\"}";
        }

        try (Connection conn = DatabaseManager.getConnection()) {
            // First check card details
            String checkSql = "SELECT pin, status, attempts, account_holder FROM accounts WHERE card_number = ?";
            try (PreparedStatement ps = conn.prepareStatement(checkSql)) {
                ps.setString(1, card);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        return "{\"status\":\"error\",\"message\":\"Card not found.\"}";
                    }

                    String dbPin = rs.getString("pin");
                    String status = rs.getString("status");
                    int attempts = rs.getInt("attempts");
                    String holder = rs.getString("account_holder");

                    if (status.equalsIgnoreCase("BLOCKED")) {
                        return "{\"status\":\"blocked\",\"message\":\"This card is blocked.\"}";
                    }

                    if (dbPin.equals(pin)) {
                        // Reset failed attempts
                        try (PreparedStatement resetPs = conn.prepareStatement("UPDATE accounts SET attempts = 0 WHERE card_number = ?")) {
                            resetPs.setString(1, card);
                            resetPs.executeUpdate();
                        }
                        return "{\"status\":\"success\",\"message\":\"PIN verified\",\"holder\":\"" + escapeJson(holder) + "\"}";
                    } else {
                        // Increment failed attempts
                        int newAttempts = attempts + 1;
                        if (newAttempts >= 3) {
                            try (PreparedStatement blockPs = conn.prepareStatement("UPDATE accounts SET status = 'BLOCKED', attempts = ? WHERE card_number = ?")) {
                                blockPs.setInt(1, newAttempts);
                                blockPs.setString(2, card);
                                blockPs.executeUpdate();
                            }
                            return "{\"status\":\"blocked\",\"message\":\"Incorrect PIN. Too many attempts. Card is now BLOCKED.\"}";
                        } else {
                            try (PreparedStatement updatePs = conn.prepareStatement("UPDATE accounts SET attempts = ? WHERE card_number = ?")) {
                                updatePs.setInt(1, newAttempts);
                                updatePs.setString(2, card);
                                updatePs.executeUpdate();
                            }
                            int remaining = 3 - newAttempts;
                            return "{\"status\":\"failed\",\"message\":\"Incorrect PIN. " + remaining + " attempts remaining.\",\"attemptsLeft\":" + remaining + "}";
                        }
                    }
                }
            }
        }
    }

    private String handleGetBalance(String card) throws Exception {
        if (card == null) {
            return "{\"status\":\"error\",\"message\":\"Card number missing.\"}";
        }

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT balance, account_holder FROM accounts WHERE card_number = ?")) {
            ps.setString(1, card);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    double balance = rs.getDouble("balance");
                    String holder = rs.getString("account_holder");
                    return "{\"status\":\"success\",\"balance\":" + balance + ",\"holder\":\"" + escapeJson(holder) + "\"}";
                }
                return "{\"status\":\"error\",\"message\":\"Account details not found.\"}";
            }
        }
    }

    private String handleWithdraw(String card, Double amount) throws Exception {
        if (card == null || amount == null || amount <= 0) {
            return "{\"status\":\"error\",\"message\":\"Invalid withdrawal amount.\"}";
        }

        if (amount % 10 != 0) {
            return "{\"status\":\"error\",\"message\":\"Withdrawal amount must be in multiples of $10.\"}";
        }

        try (Connection conn = DatabaseManager.getConnection()) {
            conn.setAutoCommit(false); // Begin transaction
            try {
                double currentBalance = 0;
                String holder = "";
                try (PreparedStatement ps = conn.prepareStatement("SELECT balance, account_holder, status FROM accounts WHERE card_number = ? FOR UPDATE")) {
                    ps.setString(1, card);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            conn.rollback();
                            return "{\"status\":\"error\",\"message\":\"Account details not found.\"}";
                        }
                        
                        if (rs.getString("status").equalsIgnoreCase("BLOCKED")) {
                            conn.rollback();
                            return "{\"status\":\"blocked\",\"message\":\"Account is blocked.\"}";
                        }
                        
                        currentBalance = rs.getDouble("balance");
                        holder = rs.getString("account_holder");
                    }
                }

                if (currentBalance < amount) {
                    conn.rollback();
                    return "{\"status\":\"error\",\"message\":\"Insufficient funds. Current balance: $" + String.format("%.2f", currentBalance) + "\"}";
                }

                double newBalance = currentBalance - amount;
                
                // Update Balance
                try (PreparedStatement psUpdate = conn.prepareStatement("UPDATE accounts SET balance = ? WHERE card_number = ?")) {
                    psUpdate.setDouble(1, newBalance);
                    psUpdate.setString(2, card);
                    psUpdate.executeUpdate();
                }

                // Add Transaction Log
                try (PreparedStatement psTrans = conn.prepareStatement("INSERT INTO transactions (card_number, transaction_type, amount, description) VALUES (?, 'WITHDRAWAL', ?, ?)")) {
                    psTrans.setString(1, card);
                    psTrans.setDouble(2, amount);
                    psTrans.setString(3, "Cash Withdrawal of $" + String.format("%.2f", amount));
                    psTrans.executeUpdate();
                }

                conn.commit();
                return "{\"status\":\"success\",\"newBalance\":" + newBalance + ",\"dispensedAmount\":" + amount + ",\"holder\":\"" + escapeJson(holder) + "\"}";

            } catch (Exception ex) {
                conn.rollback();
                throw ex;
            }
        }
    }

    private String handleDeposit(String card, Double amount) throws Exception {
        if (card == null || amount == null || amount <= 0) {
            return "{\"status\":\"error\",\"message\":\"Invalid deposit amount.\"}";
        }

        try (Connection conn = DatabaseManager.getConnection()) {
            conn.setAutoCommit(false);
            try {
                double currentBalance = 0;
                String holder = "";
                try (PreparedStatement ps = conn.prepareStatement("SELECT balance, account_holder, status FROM accounts WHERE card_number = ? FOR UPDATE")) {
                    ps.setString(1, card);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            conn.rollback();
                            return "{\"status\":\"error\",\"message\":\"Account details not found.\"}";
                        }
                        if (rs.getString("status").equalsIgnoreCase("BLOCKED")) {
                            conn.rollback();
                            return "{\"status\":\"blocked\",\"message\":\"Account is blocked.\"}";
                        }
                        currentBalance = rs.getDouble("balance");
                        holder = rs.getString("account_holder");
                    }
                }

                double newBalance = currentBalance + amount;

                // Update Balance
                try (PreparedStatement psUpdate = conn.prepareStatement("UPDATE accounts SET balance = ? WHERE card_number = ?")) {
                    psUpdate.setDouble(1, newBalance);
                    psUpdate.setString(2, card);
                    psUpdate.executeUpdate();
                }

                // Add Transaction Log
                try (PreparedStatement psTrans = conn.prepareStatement("INSERT INTO transactions (card_number, transaction_type, amount, description) VALUES (?, 'DEPOSIT', ?, ?)")) {
                    psTrans.setString(1, card);
                    psTrans.setDouble(2, amount);
                    psTrans.setString(3, "Cash Deposit of $" + String.format("%.2f", amount));
                    psTrans.executeUpdate();
                }

                conn.commit();
                return "{\"status\":\"success\",\"newBalance\":" + newBalance + ",\"depositedAmount\":" + amount + ",\"holder\":\"" + escapeJson(holder) + "\"}";

            } catch (Exception ex) {
                conn.rollback();
                throw ex;
            }
        }
    }

    private String handleChangePin(String card, String oldPin, String newPin) throws Exception {
        if (card == null || oldPin == null || newPin == null || newPin.length() != 4) {
            return "{\"status\":\"error\",\"message\":\"Invalid input data. PIN must be 4 digits.\"}";
        }

        try (Connection conn = DatabaseManager.getConnection()) {
            conn.setAutoCommit(false);
            try {
                String dbPin = "";
                try (PreparedStatement ps = conn.prepareStatement("SELECT pin, status FROM accounts WHERE card_number = ? FOR UPDATE")) {
                    ps.setString(1, card);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            conn.rollback();
                            return "{\"status\":\"error\",\"message\":\"Card not found.\"}";
                        }
                        if (rs.getString("status").equalsIgnoreCase("BLOCKED")) {
                            conn.rollback();
                            return "{\"status\":\"blocked\",\"message\":\"Account is blocked.\"}";
                        }
                        dbPin = rs.getString("pin");
                    }
                }

                if (!dbPin.equals(oldPin)) {
                    conn.rollback();
                    return "{\"status\":\"error\",\"message\":\"Incorrect old PIN verification failed.\"}";
                }

                // Update PIN
                try (PreparedStatement psUpdate = conn.prepareStatement("UPDATE accounts SET pin = ? WHERE card_number = ?")) {
                    psUpdate.setString(1, newPin);
                    psUpdate.setString(2, card);
                    psUpdate.executeUpdate();
                }

                // Add Transaction Log
                try (PreparedStatement psTrans = conn.prepareStatement("INSERT INTO transactions (card_number, transaction_type, amount, description) VALUES (?, 'PIN_CHANGE', 0, ?)")) {
                    psTrans.setString(1, card);
                    psTrans.setDouble(2, 0);
                    psTrans.setString(3, "PIN updated successfully.");
                    psTrans.executeUpdate();
                }

                conn.commit();
                return "{\"status\":\"success\",\"message\":\"PIN has been changed successfully. Please log in again using new PIN.\"}";

            } catch (Exception ex) {
                conn.rollback();
                throw ex;
            }
        }
    }

    private String handleGetTransactions(String card) throws Exception {
        if (card == null) {
            return "{\"status\":\"error\",\"message\":\"Card details missing.\"}";
        }

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT transaction_type, amount, timestamp, description FROM transactions WHERE card_number = ? ORDER BY timestamp DESC LIMIT 5")) {
            ps.setString(1, card);
            try (ResultSet rs = ps.executeQuery()) {
                StringBuilder sb = new StringBuilder();
                sb.append("{\"status\":\"success\",\"transactions\":[");
                boolean first = true;
                while (rs.next()) {
                    if (!first) {
                        sb.append(",");
                    }
                    first = false;
                    String type = rs.getString("transaction_type");
                    double amount = rs.getDouble("amount");
                    Timestamp ts = rs.getTimestamp("timestamp");
                    String desc = rs.getString("description");

                    sb.append("{")
                      .append("\"type\":\"").append(type).append("\",")
                      .append("\"amount\":").append(amount).append(",")
                      .append("\"timestamp\":\"").append(ts.toString()).append("\",")
                      .append("\"description\":\"").append(escapeJson(desc)).append("\"")
                      .append("}");
                }
                sb.append("]}");
                return sb.toString();
            }
        }
    }

    private void sendResponse(HttpExchange exchange, int statusCode, String responseJson) throws IOException {
        byte[] bytes = responseJson.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private String readRequestBody(HttpExchange exchange) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(exchange.getRequestBody(), StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line);
            }
            return sb.toString();
        }
    }

    private String getJsonString(String json, String key) {
        Pattern p = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"");
        Matcher m = p.matcher(json);
        if (m.find()) {
            return m.group(1);
        }
        return null;
    }

    private Double getJsonDouble(String json, String key) {
        Pattern p = Pattern.compile("\"" + key + "\"\\s*:\\s*([0-9.-]+)");
        Matcher m = p.matcher(json);
        if (m.find()) {
            try {
                return Double.parseDouble(m.group(1));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        // Match string version like "amount": "100"
        Pattern p2 = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([0-9.-]+)\"");
        Matcher m2 = p2.matcher(json);
        if (m2.find()) {
            try {
                return Double.parseDouble(m2.group(1));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    private String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\b", "\\b")
                .replace("\f", "\\f")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}
