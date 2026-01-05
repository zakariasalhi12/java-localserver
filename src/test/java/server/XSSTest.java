package server;

import config.AppConfig;
import config.RouteConfig;
import config.ServerConfig;
import http.HttpMethod;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class XSSTest {

    public static void main(String[] args) throws IOException, InterruptedException {
        // Setup Temporary Directory
        Path tempDir = Files.createTempDirectory("test-xss");
        // Create a file with malicious name (avoiding / as it is a directory separator)
        String maliciousName = "xss<h1>test.txt";
        Files.createFile(tempDir.resolve(maliciousName));

        // Route: /files -> tempDir, autoIndex=true
        RouteConfig route = new RouteConfig(
            "/files",
            tempDir.toString(),
            new HashSet<>(Arrays.asList(HttpMethod.GET)),
            true, // autoIndex
            null,
            false, 0, null, Collections.emptyMap()
        );

        ServerConfig sc = new ServerConfig(
            "localhost", Arrays.asList(8097), "XSSServer", 1024, 
            Collections.emptyMap(), Arrays.asList(route), true
        );

        AppConfig config = new AppConfig(Arrays.asList(sc));
        BootstrapApp app = new BootstrapApp(config);

        Thread serverThread = new Thread(() -> {
            try {
                app.start();
            } catch (IOException e) {
                e.printStackTrace();
            }
        });
        serverThread.start();

        Thread.sleep(1000);

        try {
            runTests(8097);
        } finally {
            // Cleanup
            Files.deleteIfExists(tempDir.resolve(maliciousName));
            Files.deleteIfExists(tempDir);
            System.exit(0);
        }
    }

    private static void runTests(int port) throws IOException {
        System.out.println("Running XSS Tests...");
        try (java.net.Socket socket = new java.net.Socket("localhost", port)) {
            String req = "GET /files/ HTTP/1.1\r\nHost: localhost\r\n\r\n";
            socket.getOutputStream().write(req.getBytes(StandardCharsets.US_ASCII));
            
            InputStream in = socket.getInputStream();
            byte[] buf = new byte[4096];
            int n = in.read(buf);
            String response = new String(buf, 0, n, StandardCharsets.UTF_8);
            
            // Check if response contains raw script tag
            if (response.contains("xss<h1>test.txt")) {
                throw new RuntimeException("XSS VULNERABILITY DETECTED: Response contains raw HTML in filename!");
            }
            
            // Check if response contains escaped version (what we want)
            if (!response.contains("xss&lt;h1&gt;test.txt")) {
                 System.out.println("Response body: " + response);
                 throw new RuntimeException("Fix not verified: Escaped content not found.");
            }
            
            System.out.println("XSS Test Passed: Content was properly escaped.");
        }
    }
}
