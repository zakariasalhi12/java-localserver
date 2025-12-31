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

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append("AppConfig{servers=\n");
        for (ServerConfig s : servers) {
            sb.append(s.toString()).append("\n");
        }
        sb.append("}");
        return sb.toString();
    }
}
