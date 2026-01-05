package server;

import config.AppConfig;
import config.RouteConfig;
import config.ServerConfig;
import config.ConfigValidator;
import java.io.IOException;
import java.util.*;

public class ConfigValidationTest {

    public static void main(String[] args) {
        testValidatorDirectly();
        testBootstrapIntegration();
    }

    private static void testValidatorDirectly() {
        System.out.println("Testing ConfigValidator...");

        // 1. Invalid Port
        ServerConfig badPort = new ServerConfig(
            "localhost", Arrays.asList(70000), "BadPort", 100, 
            Collections.emptyMap(), Collections.emptyList(), false
        );
        assertInvalid(badPort, "Invalid port number");

        // 2. No Host
        ServerConfig noHost = new ServerConfig(
            null, Arrays.asList(8080), "NoHost", 100, 
            Collections.emptyMap(), Collections.emptyList(), false
        );
        assertInvalid(noHost, "Server host cannot be empty");

        // 3. Bad Route Path
        RouteConfig badRoute = new RouteConfig(
            "invalidpath", "/tmp", Collections.emptySet(), false, null, false, 0, null, Collections.emptyMap()
        );
        ServerConfig badRouteConfig = new ServerConfig(
            "localhost", Arrays.asList(8081), "BadRoute", 100, 
            Collections.emptyMap(), Arrays.asList(badRoute), false
        );
        assertInvalid(badRouteConfig, "Route path must start with '/'");

        // 4. Valid Config
        ServerConfig valid = new ServerConfig(
            "localhost", Arrays.asList(8082), "Valid", 100, 
            Collections.emptyMap(), Collections.emptyList(), false
        );
        try {
            ConfigValidator.validate(valid);
            System.out.println("Valid config passed.");
        } catch (Exception e) {
            throw new RuntimeException("Valid config failed: " + e.getMessage());
        }
    }

    private static void assertInvalid(ServerConfig config, String expectedMsgPart) {
        try {
            ConfigValidator.validate(config);
            throw new RuntimeException("Expected validation failure for config: " + config.getServerName());
        } catch (IllegalArgumentException e) {
            if (!e.getMessage().contains(expectedMsgPart)) {
                throw new RuntimeException("Expected error containing '" + expectedMsgPart + "' but got: " + e.getMessage());
            }
            System.out.println("Caught expected error: " + e.getMessage());
        }
    }

    private static void testBootstrapIntegration() {
        System.out.println("\nTesting Bootstrap Integration...");
        
        // Config with 1 valid and 1 invalid server
        ServerConfig valid = new ServerConfig(
            "localhost", Arrays.asList(8098), "GoodServer", 100, 
            Collections.emptyMap(), Collections.emptyList(), true
        );
        
        ServerConfig invalid = new ServerConfig(
            "localhost", Arrays.asList(-1), "BadServer", 100, 
            Collections.emptyMap(), Collections.emptyList(), false
        );
        
        AppConfig config = new AppConfig(Arrays.asList(invalid, valid));
        BootstrapApp app = new BootstrapApp(config);
        
        try {
            // We want to verify that start() doesn't throw and actually registers the valid server
            // But start() blocks... so we usually run in thread or checking internal state if possible?
            // BootstrapApp has internal state (servers list). But it's private.
            // But we can check if it tries to bind.
            // Since we can't easily peek inside without reflection or modifying code to be testable,
            // we will run start() in a thread and try to connect to the valid port.
            
            Thread t = new Thread(() -> {
                try {
                    app.start();
                } catch (IOException e) {
                    e.printStackTrace();
                }
            });
            t.start();
            
            Thread.sleep(500);
            
            // Try connecting to 8098 (Good)
            try (java.net.Socket s = new java.net.Socket("localhost", 8098)) {
                System.out.println("Successfully connected to valid server on 8098");
            } catch (IOException e) {
                throw new RuntimeException("Failed to connect to valid server: " + e.getMessage());
            }
            
            System.out.println("Bootstrap Integration Passed");
            
            System.exit(0); // Kill server thread
            
        } catch (Exception e) {
            e.printStackTrace();
            System.exit(1);
        }
    }
}
