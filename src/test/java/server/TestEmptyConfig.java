package server;

import config.AppConfig;
import config.ConfigParser;
import java.io.IOException;

public class TestEmptyConfig {
    public static void main(String[] args) {
        String badConfig = 
            "server {\n" +
            "    host 0.0.0.0;\n" +
            "    host;\n" + // Syntax error keeps it invalid
            "}\n" +
            "server {\n" +
            "    host 127.0.0.1;\n" +
            "    ports -1;\n" + // Semantic error (invalid port)
            "}\n";

        try {
            ConfigParser parser = new ConfigParser();
            AppConfig config = parser.parse(badConfig);
            
            if (!config.getServers().isEmpty()) {
                System.out.println("FAILURE: Expected 0 servers, got " + config.getServers().size());
                System.exit(1);
            }
            
            BootstrapApp app = new BootstrapApp(config);
            try {
                app.start();
                System.out.println("FAILURE: app.start() should have thrown exception");
                System.exit(1);
            } catch (RuntimeException e) {
                if ("no valid servers".equals(e.getMessage())) {
                     System.out.println("SUCCESS: Caught expected exception: " + e.getMessage());
                } else {
                     System.out.println("FAILURE: Caught wrong exception message: " + e.getMessage());
                     System.exit(1);
                }
            } catch (Exception e) {
                 System.out.println("FAILURE: Caught wrong exception type: " + e.getClass());
                 e.printStackTrace();
                 System.exit(1);
            }
            
        } catch (Exception e) {
            System.err.println("CRASHED during setup: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }
}
