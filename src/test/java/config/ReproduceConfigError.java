package config;

import java.util.List;

public class ReproduceConfigError {
    public static void main(String[] args) {
        String badConfig = 
            "server {\n" +
            "    host 0.0.0.0;\n" +
            "    server_name bad.server;\n" +
            "    host;\n" + // Syntax error: missing value
            "}\n" +
            "\n" +
            "server {\n" +
            "    host 127.0.0.1;\n" +
            "    ports 9090;\n" +
            "    server_name good.server;\n" +
            "    location / {\n" +
            "        root ./www;\n" +
            "        methods GET;\n" +
            "    }\n" +
            "}";

        try {
            ConfigParser parser = new ConfigParser();
            AppConfig config = parser.parse(badConfig);
            
            System.out.println("Parsed config successfully.");
            System.out.println("Number of servers: " + config.getServers().size());
            
            if (config.getServers().size() == 1) {
                ServerConfig server = config.getServers().get(0);
                if ("good.server".equals(server.getServerName())) {
                    System.out.println("SUCCESS: Recovered and loaded 'good.server'");
                } else {
                    System.out.println("FAILURE: Loaded wrong server: " + server.getServerName());
                    System.exit(1);
                }
            } else {
                System.out.println("FAILURE: Expected 1 server, got " + config.getServers().size());
                System.exit(1);
            }
            
        } catch (Exception e) {
            System.err.println("CRASHED: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }
}
