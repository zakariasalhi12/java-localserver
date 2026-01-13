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
import http.SessionManager;

public class BootstrapApp {
    private final AppConfig config;
    private Selector selector;
    private final List<Server> servers = new ArrayList<>();
    private final Map<String, Server> hostMap = new HashMap<>(); // host -> Server
    private Server defaultServer;
    private final SessionManager sessionManager;

    // Connection tracking for timeouts
    private final long connectionTimeoutMs = 30000; // 30s timeout

    public BootstrapApp(AppConfig config) {
        this.config = config;
        this.sessionManager = new SessionManager();
    }

    public SessionManager getSessionManager() {
        return sessionManager;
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
                    validErrorPages, sc.getIsDefault(), sc.getPorts());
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

        // Get the local port this connection was accepted on
        int localPort = ((InetSocketAddress) client.getLocalAddress()).getPort();

        // BodySizeResolver that matches both host and port strictly
        http.parser.RequestParser.BodySizeResolver resolver = (host) -> {
            // Try to find a server with matching host and port
            for (Server server : servers) {
                if (server.getServerName().equalsIgnoreCase(host) && server.getPorts().contains(localPort)) {
                    return server.getClientMaxBodySize();
                }
            }
            // If no strict match, fallback to default server if it listens on this port
            if (defaultServer != null && defaultServer.getPorts().contains(localPort)) {
                return defaultServer.getClientMaxBodySize();
            }
            // As a last resort, pick any server listening on this port
            for (Server server : servers) {
                if (server.getPorts().contains(localPort)) {
                    return server.getClientMaxBodySize();
                }
            }
            // Fallback to 1MB if nothing matches
            return 1_048_576;
        };

        // Find the initial server for this connection (by port)
        Server initialServer = null;
        for (Server server : servers) {
            if (server.getPorts().contains(localPort)) {
                initialServer = server;
                break;
            }
        }
        if (initialServer == null) {
            initialServer = defaultServer;
        }

        ClientContext context = new ClientContext(client, resolver, initialServer, sessionManager);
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
                    context.setClosingState(req.getHeader("Connection").toLowerCase());
                    String hostVal = req.getHeader("Host");
                    if (hostVal != null) {
                        String hostname = hostVal.split(":")[0];
                        int localPort = ((InetSocketAddress) client.getLocalAddress()).getPort();
                        boolean isfound = false;
                        // Try to find a precise match (Host + Port)
                        for (Server server : servers) {
                            if (server.getServerName().equalsIgnoreCase(hostname) &&
                                    server.getPorts().contains(localPort)) {
                                context.setServer(server);
                                isfound = true;
                                break;
                            }
                        }
                        if (!isfound)
                            context.setServer(defaultServer);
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
                boolean done = false;
                try {
                    done = writer.write(context.getChannel());
                } catch (http.HttpError e) {
                    System.err.println("Error during write: " + e.getMessage());
                    // If headers not written, we can send error page
                    if (!writer.isHeadersWritten()) {
                        context.removeCurrentResponseWriter();
                        context.sendError(e.getStatusCode(), e.getMessage(), e.getExtraDetail());
                        // Stay in OP_WRITE to send the new error response
                        context.getChannel().register(selector, SelectionKey.OP_WRITE, context);
                        return;
                    } else {
                        // Headers already sent, can't clearly report HTTP error. Close connection.
                        throw e;
                    }
                }

                if (done) {
                    context.removeCurrentResponseWriter(); // Remove finished writer

                    String closingState = context.getClosingState();

                    System.out.println("Closing state: " + closingState);
                    if (closingState != null && closingState.equals("close")) {
                        closeConnection(key);
                        return;
                    }


                    if (context.hasPendingResponses()) {
                        // More responses to write (pipelining), stay in OP_WRITE
                        context.getChannel().register(selector, SelectionKey.OP_WRITE, context);
                    } else {
                        // All responses sent. Switch back to OP_READ for Keep-Alive.
                        context.getChannel().register(selector, SelectionKey.OP_READ, context);
                    }
                }
            }
        } catch (IOException | http.HttpError e) {
            String msg = e.getMessage();
            if (msg != null && (msg.contains("Broken pipe") || msg.contains("Connection reset"))) {
                 System.out.println("Client disconnected (" + msg + ") during write.");
            } else {
                 e.printStackTrace();
            }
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
