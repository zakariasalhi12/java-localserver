package server;

import config.AppConfig;
import config.RouteConfig;
import config.ServerConfig;
import http.HttpMethod;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class SecurityTest {

    public static void main(String[] args) throws IOException, InterruptedException {
        // Setup Temporary Directory
        Path tempDir = Files.createTempDirectory("test-security");
        Path secretFile = tempDir.resolve("secret.txt");
        Files.write(secretFile, "secret data".getBytes());

        Path publicDir = tempDir.resolve("public");
        Files.createDirectories(publicDir);
        Files.write(publicDir.resolve("safe.txt"), "public data".getBytes());
        Files.write(publicDir.resolve("weird..name.txt"), "weird data".getBytes());

        // Route: /static -> publicDir
        RouteConfig route = new RouteConfig(
            "/static",
            publicDir.toString(),
            new HashSet<>(Arrays.asList(HttpMethod.GET)),
            false,
            null,
            false, 0, null, Collections.emptyMap()
        );

        ServerConfig sc = new ServerConfig(
            "localhost", Arrays.asList(8096), "SecurityServer", 1024, 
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
            runTests(8096, publicDir.toAbsolutePath().toString());
        } catch (Exception e) {
            e.printStackTrace();
            System.exit(1);
        } finally {
            // Cleanup
            Files.walk(tempDir)
                .sorted(Comparator.reverseOrder())
                .forEach(path -> {
                    try { Files.delete(path); } catch (IOException e) {}
                });
            System.exit(0);
        }
    }

    private static void runTests(int port, String publicRoot) throws IOException {
        System.out.println("Running Security Tests...");

        // 1. Valid File
        assertStatus(port, "/static/safe.txt", 200);

        // 2. File with '..' in name (Should be allowed)
        // Now allowed because we removed the manual check, and it resolves safely inside root.
        assertStatus(port, "/static/weird..name.txt", 200); 

        // 3. Simple Traversal
        // /static/../secret.txt
        assertStatus(port, "/static/../secret.txt", 403); 

        // 4. Encoded Traversal
        // /static/%2e%2e/secret.txt -> Decodes to /static/../secret.txt -> Contains ".." -> 403.
        assertStatus(port, "/static/%2e%2e/secret.txt", 403); 

        // 5. Encoded Space
        // Create file with space
        Path spaceFile = java.nio.file.Paths.get(publicRoot).resolve("space file.txt");
        if (!Files.exists(spaceFile)) Files.write(spaceFile, "space content".getBytes());
        // /static/space%20file.txt -> Decodes to "space file.txt" -> 200
        assertStatus(port, "/static/space%20file.txt", 200);
        
        // 6. Double Encoded Traversal
        // /static/%252e%252e/secret.txt -> Decodes to "%2e%2e/secret.txt".
        // Does not contain "..".
        // Tries to resolve "%2e%2e/secret.txt".
        // Likely 404.
        assertStatus(port, "/static/%252e%252e/secret.txt", 404); 
        
        System.out.println("All Security Tests Passed");
    }

    private static void assertStatus(int port, String path, int expectedStatus) throws IOException {
        try (Socket socket = new Socket("localhost", port)) {
            String req = "GET " + path + " HTTP/1.1\r\nHost: localhost\r\n\r\n";
            socket.getOutputStream().write(req.getBytes(StandardCharsets.US_ASCII));
            
            InputStream in = socket.getInputStream();
            byte[] buf = new byte[1024];
            int n = in.read(buf);
            String response = new String(buf, 0, n, StandardCharsets.US_ASCII);
            
            String statusLine = response.split("\r\n")[0];
            int statusCode = Integer.parseInt(statusLine.split(" ")[1]);
            
            if (statusCode != expectedStatus) {
                // If we expect 403 (Forbidden) and get 404 (Not Found), it means traversal didn't happen (good),
                // but the file just wasn't found. This is acceptable for security, usually.
                // But for specific traversal test, 200 is the failure condition.
                
                if (expectedStatus == 403 && statusCode == 404) {
                     System.out.println("Passed (404 safe): " + path);
                     return;
                }
                
                // If we got 200, it's a critical failure for traversal tests
                if (expectedStatus == 403 && statusCode == 200) {
                     throw new RuntimeException("CRITICAL FAILURE: Directory Traversal Successful for " + path);
                }

                throw new RuntimeException("Test Failed for " + path + ": Expected " + expectedStatus + " but got " + statusCode);
            }
            System.out.println("Passed: " + path + " -> " + statusCode);
        }
    }
}
