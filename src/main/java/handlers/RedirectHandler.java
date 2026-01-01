package handlers;

import config.RouteConfig;
import http.HttpHandler;
import http.Request;
import http.Response;
import java.io.IOException;

public class RedirectHandler implements HttpHandler {
    private final RouteConfig config;

    public RedirectHandler(RouteConfig config) {
        this.config = config;
    }

    @Override
    public void handle(Request request, Response response) throws IOException {
        int code = config.getRedirectCode();
        String target = config.getRedirectTarget();
        
        // Simple mapping: 3xx codes. 
        // 301, 302, 303, 307, 308.
        if (code < 300 || code >= 400) {
            code = 302; // Default to Found if invalid
        }
        
        response.setStatus(code);
        response.setHeader("Location", target);
        response.setBody(new byte[0]);
    }
}
