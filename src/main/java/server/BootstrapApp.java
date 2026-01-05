package server;

import config.AppConfig;
import config.ConfigValidator;
import http.Response;
import http.HttpHandler;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;

public class BootstrapApp {
    private final AppConfig config;
    private Selector selector;
    private final List<Server> servers = new ArrayList<>();
    private final Map<String, Server> hostMap = new HashMap<>(); // host -> Server
    private Server defaultServer;
    private final Queue<ResponseTask> responseQueue = new ConcurrentLinkedQueue<>();
    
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

        Set<Integer> portsBound = new HashSet<>();

        for (config.ServerConfig sc : config.getServers()) {
            Server logicalServer = new Server(sc.getHost() , sc.getServerName(), sc.getClientMaxBodySize());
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
                if (portsBound.contains(port))
                    continue;

                ServerSocketChannel serverChannel = ServerSocketChannel.open();
                serverChannel.configureBlocking(false);
                serverChannel.socket().bind(new InetSocketAddress("0.0.0.0", port)); // Bind all interfaces for
                                                                                     // simplicity
                serverChannel.register(selector, SelectionKey.OP_ACCEPT);
                System.out.println("Listening on port " + port);
                portsBound.add(port);
            }
        }
        
        if (servers.isEmpty()) {
            throw new RuntimeException("no valid servers");
        }
        
        System.out.println("Registered hosts: " + hostMap.keySet());

        while (true) {
            selector.select(1000);
            while (!responseQueue.isEmpty()) {
                ResponseTask task = responseQueue.poll();
                try {
                    task.client.write(ByteBuffer.wrap(task.response.toBytes()));
                } catch (IOException e) {
                    e.printStackTrace();
                }
            }

            checkTimeouts();

            Set<SelectionKey> selectedKeys = selector.selectedKeys();
            Iterator<SelectionKey> iter = selectedKeys.iterator();

            while (iter.hasNext()) {
                SelectionKey key = iter.next();
                iter.remove();

                if (!key.isValid())
                    continue;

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
        
        http.parser.RequestParser.BodySizeResolver resolver = (host) -> {
            Server server = hostMap.getOrDefault(host, defaultServer);
             if (server == null && !hostMap.isEmpty()) {
                 server = hostMap.values().iterator().next();
             }
             return server != null ? server.getClientMaxBodySize() : 1_048_576; // Default to 1MB if anything goes wrong
        };
        
        ConnectionHandler handler = new ConnectionHandler(client, resolver);
        
        http.parser.RequestParser.BodySizeResolver resolver = (host) -> {
            Server server = hostMap.getOrDefault(host, defaultServer);
             if (server == null && !hostMap.isEmpty()) {
                 server = hostMap.values().iterator().next();
             }
             return server != null ? server.getClientMaxBodySize() : 1_048_576; // Default to 1MB if anything goes wrong
        };
        
        ConnectionHandler handler = new ConnectionHandler(client, resolver);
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
        } catch (http.parser.PayloadTooLargeException e) {
             System.err.println("Payload too large: " + e.getMessage());
             String response = "HTTP/1.1 413 Payload Too Large\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
             try {
                client.write(ByteBuffer.wrap(response.getBytes()));
             } catch (IOException io) {
                System.err.println(io);
             }
             closeConnection(key);
        } catch (http.parser.PayloadTooLargeException e) {
             System.err.println("Payload too large: " + e.getMessage());
             String response = "HTTP/1.1 413 Payload Too Large\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
             try {
                client.write(ByteBuffer.wrap(response.getBytes()));
             } catch (IOException io) {
                System.err.println(io);
             }
             closeConnection(key);
        } catch (IOException e) {
            e.printStackTrace();
            closeConnection(key);
        }
    }

    private void handleRequest(http.Request req, SocketChannel client) throws IOException {
        // Host matching
        String hostHeader = req.getHeader("Host");
        String hostname = hostHeader != null ? hostHeader.split(":")[0] : "";
        Server server = hostMap.getOrDefault(hostname, defaultServer);
        if (server == null && !hostMap.isEmpty()) {
            server = hostMap.values().iterator().next(); // Fallback to first
        }

        if (server != null) {
            HttpHandler handler = server.getRouter().getHandler(req.getPath());
            if (handler instanceof handlers.CGIHandler) {
                ((handlers.CGIHandler) handler).handleAsync(req, client, responseQueue);
            } else {
                Response res = new Response();
                handler.handle(req, res);
                client.write(ByteBuffer.wrap(res.toBytes()));
            }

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
