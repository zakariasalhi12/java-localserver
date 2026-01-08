package server;

import config.AppConfig;
import config.ConfigValidator;
import http.Response;
import http.context.ConnectionContext;
import http.HttpHandler;
import http.Request;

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
                    validErrorPages);
            addServer(logicalServer);

            // Register Routes from Config
            if (sc.getRoutes() != null) {
                for (config.RouteConfig route : sc.getRoutes()) {
                    if (route.isRedirect()) {
                        logicalServer.getRouter().addRoute(route.getPath(), new handlers.RedirectHandler(route));
                    } else if (route.getCgiHandlers() != null && !route.getCgiHandlers().isEmpty()) {
                        logicalServer.getRouter().addRoute(route.getPath(),
                                new handlers.CGIHandler(route, new handlers.StaticFileHandler(route)));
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
                } else if (key.isWritable()) {
                    ConnectionContext ctx = (ConnectionContext) key.attachment();
                    write(ctx);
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

        // ConnectionHandler handler = new ConnectionHandler(client, resolver);
        ConnectionContext ctx = new ConnectionContext(client, key, resolver);

        SelectionKey clientKey = client.register(selector, SelectionKey.OP_READ, ctx);
        ctx.key = clientKey;
        System.out.println("Accepted: " + client.getRemoteAddress());
    }

    private void read(SelectionKey key) {
        ConnectionContext ctx = (ConnectionContext) key.attachment();
        SocketChannel client = ctx.channel;

        if (ctx.phase != ConnectionContext.Phase.READING) {
            return;
        }

        ByteBuffer buffer = ByteBuffer.allocate(8192);

        try {
            int r = client.read(buffer);
            if (r == -1) {
                close(ctx);
                return;
            }

            buffer.flip();

            if (ctx.requestParser.parse(buffer)) {
                ctx.request = ctx.requestParser.getRequest();
                dispatch(ctx); // ← IMPORTANT
            }

        } catch (Exception e) {
            sendError(client, 400, null);
            close(ctx);
        }
    }

    private void close(ConnectionContext ctx) {
        try {
            ctx.phase = ConnectionContext.Phase.CLOSED;

            if (ctx.key != null) {
                ctx.key.cancel();
            }

            if (ctx.channel != null && ctx.channel.isOpen()) {
                ctx.channel.close();
            }
        } catch (IOException e) {
            // Ignore – socket already dead
        }
    }

    private void dispatch(ConnectionContext ctx) throws IOException {

        Request req = ctx.request;
        Server server = resolveServer(req);

        if (server == null) {
            sendError(ctx.channel, 500, null);
            close(ctx);
            return;
        }

        HttpHandler handler = server.getRouter().getHandler(req.getPath());

        Response res = new Response();
        handler.handle(req, res);

        if (res.isStreaming()) {
            ctx.responseWriter = res.getWriter();
            ctx.phase = ConnectionContext.Phase.WRITING;
            ctx.key.interestOps(SelectionKey.OP_WRITE);
        } else {
            ctx.channel.write(ByteBuffer.wrap(res.toBytes()));
            afterResponse(ctx);
        }
    }

    private void write(ConnectionContext ctx) throws IOException {

        if (ctx.phase != ConnectionContext.Phase.WRITING) {
            return;
        }

        if (ctx.responseWriter.write(ctx.channel)) {
            // Finished streaming
            ctx.responseWriter = null;
            afterResponse(ctx);
        }
    }

    private void afterResponse(ConnectionContext ctx) {
        String conn = ctx.request.getHeader("Connection");

        boolean keepAlive = conn == null || !"close".equalsIgnoreCase(conn);

        if (keepAlive) {
            ctx.requestParser.reset();
            ctx.request = null;
            ctx.phase = ConnectionContext.Phase.READING;
            ctx.key.interestOps(SelectionKey.OP_READ);
        } else {
            close(ctx);
        }
    }

    private Server resolveServer(Request req) {

        String hostHeader = req.getHeader("Host");
        String hostname = hostHeader != null ? hostHeader.split(":")[0] : "";

        Server server = hostMap.getOrDefault(hostname, defaultServer);

        if (server == null && !hostMap.isEmpty()) {
            // Fallback to first configured server
            server = hostMap.values().iterator().next();
        }

        return server;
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
            if (handler instanceof handlers.CGIHandler && ((handlers.CGIHandler) handler).shouldHandleAsync(req)) {
                ((handlers.CGIHandler) handler).handleAsync(req, client, responseQueue);
            } else {
                Response res = new Response();
                handler.handle(req, res);
                if (res.getStatus() >= 400 && res.getBody().length == 0) {
                    sendError(client, res.getStatus(), server);
                    return;
                }
                client.write(ByteBuffer.wrap(res.toBytes()));
            }

        } else {
            // No server found at all?
            sendError(client, 500, null);
        }
    }

    private void sendError(SocketChannel client, int statusCode, Server server) {
        String body = null;
        if (server != null && server.getErrorPages().containsKey(statusCode)) {
            try {
                body = new String(java.nio.file.Files
                        .readAllBytes(java.nio.file.Paths.get(server.getErrorPages().get(statusCode))));
            } catch (IOException e) {
                System.err.println("Failed to read error page for " + statusCode + ": " + e.getMessage());
            }
        }

        if (body == null) {
            body = http.DefaultErrorPages.getDefault(statusCode);
        }

        String response = "HTTP/1.1 " + statusCode + " Error\r\n" +
                "Content-Type: text/html\r\n" +
                "Content-Length: " + body.getBytes().length + "\r\n" +
                "Connection: close\r\n" +
                "\r\n" +
                body;
        try {
            client.write(ByteBuffer.wrap(response.getBytes()));
        } catch (IOException e) {
            // ignore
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
