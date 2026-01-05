package server;

import http.Router;

public class Server {
    private final String host; // e.g. "localhost", "mysite.com"
    private final Router router;
    private final String ServerName;
    private final long clientMaxBodySize;

    public Server(String host , String ServerName, long clientMaxBodySize) {
        this.host = host;
        this.ServerName = ServerName;
        this.clientMaxBodySize = clientMaxBodySize;
        this.router = new Router();
    }

    public String getHost() {
        return host;
    }

    public Router getRouter() {
        return router;
    }

    public String getServerName(){
        return ServerName;
    }
    
    public long getClientMaxBodySize() {
        return clientMaxBodySize;
    }
}
