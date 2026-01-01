package server;

import config.AppConfig;
import config.ServerConfig;
import http.HttpHandler;
import http.Request;
import http.Response;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Arrays;
import java.util.HashMap;

public class BootstrapArchitectureTest {
    
    public static void main(String[] args) {
        new Thread(() -> {
            try {
                runServer();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }).start();

        // Give server time to start
        try { Thread.sleep(1000); } catch (InterruptedException e) {}

        try {
            runTests();
        } catch (IOException e) {
            e.printStackTrace();
        }
        
        System.exit(0);
    }

    private static void runServer() throws IOException {
        // Mock Config
        // Server 1: localhost:8081
        ServerConfig sc1 = new ServerConfig(
            "localhost", 
            Arrays.asList(8081), 
            "LocalServer", 
            1024, 
            new HashMap<>(), 
            Collections.emptyList(), 
            true
        );
        
        // Server 2: otherhost:8081 (Virtual Host on same port? or different port?)
        // Let's test Virtual Host logic: 127.0.0.1 mapped to "test.local"
        ServerConfig sc2 = new ServerConfig(
            "test.local", 
            Arrays.asList(8081), 
            "TestServer", 
            1024, 
            new HashMap<>(), 
            Collections.emptyList(), 
            false
        );

        AppConfig config = new AppConfig(Arrays.asList(sc1, sc2));
        BootstrapApp app = new BootstrapApp(config);
        
        // Register Manual Routes via logic
        // Note: BootstrapApp.start() initializes servers from config. 
        // We need to inject logic? 
        // BootstrapApp iterates config inside start(), so we can't get server before start() unless we refactor.
        // Wait, start() blocks. 
        // We should break initialization and run loop.
        
        // Refactor check: BootstrapApp.start() does both bind and loop.
        // We can't insert routes if start() blocks.
        // We'll modify BootstrapApp to split init and run, or add routes in the start execution flow?
        // Actually, the user asked for "router map...". 
        // For this test, I will rely on the fact that I can't easily modify routes *after* start() if I'm blocked.
        // But the server runs in a thread. 
        // So I can get the instance (if I had access) but here 'app' is local.
        
        // I will change BootstrapApp to initialize servers in constructor or separate method.
        // But for now, let's subclass or just start in background?
        // Ah, I need to add routes *before* the loop. 
        // BootstrapApp currently does logic inside start().
        
        // Let's assume for this test we rely on a custom Bootstrap that splits them, 
        // OR simply add a method to `initialize()`?
        
        // I will rely on the "addServer" happening inside start(). 
        // This is a flaw in my current BootstrapApp design if I want programmatic access.
        // I should refactor BootstrapApp to initialize servers separately.
        
        // However, I can add a route *after* start? 
        // Maps are concurrent-friendly or valid reference?
        // Servers loop runs in `app.start()`.
        // If I run `app.start()` in a thread, `app` variable is still visible here.
        // So I can do:
        // app.initialize(); 
        // app.getServer("localhost").getRouter().addRoute(...);
        // app.startLoop();
        
        // BUT, my BootstrapApp is currently monolithic start().
        // I will refactor BootstrapApp to constructor/init.
        // NO, wait. `for (config.ServerConfig sc : config.getServers())`.
        // This runs inside start().
        
        // Hack for test: I will start the server, wait a bit, then add routes dynamically (RequestParser is stateful per request, Router is shared).
        // Since `hostMap` is populated, I can access it.
        // Thread safety: HashMap is not thread safe, but we are reading/writing?
        // start() writes to `hostMap` then enters loop. 
        // If I sleep, `hostMap` is populated.
        // Then I add routes.
        
        // Let's try that.
        
        new Thread(() -> {
            try {
                app.start();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }).start();
        
        try { Thread.sleep(500); } catch (InterruptedException e) {}
        
        // Add Routes
        Server s1 = app.getServer("localhost");
        if (s1 != null) {
            s1.getRouter().addRoute("/hello", (req, res) -> {
                res.setBody("Hello Localhost".getBytes());
            });
        }
        
        Server s2 = app.getServer("test.local");
        if (s2 != null) {
            s2.getRouter().addRoute("/hello", (req, res) -> {
                res.setBody("Hello TestLocal".getBytes());
            });
        }
        
        // Keep main thread alive? No, runServer is called from main. 
        // Wait, main calls runServer in a thread? 
        // The structure of this test class is a bit recursive.
        // Let's simplify.
    }
    
    private static void runTests() throws IOException {
        // Test 1: Localhost
        String res1 = sendRequest("localhost", 8081, "GET /hello HTTP/1.1\r\nHost: localhost\r\n\r\n");
        if (!res1.contains("Hello Localhost")) throw new RuntimeException("Fail Localhost: " + res1);
        System.out.println("Localhost passed");
        
        // Test 2: Virtual Host
        String res2 = sendRequest("localhost", 8081, "GET /hello HTTP/1.1\r\nHost: test.local\r\n\r\n");
        if (!res2.contains("Hello TestLocal")) throw new RuntimeException("Fail TestLocal: " + res2);
        System.out.println("VirtualHost passed");
        
        // Test 3: 404
        String res3 = sendRequest("localhost", 8081, "GET /missing HTTP/1.1\r\nHost: localhost\r\n\r\n");
        if (!res3.contains("404 Not Found")) throw new RuntimeException("Fail 404: " + res3);
        System.out.println("404 passed");
    }

    private static String sendRequest(String host, int port, String raw) throws IOException {
        try (Socket socket = new Socket(host, port)) {
            OutputStream out = socket.getOutputStream();
            out.write(raw.getBytes(StandardCharsets.US_ASCII));
            out.flush();
            
            InputStream in = socket.getInputStream();
            byte[] buf = new byte[8192];
            int n = in.read(buf);
            if (n == -1) return "";
            return new String(buf, 0, n, StandardCharsets.US_ASCII);
        }
    }
}
