package http;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

public class Router {
    private Map<String, HttpHandler> routes = new HashMap<>();

    public void addRoute(String path, HttpHandler handler) {
        routes.put(path, handler);
    }

    public HttpHandler getHandler(String path) {
        // Exact match
        if (routes.containsKey(path)) {
            return routes.get(path);
        }
        
        // Longest Prefix Match
        String bestMatch = null;
        for (String routePath : routes.keySet()) {
            // System.out.println("route1:  " + routePath + "\n vs path:  " + path);
            if (path.startsWith(routePath)) {
                if (bestMatch == null || routePath.length() > bestMatch.length()) {
                    bestMatch = routePath;
                }
            }
        }
        
        if (bestMatch != null) {
            return routes.get(bestMatch);
        }

        return new NotFoundHandler();
    }

    // Default 404 handler
    public static class NotFoundHandler implements HttpHandler {
        @Override
        public void handle(Request request, Response response) {
            String message = "404 Not Found";
            response.setBody(ByteBuffer.wrap(message.getBytes()));
            response.setStatus(404);
            response.setHeader("Content-Type", "text/plain");
        }
    }
}
