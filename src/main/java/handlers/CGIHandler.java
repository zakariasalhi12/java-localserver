package handlers;

import config.RouteConfig;
import http.HttpHandler;
import http.Request;
import http.Response;
import server.ResponseTask;

import java.nio.channels.SocketChannel;
import java.util.Queue;

public class CGIHandler implements HttpHandler {

    private final RouteConfig config;
    private final HttpHandler fallbackHandler;

    public CGIHandler(RouteConfig config, HttpHandler fallbackHandler) {
        this.config = config;
    }

    public void handleAsync(Request req, SocketChannel client, Queue<ResponseTask> responseQueue) {
        CGIRequestTask task = new CGIRequestTask(req, client, responseQueue, config);
        new Thread(task).start();
    }

    @Override
    public void handle(Request request, Response response) {
        throw new UnsupportedOperationException("Use handleAsync for non-blocking CGI");
    }
}
