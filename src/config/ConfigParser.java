package config;

public class ConfigParser {
    public AppConfig parse(String content) {
        // Dummy implementation for now
        java.util.List<Integer> ports = new java.util.ArrayList<>();
        ports.add(8080);
        
        ServerConfig serverConfig = new ServerConfig(
            "0.0.0.0",
            ports,
            "localhost",
            1000000,
            new java.util.HashMap<>(),
            new java.util.ArrayList<>()
        );

        return new AppConfig(java.util.Collections.singletonList(serverConfig));
    }
}
