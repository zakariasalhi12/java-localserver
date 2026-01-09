package server;

import config.AppConfig;
import config.ServerConfig;
import config.RouteConfig;

import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

public class RoutingIntegrationTest {

    public static void main(String[] args) throws IOException {
        // Setup Temporary Directory and File
        Path tempDir = Files.createTempDirectory("test-site");
        Path indexFile = tempDir.resolve("index.html");
        Files.write(indexFile, "<h1>Hello Config</h1>".getBytes(StandardCharsets.UTF_8));

        // Config:
        // Route /static -> tempDir
        RouteConfig route = new RouteConfig(
                "/static",
                tempDir.toString(),
                Collections.emptySet(), // methods (empty = allowed?)
                false,
                Arrays.asList("index.html"),
                false, 0, null, Collections.emptyMap());

        ServerConfig sc = new ServerConfig(
                "localhost",
                Arrays.asList(8085),
                "TestServer",
                1024,
                Collections.emptyMap(),
                Arrays.asList(route),
                true);

        AppConfig config = new AppConfig(Arrays.asList(sc));
        BootstrapApp app = new BootstrapApp(config);

        new Thread(() -> {
            try {
                app.start();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }).start();

        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
        }

        // Test Request
        // GET /static/index.html
        try {
            String response = sendRequest("localhost", 8085,
                    "GET /static/index.html HTTP/1.1\r\nHost: localhost\r\n\r\n");
            if (response.contains("<h1>Hello Config</h1>")) {
                System.out.println("Routing Test Passed");
            } else {
                System.out.println("Routing Test Failed. Response:\n" + response);
            }
        } finally {
            // Cleanup
            Files.deleteIfExists(indexFile);
            Files.deleteIfExists(tempDir);
            System.exit(0);
        }
    }

    private static String sendRequest(String host, int port, String raw) throws IOException {
        try (Socket socket = new Socket(host, port)) {
            socket.getOutputStream().write(raw.getBytes(StandardCharsets.US_ASCII));
            InputStream in = socket.getInputStream();
            byte[] buf = new byte[8192];
            int n = in.read(buf);
            if (n == -1)
                return "";
            return new String(buf, 0, n, StandardCharsets.US_ASCII);
        }
    }
}
