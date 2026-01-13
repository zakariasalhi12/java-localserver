package server;

import config.RouteConfig;
import http.Request;
import http.Session;
import http.SessionManager;
import http.parser.RequestParser;
import ResponseWriter.ResponseWriter;
import ResponseWriter.FileResponseWriter;
import ResponseWriter.CGIResponseWriter;
import ResponseWriter.MemoryResponseWriter;
import ResponseWriter.AbstractResponseWriter;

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
    private final SessionManager sessionManager;
    private Session currentSession;
    private String closingState;

    public ClientContext(SocketChannel channel, RequestParser.BodySizeResolver bodySizeResolver, Server server, SessionManager sessionManager) {
        this.channel = channel;
        this.parser = new RequestParser(bodySizeResolver);
        this.lastAccessedTime = System.currentTimeMillis();
        this.server = server;
        this.sessionManager = sessionManager;
    }

    public SessionManager getSessionManager() {
        return sessionManager;
    }

    public void setClosingState(String closingState) {
        this.closingState = closingState;
    }

    public String getClosingState() {
        return closingState;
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
            
            // Handle session management
            handleSession(req);
            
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
                setSessionCookie(mrw);
                return;
            }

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

            ResponseWriter writer;
            if (isCgi) {
                System.out.println("DEBUG: Creating CGIResponseWriter");
                writer = CGIResponseWriter.create(req, config);
            } else {
                System.out.println("DEBUG: Creating FileResponseWriter");
                writer = FileResponseWriter.create(req, config);
            }
            
            setSessionCookie(writer);
            addResponseWriter(writer);
        } catch (http.HttpError e) {
            sendError(e.getStatusCode(), e.getMessage(), e.getExtraDetail());
        }
    }

    private void handleSession(Request req) {
        String sessionCookieName = sessionManager.getSessionCookieName();
        String sessionId = req.getCookie(sessionCookieName);
        
        if (sessionId != null && !sessionId.isEmpty()) {
            currentSession = sessionManager.getSession(sessionId);
        }
        
        if (currentSession == null) {
            currentSession = sessionManager.createSession();
        }
    }

    private void setSessionCookie(ResponseWriter writer) {
        if (currentSession != null && writer instanceof AbstractResponseWriter) {
            AbstractResponseWriter arw = (AbstractResponseWriter) writer;
            arw.setCookie(sessionManager.getSessionCookieName(), currentSession.getSessionId());
        }
    }

    public Session getCurrentSession() {
        return currentSession;
    }

    public void sendError(int statusCode, String defaultMessage) {
        sendError(statusCode, defaultMessage, null);
    }

    public void sendError(int statusCode, String defaultMessage, String extraDetail) {
        String errorPagePath = null;
        if (server.getErrorPages() != null) {
            errorPagePath = server.getErrorPages().get(statusCode);
        }

        ResponseWriter errorWriter;
        if (errorPagePath != null) {
            Path path = Paths.get(errorPagePath);
            if (java.nio.file.Files.exists(path)) {
                try {
                    Request req = parser.getRequest();
                    FileResponseWriter frw = new FileResponseWriter(path, req);
                    frw.setStatus(statusCode);
                    frw.setRequest(req);
                    errorWriter = frw;
                } catch (IOException e) {
                    errorWriter = new MemoryResponseWriter(
                            http.DefaultErrorPages.getDefault(statusCode, extraDetail).getBytes(), statusCode);
                }
            } else {
                errorWriter = new MemoryResponseWriter(
                        http.DefaultErrorPages.getDefault(statusCode, extraDetail).getBytes(), statusCode);
            }
        } else {
            errorWriter = new MemoryResponseWriter(
                    http.DefaultErrorPages.getDefault(statusCode, extraDetail).getBytes(), statusCode);
        }
        
        setSessionCookie(errorWriter);
        addResponseWriter(errorWriter);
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
