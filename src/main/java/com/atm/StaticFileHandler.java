package com.atm;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;

public class StaticFileHandler implements HttpHandler {
    private final String baseDir = "src/main/resources/web";

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        if (!method.equalsIgnoreCase("GET")) {
            sendResponse(exchange, 405, "Method Not Allowed");
            return;
        }

        String path = exchange.getRequestURI().getPath();
        if (path.equals("/")) {
            path = "/index.html";
        }

        File file = new File(baseDir + path);

        // Security check: ensure path doesn't escape baseDir
        String canonicalPath = file.getCanonicalPath();
        String canonicalBase = new File(baseDir).getCanonicalPath();
        if (!canonicalPath.startsWith(canonicalBase)) {
            sendResponse(exchange, 403, "Access Denied");
            return;
        }

        if (!file.exists() || file.isDirectory()) {
            // Check classpath resource if local directory files are missing
            java.io.InputStream is = getClass().getResourceAsStream("/web" + path);
            if (is == null) {
                sendResponse(exchange, 404, "404 Not Found");
                return;
            }

            // Read from classpath stream
            byte[] data = readAllBytes(is);
            is.close();
            serveBytes(exchange, path, data);
            return;
        }

        // Read from file system
        byte[] data = Files.readAllBytes(file.toPath());
        serveBytes(exchange, path, data);
    }

    private void serveBytes(HttpExchange exchange, String path, byte[] data) throws IOException {
        String mimeType = getMimeType(path);
        exchange.getResponseHeaders().set("Content-Type", mimeType);
        exchange.getResponseHeaders().set("Cache-Control", "no-cache, no-store, must-revalidate");
        exchange.sendResponseHeaders(200, data.length);
        
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(data);
        }
    }

    private void sendResponse(HttpExchange exchange, int statusCode, String message) throws IOException {
        byte[] bytes = message.getBytes();
        exchange.getResponseHeaders().set("Content-Type", "text/plain");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private String getMimeType(String path) {
        if (path.endsWith(".html") || path.endsWith(".htm")) {
            return "text/html; charset=utf-8";
        } else if (path.endsWith(".css")) {
            return "text/css; charset=utf-8";
        } else if (path.endsWith(".js")) {
            return "application/javascript; charset=utf-8";
        } else if (path.endsWith(".json")) {
            return "application/json; charset=utf-8";
        } else if (path.endsWith(".png")) {
            return "image/png";
        } else if (path.endsWith(".jpg") || path.endsWith(".jpeg")) {
            return "image/jpeg";
        } else if (path.endsWith(".svg")) {
            return "image/svg+xml";
        } else if (path.endsWith(".ico")) {
            return "image/x-icon";
        }
        return "application/octet-stream";
    }

    private byte[] readAllBytes(java.io.InputStream is) throws IOException {
        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        int nRead;
        byte[] data = new byte[1024];
        while ((nRead = is.read(data, 0, data.length)) != -1) {
            buffer.write(data, 0, nRead);
        }
        buffer.flush();
        return buffer.toByteArray();
    }
}
