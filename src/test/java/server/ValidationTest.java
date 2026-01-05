package server;

import config.AppConfig;
import config.ConfigParser;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicBoolean;

public class ValidationTest {
    public static void main(String[] args) {
        try {
            String configContent = 
                "server {\n" +
                "    host 127.0.0.1;\n" +
                "    ports 9998;\n" +
                "    server_name localhost;\n" +
                "    location / {\n" +
                "        root .;\n" +
                "        methods GET;\n" +
                "    }\n" +
                "}\n";

            ConfigParser parser = new ConfigParser();
            AppConfig config = parser.parse(configContent);
            BootstrapApp app = new BootstrapApp(config);
            
            AtomicBoolean serverStarted = new AtomicBoolean(false);
            new Thread(() -> {
                try {
                    serverStarted.set(true);
                    app.start();
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }).start();
            
            while (!serverStarted.get()) Thread.sleep(100);
            Thread.sleep(500); 

            // Test 1: HTTP/1.0
            testRequest(9998, "GET / HTTP/1.0\r\nHost: localhost\r\n\r\n", "400 Bad Request");
            
            // Test 2: Invalid Method
            testRequest(9998, "INVALID / HTTP/1.1\r\nHost: localhost\r\n\r\n", "400 Bad Request");
            
            // Test 3: Missing Host
            testRequest(9998, "GET / HTTP/1.1\r\n\r\n", "400 Bad Request"); // Assuming RequestParser detects it before body

            // Test 4: Valid Request (should be 200 or 404/403 but NOT 400)
            // It will be 200/404 depending on file existence, or 403 if directory listing off.
            testRequest(9998, "GET / HTTP/1.1\r\nHost: localhost\r\n\r\n", "200 OK", "404 Not Found", "403 Forbidden");

            System.out.println("ALL TESTS PASSED");
            System.exit(0);

        } catch (Exception e) {
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static void testRequest(int port, String request, String... expectedSnippets) throws IOException {
        try (Socket socket = new Socket("localhost", port)) {
            OutputStream out = socket.getOutputStream();
            out.write(request.getBytes());
            out.flush();
            
            byte[] buffer = new byte[8192];
            int read = socket.getInputStream().read(buffer);
            String response = (read > 0) ? new String(buffer, 0, read) : "";
            
            boolean found = false;
            for (String expected : expectedSnippets) {
                if (response.contains(expected)) {
                    found = true;
                    break;
                }
            }
            
            if (!found) {
                 System.out.println("FAILURE: Request:\n" + request + "\nResponse:\n" + response);
                 System.out.print("Expected one of: ");
                 for(String s : expectedSnippets) System.out.print("'" + s + "' ");
                 System.out.println();
                 System.exit(1);
            } else {
                 System.out.println("SUCCESS: Matched expected response for request line: " + request.split("\r\n")[0]);
            }
        }
    }
}
