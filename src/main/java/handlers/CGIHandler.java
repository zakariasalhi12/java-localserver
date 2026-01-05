package handlers;

import config.RouteConfig;
import http.HttpHandler;
import http.Request;
import http.Response;
import server.ResponseTask;

import java.nio.channels.SocketChannel;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Queue;

public class CGIHandler implements HttpHandler {

    private final RouteConfig config;
    private final HttpHandler fallbackHandler;

    public CGIHandler(RouteConfig config, HttpHandler fallbackHandler) {
        this.config = config;
        this.fallbackHandler = fallbackHandler;
    }

    public boolean shouldHandleAsync(Request req) {
        String reqPath = req.getPath();
        String routePath = config.getPath();
        
        String relativePath = reqPath.startsWith(routePath) ? reqPath.substring(routePath.length()) : reqPath;
        if (relativePath.startsWith("/")) relativePath = relativePath.substring(1);
        
        Path scriptPath = Paths.get(config.getRoot(), relativePath);
        
        String extension = "";
        int i = scriptPath.toString().lastIndexOf('.');
        if (i > 0) {
            extension = scriptPath.toString().substring(i);
        }
        
        return config.getCgiHandlers().containsKey(extension);
    }

    public void handleAsync(Request req, SocketChannel client, Queue<ResponseTask> responseQueue) {
        CGIRequestTask task = new CGIRequestTask(req, client, responseQueue, config, fallbackHandler);
        new Thread(task).start();
    }

    @Override
    public void handle(Request request, Response response) throws java.io.IOException {
        if (shouldHandleAsync(request)) {
            throw new UnsupportedOperationException("Use handleAsync for non-blocking CGI");
        }
        if (fallbackHandler != null) {
            fallbackHandler.handle(request, response);
        } else {
            response.setStatus(403);
        }
    }
}
