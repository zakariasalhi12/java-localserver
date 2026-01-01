package handlers;

import http.HttpHandler;
import http.Request;
import http.Response;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public class ErrorHandler implements HttpHandler {
    private final int errorCode;
    private final String errorPagePath;

    public ErrorHandler(int errorCode, String errorPagePath) {
        this.errorCode = errorCode;
        this.errorPagePath = errorPagePath;
    }

    @Override
    public void handle(Request request, Response response) throws IOException {
        response.setStatus(errorCode);
        
        if (errorPagePath != null) {
            Path path = Paths.get(errorPagePath);
            if (Files.exists(path)) {
                response.setBody(Files.readAllBytes(path));
                response.setHeader("Content-Type", "text/html");
                return;
            }
        }
        
        // Fallback default body
        String msg = "<h1>" + errorCode + " Error</h1>";
        response.setBody(msg.getBytes());
        response.setHeader("Content-Type", "text/html");
    }
}
