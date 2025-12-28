package config;

import java.util.*;

public final class ServerConfig {

    private final String host; // e.g. 0.0.0.0
    private final List<Integer> ports; // e.g. [8080, 8081]
    private final String serverName;

    private final long clientMaxBodySize;

    private final Map<Integer, String> errorPages; // 404 -> path

    private final List<RouteConfig> routes;

    public ServerConfig(
            String host,
            List<Integer> ports,
            String serverName,
            long clientMaxBodySize,
            Map<Integer, String> errorPages,
            List<RouteConfig> routes) {
        this.host = host;
        this.ports = Collections.unmodifiableList(ports);
        this.serverName = serverName;
        this.clientMaxBodySize = clientMaxBodySize;
        this.errorPages = Collections.unmodifiableMap(errorPages);
        this.routes = Collections.unmodifiableList(routes);
    }

    public String getHost() {
        return host;
    }

    public List<Integer> getPorts() {
        return ports;
    }

    public String getServerName() {
        return serverName;
    }

    public long getClientMaxBodySize() {
        return clientMaxBodySize;
    }

    public Map<Integer, String> getErrorPages() {
        return errorPages;
    }

    public List<RouteConfig> getRoutes() {
        return routes;
    }
}
