package server;

import config.RouteConfig;
import http.Request;
import http.parser.RequestParser;
import ResponseWriter.ResponseWriter;
import ResponseWriter.FileResponseWriter;
import ResponseWriter.CGIResponseWriter;
import ResponseWriter.MemoryResponseWriter;

import java.io.IOException;
import java.nio.channels.SocketChannel;
import java.nio.file.Path;
import java.nio.file.Paths;

public class ClientContext {
    private final SocketChannel channel;
    private final RequestParser parser;
    private final java.util.Queue<ResponseWriter> responseQueue = new java.util.LinkedList<>();
    private Server server; // Reference to server to access Router
    private long lastAccessedTime;

    public ClientContext(SocketChannel channel, RequestParser.BodySizeResolver bodySizeResolver, Server server) {
        this.channel = channel;
        this.parser = new RequestParser(bodySizeResolver);
        this.lastAccessedTime = System.currentTimeMillis();
        this.server = server;
    }

    public void setServer(Server server) {
        this.server = server;
    }

    public SocketChannel getChannel() {
        return channel;
    }

    public RequestParser getParser() {
        return parser;
    }

    public ResponseWriter getCurrentResponseWriter() {
        return responseQueue.peek();
    }

    public void addResponseWriter(ResponseWriter responseWriter) {
        this.responseQueue.add(responseWriter);
    }

    public boolean hasPendingResponses() {
        return !responseQueue.isEmpty();
    }

    public void removeCurrentResponseWriter() {
        responseQueue.poll();
    }

    public long getLastAccessedTime() {
        return lastAccessedTime;
    }

    public void updateLastAccessedTime() {
        this.lastAccessedTime = System.currentTimeMillis();
    }

    public void reset() {
        this.parser.reset();
    }

    public void processRequest() throws IOException {
        try {
            Request req = parser.getRequest();
            
            RouteConfig config = server.getRouter().getRouteConfig(req.getPath());
            System.out.println("DEBUG: Processing request for " + req.getPath() + " matched route: "
                    + (config != null ? config.getPath() : "null"));

            if (config == null) {
                sendError(404, "Not Found");
                return;
            }

            // Check methods
            if (!config.getMethods().contains(req.getMethod())) {
                sendError(405, "Method Not Allowed");
                return;
            }

            if (config.isRedirect()) {
                MemoryResponseWriter mrw = new MemoryResponseWriter("Moved Permanently".getBytes(), 301);
                mrw.setHeader("Location", config.getRedirectTarget());
                addResponseWriter(mrw);
                return;
            }

            // Detect if the request matches a configured CGI extension
            boolean isCgi = false;
            if (config.getCgiHandlers() != null && !config.getCgiHandlers().isEmpty()) {
                String path = req.getPath();
                for (String ext : config.getCgiHandlers().keySet()) {
                    if (path.endsWith(ext)) {
                        isCgi = true;
                        break;
                    }
                }
            }

            if (isCgi) {
                System.out.println("DEBUG: Creating CGIResponseWriter");
                addResponseWriter(CGIResponseWriter.create(req, config));
            } else {
                System.out.println("DEBUG: Creating FileResponseWriter");
                addResponseWriter(FileResponseWriter.create(req, config));
            }
        } catch (http.HttpError e) {
            sendError(e.getStatusCode(), e.getMessage(), e.getExtraDetail());
        }
    }

    public void sendError(int statusCode, String defaultMessage) {
        sendError(statusCode, defaultMessage, null);
    }

    public void sendError(int statusCode, String defaultMessage, String extraDetail) {
        String errorPagePath = null;
        if (server.getErrorPages() != null) {
            errorPagePath = server.getErrorPages().get(statusCode);
        }

        if (errorPagePath != null) {
            Path path = Paths.get(errorPagePath);
            if (java.nio.file.Files.exists(path)) {
                try {
                    Request req = parser.getRequest();
                    FileResponseWriter frw = new FileResponseWriter(path, req);
                    frw.setStatus(statusCode);
                    // The error response doesn't necessarily need access to the ORIGINAL request body,
                    // but if it did, it has it via req.
                    // However, we should ensure the ORIGINAL request body (that caused error) is eventually cleaned up.
                    // Since we are sending a NEW response (error), the "current" response writer is this one.
                    // The original "processing" is aborted.
                    // The "req" is still in parser.
                    // parser.reset() cleans up PARTIAL body reader.
                    // If parser.getRequest() returns a request, it owns the body.
                    // We must ensure that request is cleaned up.
                    // If we pass it to FileResponseWriter, and FileResponseWriter cleans it up, good.
                    frw.setRequest(req);
                    addResponseWriter(frw);

                    return;
                } catch (IOException e) {
                    addResponseWriter(new MemoryResponseWriter(
                            http.DefaultErrorPages.getDefault(statusCode, extraDetail).getBytes(), statusCode));
                }
            }
        }

        addResponseWriter(new MemoryResponseWriter(
                http.DefaultErrorPages.getDefault(statusCode, extraDetail).getBytes(), statusCode));
    }
    
    public void cleanup() {
        if (parser != null) {
            parser.cleanup();
        }
        while (!responseQueue.isEmpty()) {
            ResponseWriter rw = responseQueue.poll();
            rw.cleanup();
        }
    }
}
