package server;

import java.util.List;

import http.Router;

public class Server {
    private final String host; // e.g. "localhost", "mysite.com"
    private final Router router;
    private final String ServerName;
    private final long clientMaxBodySize;
    private final boolean IsDefault;
    private final List<Integer> Ports;
    private final java.util.Map<Integer, String> errorPages;

    public Server(String host, String ServerName, long clientMaxBodySize, java.util.Map<Integer, String> errorPages,
            boolean isDefault, List<Integer> Ports) {
        this.host = host;
        this.ServerName = ServerName;
        this.clientMaxBodySize = clientMaxBodySize;
        this.errorPages = errorPages != null ? errorPages : new java.util.HashMap<>();
        this.router = new Router();
        this.IsDefault = isDefault;
        this.Ports = Ports;
    }

    public java.util.Map<Integer, String> getErrorPages() {
        return errorPages;
    }

    public boolean getIsdefault() {
        return IsDefault;
    }

    public String getHost() {
        return host;
    }

    public Router getRouter() {
        return router;
    }

    public String getServerName() {
        return ServerName;
    }

    public long getClientMaxBodySize() {
        return clientMaxBodySize;
    }

    public List<Integer> getPorts() {
        return this.Ports;
    }

}
