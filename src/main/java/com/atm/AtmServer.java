package com.atm;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.concurrent.Executors;

public class AtmServer {
    private static final int PORT = 8080;

    public static void main(String[] args) {
        try {
            System.out.println("Starting ATM Machine System Backend...");

            // 1. Initialize DB and Seed Data
            DatabaseManager.initializeDatabase();

            // 2. Setup HTTP Server
            HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
            
            // 3. Bind endpoints
            server.createContext("/", new StaticFileHandler());
            server.createContext("/api/", new ApiHandler());
            
            // 4. Configure executor pool
            server.setExecutor(Executors.newCachedThreadPool());
            
            // 5. Start server
            server.start();
            System.out.println("==========================================");
            System.out.println("  ATM Server is running on port: " + PORT);
            System.out.println("  Access URL: http://localhost:" + PORT);
            System.out.println("==========================================");
            
        } catch (Exception e) {
            System.err.println("Fatal error starting the server: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
