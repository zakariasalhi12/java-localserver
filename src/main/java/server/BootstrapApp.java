package server;

import config.AppConfig;
import http.Request;
import http.Response;
import http.HttpHandler;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.util.*;

public class BootstrapApp {
    private final AppConfig config;
    private Selector selector;
    private final List<Server> servers = new ArrayList<>();
    private final Map<String, Server> hostMap = new HashMap<>(); // host -> Server
    private Server defaultServer;
    
    // Connection tracking for timeouts
    private final long connectionTimeoutMs = 30000; // 30s timeout
    
    public BootstrapApp(AppConfig config) {
        this.config = config;
    }

    public void addServer(Server server) {
        servers.add(server);
        hostMap.put(server.getServerName(), server);
        if (defaultServer == null) {
            defaultServer = server;
        }
    }
    
    public Server getServer(String host) {
        return hostMap.get(host);
    }
    
    public void start() throws IOException {
        System.out.println("Starting application...");
        selector = Selector.open();
        
        // Bind ports. 
        // Note: AppConfig structure might need interpreting. 
        // For this refactor, we iterate config or assume caller sets up servers?
        // User requirements said "bootstrapApp or App who has a list of servers".
        // Let's assume we bind to all unique ports found in config for all servers?
        // Or simplified: Bind 0.0.0.0:80/8080 or specific. 
        
        // For now, let's look at existing config structure logic from original Server.java
        // "for (config.ServerConfig serverConfig : config.getServers())"
        
        Set<Integer> portsBound = new HashSet<>();

        for (config.ServerConfig sc : config.getServers()) {
            // Find or create logical Server object?
            // User might want to configure routes programmatically?
            // "matcher for servers ... to select the right server based on hostname"
            
            // We'll create a Logical Server for each config entry
            Server logicalServer = new Server(sc.getHost() , sc.getServerName());
            addServer(logicalServer);
            
            // Register Routes from Config
            if (sc.getRoutes() != null) {
                for (config.RouteConfig route : sc.getRoutes()) {
                    if (route.isRedirect()) {
                        logicalServer.getRouter().addRoute(route.getPath(), new handlers.RedirectHandler(route));
                    } else if (route.getCgiHandlers() != null && !route.getCgiHandlers().isEmpty()) {
                        logicalServer.getRouter().addRoute(route.getPath(), new handlers.CGIHandler(route));
                    } else {
                        logicalServer.getRouter().addRoute(route.getPath(), new handlers.StaticFileHandler(route));
                    }
                }
            }
            
            for (Integer port : sc.getPorts()) {
                if (portsBound.contains(port)) continue;
                
                ServerSocketChannel serverChannel = ServerSocketChannel.open();
                serverChannel.configureBlocking(false);
                serverChannel.socket().bind(new InetSocketAddress("0.0.0.0", port)); // Bind all interfaces for simplicity
                serverChannel.register(selector, SelectionKey.OP_ACCEPT);
                System.out.println("Listening on port " + port);
                portsBound.add(port);
            }
        }
        
        System.out.println("Registered hosts: " + hostMap.keySet());

        while (true) {
            // Check timeouts periodically? 
            // Or use select(timeout)?
            selector.select(1000); 
            
            checkTimeouts();

            Set<SelectionKey> selectedKeys = selector.selectedKeys();
            Iterator<SelectionKey> iter = selectedKeys.iterator();

            while (iter.hasNext()) {
                SelectionKey key = iter.next();
                iter.remove();

                if (!key.isValid()) continue;

                if (key.isAcceptable()) {
                    accept(key);
                } else if (key.isReadable()) {
                    read(key);
                }
            }
        }
    }

    private void accept(SelectionKey key) throws IOException {
        ServerSocketChannel ssc = (ServerSocketChannel) key.channel();
        SocketChannel client = ssc.accept();
        client.configureBlocking(false);
        ConnectionHandler handler = new ConnectionHandler(client);
        client.register(selector, SelectionKey.OP_READ, handler);
        System.out.println("Accepted: " + client.getRemoteAddress());
    }

    private void read(SelectionKey key) {
        ConnectionHandler handler = (ConnectionHandler) key.attachment();
        SocketChannel client = (SocketChannel) key.channel();
        handler.updateLastAccessedTime();
        
        ByteBuffer buffer = ByteBuffer.allocate(8192); // Or reuse buffers
        try {
            int r = client.read(buffer);
            if (r == -1) {
                closeConnection(key);
                return;
            }
            
            if (r > 0) {
                buffer.flip();
                if (handler.getParser().parse(buffer)) {
                    // Request full
                    http.Request req = handler.getParser().getRequest();
                    handleRequest(req, client);
                    
                    // Keep-Alive Check
                    String connection = req.getHeader("Connection");
                    boolean keepAlive = "keep-alive".equalsIgnoreCase(connection);
                    
                    if (keepAlive) {
                        handler.reset();
                    } else {
                        // Default Close (or HTTP/1.0 close)
                        closeConnection(key);
                    }
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
            closeConnection(key);
        }
    }
    
    private void handleRequest(http.Request req, SocketChannel client) throws IOException {
        // Host matching
        String hostHeader = req.getHeader("Host");
        String hostname = hostHeader != null ? hostHeader.split(":")[0] : "";
        System.out.println(hostname);
        System.out.println(defaultServer.getServerName());
        Server server = hostMap.getOrDefault(hostname, defaultServer);
        if (server == null && !hostMap.isEmpty()) {
            server = hostMap.values().iterator().next(); // Fallback to first
        }
        
        if (server != null) {
            HttpHandler handler = server.getRouter().getHandler(req.getPath());
            Response res = new Response();
            handler.handle(req, res);
            
            client.write(ByteBuffer.wrap(res.toBytes()));
        } else {
            // No server found at all?
             String response = "HTTP/1.1 500 No Configured Server\r\n\r\n";
             client.write(ByteBuffer.wrap(response.getBytes()));
        }
    }

    private void checkTimeouts() {
        long now = System.currentTimeMillis();
        for (SelectionKey key : selector.keys()) {
            if (key.isValid() && key.attachment() instanceof ConnectionHandler) {
                ConnectionHandler handler = (ConnectionHandler) key.attachment();
                if (now - handler.getLastAccessedTime() > connectionTimeoutMs) {
                    System.out.println("Timing out connection: " + handler.getChannel());
                    closeConnection(key);
                }
            }
        }
    }

    private void closeConnection(SelectionKey key) {
        try {
            key.channel().close();
        } catch (IOException e) {
            // ignore
        }
        key.cancel();
    }
}
