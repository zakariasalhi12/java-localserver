package server;

import config.AppConfig;
import config.RouteConfig;
import config.ServerConfig;

import http.Request;
import http.Response;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.nio.channels.ClosedChannelException;
import java.util.*;

import ResponseWriter.ResponseWriter;
import ResponseWriter.MemoryResponseWriter;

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
        if (server.getIsdefault()) {
            defaultServer = server;
        } else if (defaultServer == null) {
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
            java.util.Map<Integer, String> validErrorPages = new java.util.HashMap<>();
            if (sc.getErrorPages() != null) {
                for (java.util.Map.Entry<Integer, String> entry : sc.getErrorPages().entrySet()) {
                    if (java.nio.file.Files.exists(java.nio.file.Paths.get(entry.getValue()))) {
                        validErrorPages.put(entry.getKey(), entry.getValue());
                    } else {
                        System.err.println("Warning: Error page for code " + entry.getKey() + " not found at "
                                + entry.getValue() + ". Reverting to default.");
                    }
                }
            }
            Server logicalServer = new Server(sc.getHost(), sc.getServerName(), sc.getClientMaxBodySize(),
                    validErrorPages, sc.getIsDefault());
            addServer(logicalServer);

            // Register Routes from Config
            if (sc.getRoutes() != null) {
                for (config.RouteConfig route : sc.getRoutes()) {
                    logicalServer.getRouter().addRoute(route.getPath(), route);
                }
            }

            for (Integer port : sc.getPorts()) {
                if (portsBound.contains(port))
                    continue;

                ServerSocketChannel serverChannel = ServerSocketChannel.open();
                serverChannel.configureBlocking(false);
                serverChannel.socket().bind(new InetSocketAddress("0.0.0.0", port));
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

            checkTimeouts();

            Set<SelectionKey> selectedKeys = selector.selectedKeys();
            Iterator<SelectionKey> iter = selectedKeys.iterator();

            while (iter.hasNext()) {
                SelectionKey key = iter.next();
                iter.remove();

                if (!key.isValid())
                    continue;

                try {
                    if (key.isAcceptable()) {
                        accept(key);
                    } else if (key.isReadable()) {
                        read(key);
                    } else if (key.isWritable()) {
                        write(key);
                    }
                } catch (IOException e) {
                    e.printStackTrace();
                    closeConnection(key);
                }
            }
        }
    }

    private void accept(SelectionKey key) throws IOException {
        ServerSocketChannel ssc = (ServerSocketChannel) key.channel();
        SocketChannel client = ssc.accept();
        client.configureBlocking(false);

        // Resolve appropriate server configuration based on the connection
        // Current implementation defaults to the primary server but establishes
        // structure for future SNI or IP-based virtual host resolution.
        http.parser.RequestParser.BodySizeResolver resolver = (host) -> {
            Server server = hostMap.getOrDefault(host, defaultServer);
            if (server == null && !hostMap.isEmpty()) {
                server = hostMap.values().iterator().next();
            }
            return server != null ? server.getClientMaxBodySize() : 1_048_576;
        };
        System.out.println(defaultServer.getServerName());
        // Initialize client context with the default server reference.
        // Specific host routing occurs post-request parsing.
        ClientContext context = new ClientContext(client, resolver, defaultServer);

        client.register(selector, SelectionKey.OP_READ, context);
    }

    private void read(SelectionKey key) {
        ClientContext context = (ClientContext) key.attachment();
        context.updateLastAccessedTime();

        SocketChannel client = (SocketChannel) key.channel();
        ByteBuffer buffer = ByteBuffer.allocate(8192);

        try {
            int r = client.read(buffer);
            if (r == -1) {
                closeConnection(key);
                return;
            }

            if (r > 0) {
                buffer.flip();
                while (context.getParser().parse(buffer)) {
                    // Request fully parsed
                    // Determine correct server based on Host header for virtual hosting
                    http.Request req = context.getParser().getRequest();
                    String hostVal = req.getHeader("Host");
                    if (hostVal != null) {
                        String hostname = hostVal.split(":")[0];
                        Server specificServer = hostMap.get(hostname);
                        if (specificServer != null) {
                            // Future: Update context server reference here if vhosts are fully implemented
                        }
                    }

                    context.processRequest();
                    context.getParser().reset(); // Reset parser for next request (keep-alive)
                    client.register(selector, SelectionKey.OP_WRITE, context);
                }
            }
        } catch (http.HttpError e) {
            System.err.println("HTTP Error: " + e.getStatusCode() + " - " + e.getMessage());
            try {
                context.sendError(e.getStatusCode(), e.getMessage(), e.getExtraDetail());
                client.register(selector, SelectionKey.OP_WRITE, context);
            } catch (ClosedChannelException ex) {
                closeConnection(key);
            }
        } catch (Exception e) {
            System.err.println("Internal Server Error: " + e.getMessage());
            e.printStackTrace();
            try {
                context.sendError(500, "Internal Server Error", e.getMessage());
                client.register(selector, SelectionKey.OP_WRITE, context);
            } catch (ClosedChannelException ex) {
                closeConnection(key);
            }
        }
    }

    private void write(SelectionKey key) {
        ClientContext context = (ClientContext) key.attachment();
        context.updateLastAccessedTime();

        try {
            if (context.hasPendingResponses()) {
                ResponseWriter writer = context.getCurrentResponseWriter();
                boolean done = writer.write(context.getChannel());

                if (done) {
                    context.removeCurrentResponseWriter(); // Remove finished writer

                    if (context.hasPendingResponses()) {
                        // More responses to write (pipelining), stay in OP_WRITE
                        context.getChannel().register(selector, SelectionKey.OP_WRITE, context);
                    } else {
                        // All responses sent. Switch back to OP_READ for Keep-Alive.
                        context.getChannel().register(selector, SelectionKey.OP_READ, context);
                    }
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
            closeConnection(key);
        }
    }

    private void checkTimeouts() {
        long now = System.currentTimeMillis();
        for (SelectionKey key : selector.keys()) {
            if (key.isValid() && key.attachment() instanceof ClientContext) {
                ClientContext ctx = (ClientContext) key.attachment();
                if (now - ctx.getLastAccessedTime() > connectionTimeoutMs) {
                    System.out.println("Timing out connection: " + ctx.getChannel());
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
