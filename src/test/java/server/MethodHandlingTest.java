package server;

import config.AppConfig;
import config.ServerConfig;
import config.RouteConfig;
import http.HttpMethod;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class MethodHandlingTest {

    public static void main(String[] args) throws IOException, InterruptedException {
        // Setup Temporary Directory
        Path uploadDir = Files.createTempDirectory("test-upload");
        
        // Route: /upload -> uploadDir, allow GET, POST, DELETE
        RouteConfig route = new RouteConfig(
            "/upload",
            uploadDir.toString(),
            new HashSet<>(Arrays.asList(HttpMethod.GET, HttpMethod.POST, HttpMethod.DELETE)),
            false,
            null,
            false, 0, null, Collections.emptyMap()
        );
        
        ServerConfig sc = new ServerConfig(
            "localhost", Arrays.asList(8095), "MethodServer", 1024, 
            Collections.emptyMap(), Arrays.asList(route), true
        );
        
        AppConfig config = new AppConfig(Arrays.asList(sc));
        BootstrapApp app = new BootstrapApp(config);
        
        new Thread(() -> {
            try {
                app.start();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }).start();
        
        Thread.sleep(1000);
        
        try {
            runTests(uploadDir);
        } finally {
            // Cleanup
            Files.walk(uploadDir)
                .sorted(Comparator.reverseOrder())
                .forEach(path -> {
                    try { Files.delete(path); } catch (IOException e) {}
                });
            System.exit(0);
        }
    }
    
    private static void runTests(Path uploadDir) throws IOException {
        String host = "localhost";
        int port = 8095;
        
        // 1. POST (Upload)
        // POST /upload/test.txt
        String postReq = "POST /upload/test.txt HTTP/1.1\r\n" +
                         "Host: localhost\r\n" +
                         "Content-Length: 11\r\n" +
                         "\r\n" +
                         "Hello World";
        
        String res1 = sendRequest(host, port, postReq);
        if (!res1.contains("201 Created")) throw new RuntimeException("POST Failed: " + res1);
        
        // Verify file exists on disk
        if (!Files.exists(uploadDir.resolve("test.txt"))) throw new RuntimeException("File was not created on disk");
        System.out.println("POST Passed");
        
        // 2. GET (Verify content)
        String getReq = "GET /upload/test.txt HTTP/1.1\r\nHost: localhost\r\n\r\n";
        String res2 = sendRequest(host, port, getReq);
        if (!res2.contains("Hello World")) throw new RuntimeException("GET Content Failed: " + res2);
        System.out.println("GET Passed");
        
        // 3. DELETE
        String delReq = "DELETE /upload/test.txt HTTP/1.1\r\nHost: localhost\r\n\r\n";
        String res3 = sendRequest(host, port, delReq);
        if (!res3.contains("204 No Content")) throw new RuntimeException("DELETE Failed: " + res3);
        
        // Verify file gone
        if (Files.exists(uploadDir.resolve("test.txt"))) throw new RuntimeException("File was not deleted");
        System.out.println("DELETE Passed");
    }

    private static String sendRequest(String host, int port, String raw) throws IOException {
        try (Socket socket = new Socket(host, port)) {
            socket.getOutputStream().write(raw.getBytes(StandardCharsets.US_ASCII));
            InputStream in = socket.getInputStream();
            byte[] buf = new byte[8192];
            int n = in.read(buf);
            if (n == -1) return "";
            return new String(buf, 0, n, StandardCharsets.US_ASCII);
        }
    }
}
