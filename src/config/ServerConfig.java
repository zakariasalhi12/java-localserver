package config;

import java.util.*;

public final class ServerConfig {

    private final String host; // e.g. 0.0.0.0
    private final List<Integer> ports; // e.g. [8080, 8081]
    private final String serverName;
    private Boolean isDefault;

    private final long clientMaxBodySize;

    private final Map<Integer, String> errorPages; // 404 -> path

    private final List<RouteConfig> routes;

    public ServerConfig(
            String host,
            List<Integer> ports,
            String serverName,
            long clientMaxBodySize,
            Map<Integer, String> errorPages,
            List<RouteConfig> routes,
            Boolean isDefault) {
        this.host = host;
        this.ports = Collections.unmodifiableList(ports);
        this.serverName = serverName;
        this.clientMaxBodySize = clientMaxBodySize;
        this.errorPages = Collections.unmodifiableMap(errorPages);
        this.routes = Collections.unmodifiableList(routes);
        this.isDefault = isDefault;
    }

    public String getHost() {
        return host;
    }

    public void SetIsDefault(boolean isdefault) {
        this.isDefault = isdefault;
    }

    public Boolean getIsDefault() {
        return this.isDefault;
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

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append("  ServerConfig{\n");
        sb.append("    host='").append(host).append("', ports=").append(ports).append(", serverName='")
                .append(serverName).append("'\n");
        sb.append("isDefault='").append(this.isDefault).append("'\n");
        sb.append("    clientMaxBodySize=").append(clientMaxBodySize).append("\n");
        sb.append("    errorPages=").append(errorPages).append("\n");
        sb.append("    routes=[\n");
        for (RouteConfig r : routes) {
            sb.append(r.toString()).append("\n");
        }
        sb.append("    ]\n");
        sb.append("  }");
        return sb.toString();
    }
}
