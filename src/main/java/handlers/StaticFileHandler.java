package handlers;

import config.RouteConfig;
import http.HttpHandler;
import http.HttpMethod;
import http.Request;
import http.Response;
import http.context.FileResponseWriter;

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
        if (config.getMethods() != null && !config.getMethods().isEmpty()) {

            if (!config.getMethods().contains(request.getMethod())) {
                response.setStatus(405); // Method Not Allowed
                return;
            }
        }

        String reqPath = request.getPath();
        String routePath = config.getPath();

        // Relativize
        String relativePath = reqPath;
        if (reqPath.startsWith(routePath)) {
            relativePath = reqPath.substring(routePath.length());
        }

        // Decode URL to handle encoded characters (e.g. %2e -> .)
        try {
            relativePath = java.net.URLDecoder.decode(relativePath, java.nio.charset.StandardCharsets.UTF_8.name());
        } catch (IllegalArgumentException | java.io.UnsupportedEncodingException e) {
            response.setStatus(400); // Bad Request
            return;
        }

        // Sanitize
        if (relativePath.indexOf('\0') != -1) {
            response.setStatus(400);
            return;
        }

        // Combine with root
        String rootDir = config.getRoot();
        if (rootDir.isEmpty()) {
            response.setStatus(500); // Bad Request
            return;
        }

        Path filePath = null;
        try {
            // Remove leading slashes to prevent absolute path injection via Path.resolve
            // And to ensure we join relative to root properly after decoding might have
            // introduced new dashes/dots
            while (relativePath.startsWith("/")) {
                relativePath = relativePath.substring(1);
            }

            filePath = resolveSafeRealPath(rootDir, relativePath);
        } catch (SecurityException e) {
            response.setStatus(403);
            return;
        }
        if (Files.isDirectory(filePath)) {
            // Handle Directory logic (only for GET usually, or POST/DELETE on folder?)
            // For POST, maybe create file inside? For now, keep existing logic for index
            // resolution.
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
                    StringBuilder listing = new StringBuilder("<html><body><ul>");
                    Files.list(filePath).forEach(p -> {
                        String name = p.getFileName().toString();
                        String escapedName = escapeHtml(name);
                        String path = request.getPath();
                        if (!path.endsWith("/")) {
                            path = path + "/";
                        }

                        listing.append("<li><a href=\"").append(path + escapedName).append("\">").append(escapedName)
                                .append("</a></li>");
                    });
                    listing.append("</ul></body></html>");
                    response.setBody(listing.toString().getBytes());
                    response.setStatus(200);
                    return;
                } else {
                    response.setStatus(403);
                    return;
                }
            } else {

            }
        }

        // If POST/DELETE on directory without index found, we might want to fail or
        // proceed?
        // Usually DELETE folder requires recursive or specific handling.
        // Let's assume user targets specific files for POST/DELETE mostly.
        // If POST to dir, maybe store with random name?
        // Simplification: Require filename in path for POST/DELETE.

        switch (request.getMethod()) {
            case GET:
                if (Files.exists(filePath) && !Files.isDirectory(filePath)) {
                    response.getHeaders().put("Content-Type",
                            java.util.Collections.singletonList(Files.probeContentType(filePath)));
                    response.getHeaders().put("Transfer-Encoding", java.util.Collections.singletonList("chunked"));
                    response.setStatus(200);
                    response.setWriter(new FileResponseWriter(filePath));
                } else {
                    response.setStatus(404);
                    // response.setBody("File Not Found".getBytes()); handled by error pages
                    // (future) or custom body
                }
                break;

            case POST:
                if (!request.getParts().isEmpty()) {
                    // Multipart Upload
                    // Treat reqPath/filePath as the target directory
                    if (Files.exists(filePath) && !Files.isDirectory(filePath)) {
                        response.setStatus(409); // Conflict: Cannot upload into a file
                        return;
                    }

                    if (!Files.exists(filePath)) {
                        try {
                            Files.createDirectories(filePath);
                        } catch (IOException e) {
                            response.setStatus(500);
                            return;
                        }
                    }

                    int count = 0;
                    StringBuilder msg = new StringBuilder("Files Created:\n");
                    for (http.MultiPart part : request.getParts()) {
                        String fname = part.getFilename();
                        if (fname != null && !fname.isEmpty()) {
                            // Basic sanitization
                            if (fname.contains("..") || fname.contains("/") || fname.contains("\\")) {
                                System.err.println("Skipping unsafe filename: " + fname);
                                continue;
                            }
                            Path targetFile = filePath.resolve(fname);
                            Files.write(targetFile, part.getBody());
                            msg.append(fname).append("\n");
                            count++;
                        }
                    }

                    if (count > 0) {
                        response.setStatus(201);
                        response.setBody(msg.toString().getBytes());
                    } else {
                        // maybe just text fields?
                        response.setStatus(200);
                        response.setBody("No files to save.".getBytes());
                    }

                } else {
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
                }
                break;
            case DELETE:
                if (Files.exists(filePath)) {
                    if (Files.isDirectory(filePath)) {
                        response.setStatus(403); // Don't allow directory delete for safety yet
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

    private String escapeHtml(String s) {
        if (s == null)
            return null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '<':
                    sb.append("&lt;");
                    break;
                case '>':
                    sb.append("&gt;");
                    break;
                case '&':
                    sb.append("&amp;");
                    break;
                case '"':
                    sb.append("&quot;");
                    break;
                case '\'':
                    sb.append("&#39;");
                    break;
                default:
                    sb.append(c);
            }
        }
        return sb.toString();
    }

    private Path resolveSafeRealPath(String rootDir, String relativePath) throws IOException {
        Path rootPath = Paths.get(rootDir).toAbsolutePath().normalize();

        Path resolvedPath = rootPath.resolve(relativePath).normalize();

        if (!resolvedPath.startsWith(rootPath)) {
            throw new SecurityException("Directory traversal attempt");
        }

        if (Files.exists(resolvedPath)) {
            Path realRoot = rootPath.toRealPath();
            Path realFile = resolvedPath.toRealPath();

            if (!realFile.startsWith(realRoot)) {
                throw new SecurityException("Symlink escape attempt");
            }
        }

        return resolvedPath;
    }

}
