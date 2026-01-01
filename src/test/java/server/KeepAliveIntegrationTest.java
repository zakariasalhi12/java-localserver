package server;

import config.AppConfig;
import config.ServerConfig;
import config.RouteConfig;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class KeepAliveIntegrationTest {

    public static void main(String[] args) throws IOException, InterruptedException {
        // Setup Config
        Path tempDir = Files.createTempDirectory("test-keepalive");
        Files.write(tempDir.resolve("index.html"), "Hello KeepAlive".getBytes());
        
        RouteConfig route = new RouteConfig(
            "/", tempDir.toString(), Collections.emptySet(), true, Arrays.asList("index.html"), 
            false, 0, null, Collections.emptyMap()
        );
        
        ServerConfig sc = new ServerConfig(
            "localhost", Arrays.asList(8090), "KeepAliveServer", 1024, 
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
            runTest();
        } finally {
            Files.deleteIfExists(tempDir.resolve("index.html"));
            Files.deleteIfExists(tempDir);
            System.exit(0);
        }
    }
    
    private static void runTest() throws IOException {
        System.out.println("Connecting...");
        try (Socket socket = new Socket("localhost", 8090)) {
            OutputStream out = socket.getOutputStream();
            InputStream in = socket.getInputStream();
            
            // Request 1
            String req1 = "GET /index.html HTTP/1.1\r\n" +
                          "Host: localhost\r\n" + 
                          "Connection: keep-alive\r\n" +
                          "\r\n";
            out.write(req1.getBytes(StandardCharsets.US_ASCII));
            out.flush();
            
            String res1 = readResponse(in);
            if (!res1.contains("Hello KeepAlive")) {
                throw new RuntimeException("Request 1 failed: " + res1);
            }
            System.out.println("Request 1 passed");
            
            // Request 2 (Same Socket)
            String req2 = "GET /index.html HTTP/1.1\r\n" +
                          "Host: localhost\r\n" + 
                          "Connection: close\r\n" +
                          "\r\n";
            out.write(req2.getBytes(StandardCharsets.US_ASCII));
            out.flush();
            
            String res2 = readResponse(in);
            if (!res2.contains("Hello KeepAlive")) {
                throw new RuntimeException("Request 2 failed: " + res2);
            }
            System.out.println("Request 2 (Keep-Alive) passed");
        }
    }
    
    private static String readResponse(InputStream in) throws IOException {
        // Simple read until we see body or timeout. 
        // Real logic is complex, for test just read enough.
        byte[] buffer = new byte[4096];
        int n = in.read(buffer);
        if (n == -1) return "";
        return new String(buffer, 0, n, StandardCharsets.US_ASCII);
    }
}
