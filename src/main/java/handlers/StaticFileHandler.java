package handlers;

import config.RouteConfig;
import http.HttpHandler;
import http.HttpMethod;
import http.Request;
import http.Response;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.ByteBuffer;

public class StaticFileHandler implements HttpHandler {
    private final RouteConfig config;

    public StaticFileHandler(RouteConfig config) {
        this.config = config;
    }

    @Override
    public void handle(Request request, Response response) throws IOException {
        // Enforce allowed methods
        if (config.getMethods() != null && !config.getMethods().isEmpty()) {
            // HttpMethod enum expected, but request stores String or Enum?
            // Request stores HttpMethod.
            if (!config.getMethods().contains(request.getMethod())) {
                response.setStatus(405); // Method Not Allowed
                response.setBody("Method Not Allowed".getBytes());
                return;
            }
        }

        // Resolve Path
        // Request path: /upload/image.png
        // Route path: /upload
        // Root: ./uploads
        // Result: ./uploads/image.png
        
        String reqPath = request.getPath(); // e.g., /upload/foo.txt
        String routePath = config.getPath(); // e.g., /upload
        
        // Relativize
        String relativePath = reqPath;
        if (reqPath.startsWith(routePath)) {
            relativePath = reqPath.substring(routePath.length());
        }
        
        // Prevent directory traversal
        if (relativePath.contains("..")) {
            response.setStatus(403);
            return;
        }

        // Combine with root
        String rootDir = config.getRoot();
        if (rootDir == null) rootDir = "."; // Default?
        
        Path filePath = Paths.get(rootDir, relativePath);
        
        if (Files.isDirectory(filePath)) {
             // Handle Directory logic (only for GET usually, or POST/DELETE on folder?)
             // For POST, maybe create file inside? For now, keep existing logic for index resolution.
             boolean foundIndex = false;
             if (config.getIndexFiles() != null) {
                 for (String indexParams : config.getIndexFiles()) {
                     Path indexPath = filePath.resolve(indexParams);
                     if (Files.exists(indexPath) && !Files.isDirectory(indexPath)) {
                          filePath = indexPath;
                          foundIndex = true;
                          break;
                     }
                 }
             }
             
             if (!foundIndex && request.getMethod() == HttpMethod.GET) {
                 if (config.isAutoIndex()) {
                     response.setStatus(200);
                     response.setBody("Directory Listing Not Implemented Yet".getBytes());
                     return;
                 } else {
                     response.setStatus(403);
                     return;
                 }
             }
             // If POST/DELETE on directory without index found, we might want to fail or proceed?
             // Usually DELETE folder requires recursive or specific handling.
             // Let's assume user targets specific files for POST/DELETE mostly.
             // If POST to dir, maybe store with random name? 
             // Simplification: Require filename in path for POST/DELETE.
         }

        switch (request.getMethod()) {
            case GET:
                if (Files.exists(filePath) && !Files.isDirectory(filePath)) {
                    byte[] content = Files.readAllBytes(filePath);
                    response.setStatus(200);
                    response.setBody(content);
                } else {
                    response.setStatus(404);
                    // response.setBody("File Not Found".getBytes()); handled by error pages (future) or custom body
                }
                break;
                
            case POST:
                // Simple Upload: Overwrite/Create file with body content
                // Parent dir must exist? 
                if (!Files.exists(filePath.getParent())) {
                    try {
                        Files.createDirectories(filePath.getParent());
                    } catch (IOException e) {
                        response.setStatus(500);
                        return;
                    }
                }
                
                Files.write(filePath, request.getBody());
                response.setStatus(201); // Created
                response.setBody("File Created".getBytes());
                break;
                
            case DELETE:
                if (Files.exists(filePath)) {
                    if (Files.isDirectory(filePath)) {
                        response.setStatus(403); // Don't allow directory delete for safety yet
                        response.setBody("Cannot delete directory".getBytes());
                    } else {
                        Files.delete(filePath);
                        response.setStatus(204); // No Content
                    }
                } else {
                    response.setStatus(404);
                }
                break;
                
            default:
                response.setStatus(405);
                break;
        }
    }
}
