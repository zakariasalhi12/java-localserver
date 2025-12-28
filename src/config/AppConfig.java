package config;

import java.util.*;

public final class AppConfig {

    private final List<ServerConfig> servers;

    public AppConfig(List<ServerConfig> servers) {
        this.servers = Collections.unmodifiableList(servers);
    }

    public List<ServerConfig> getServers() {
        return servers;
    }
}
