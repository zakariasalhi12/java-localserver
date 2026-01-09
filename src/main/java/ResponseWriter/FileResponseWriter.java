package ResponseWriter;

import http.HttpMethod;
import http.Request;
import config.RouteConfig;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.ByteChannel;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

public class FileResponseWriter extends AbstractResponseWriter {
    private final Path filePath;
    private FileChannel fileChannel;
    private long position = 0;
    private long fileSize;
    private long bytesToServe;
    private long startRange = 0;
    private long endRange;

    public FileResponseWriter(Path filePath, Request request) throws IOException {
        this.filePath = filePath;
        fileChannel = FileChannel.open(filePath, StandardOpenOption.READ);
        fileSize = fileChannel.size();

        // Default to full file
        this.startRange = 0;
        this.endRange = fileSize - 1;
        this.bytesToServe = fileSize;

        // Parse Range Header
        String rangeHeader = request.getHeader("Range");
        if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
            String[] parts = rangeHeader.substring(6).split("-");
            try {
                if (parts.length > 0 && !parts[0].isEmpty()) {
                    this.startRange = Long.parseLong(parts[0]);
                }
                if (parts.length > 1 && !parts[1].isEmpty()) {
                    this.endRange = Long.parseLong(parts[1]);
                }

                // Sanity check
                if (startRange < 0)
                    startRange = 0;
                if (endRange >= fileSize)
                    endRange = fileSize - 1;

                if (startRange <= endRange) {
                    this.status = 206; // Partial Content
                    this.position = startRange;
                    this.bytesToServe = endRange - startRange + 1;

                    setHeader("Content-Range", "bytes " + startRange + "-" + endRange + "/" + fileSize);
                } else {
                    // Invalid range, ignore and serve full
                    this.startRange = 0;
                    this.endRange = fileSize - 1;
                    this.bytesToServe = fileSize;
                    this.position = 0;
                    this.status = 200;
                }
            } catch (NumberFormatException e) {
                // Ignore invalid
            }
        } else {
            this.status = 200;
        }

        setHeader("Content-Length", String.valueOf(bytesToServe));
        setHeader("Content-Type", guessContentType(filePath));

        // Enable Accept-Ranges
        setHeader("Accept-Ranges", "bytes");
    }

    private String guessContentType(Path file) {
        String name = file.getFileName().toString();
        if (name.endsWith(".html") || name.endsWith(".htm"))
            return "text/html";
        if (name.endsWith(".css"))
            return "text/css";
        if (name.endsWith(".js"))
            return "application/javascript";
        if (name.endsWith(".png"))
            return "image/png";
        if (name.endsWith(".jpg") || name.endsWith(".jpeg"))
            return "image/jpeg";
        if (name.endsWith(".mp4"))
            return "video/mp4";
        return "application/octet-stream";
    }

    public static ResponseWriter create(Request request, RouteConfig config) throws IOException {
        if (config.getMethods() != null && !config.getMethods().isEmpty()) {
            if (!config.getMethods().contains(request.getMethod())) {
                return new MemoryResponseWriter("Method Not Allowed".getBytes(), 405);
            }
        }

        String reqPath = request.getPath();
        String routePath = config.getPath();
        String relativePath = reqPath;

        if (reqPath.startsWith(routePath)) {
            relativePath = reqPath.substring(routePath.length());
        }

        try {
            relativePath = java.net.URLDecoder.decode(relativePath, java.nio.charset.StandardCharsets.UTF_8.name());
        } catch (IllegalArgumentException | java.io.UnsupportedEncodingException e) {
            return new MemoryResponseWriter("Bad Request".getBytes(), 400);
        }

        if (relativePath.indexOf('\0') != -1) {
            return new MemoryResponseWriter("Bad Request".getBytes(), 400);
        }

        String rootDir = config.getRoot();
        if (rootDir.isEmpty()) {
            return new MemoryResponseWriter("Server Error".getBytes(), 500);
        }

        Path filePath;
        try {
            while (relativePath.startsWith("/")) {
                relativePath = relativePath.substring(1);
            }
            Path rootPath = Paths.get(rootDir).toAbsolutePath().normalize();
            Path resolvedPath = rootPath.resolve(relativePath).normalize();
            if (!resolvedPath.startsWith(rootPath)) {
                throw new SecurityException("Directory traversal attempt");
            }
            filePath = resolvedPath;
        } catch (SecurityException e) {
            return new MemoryResponseWriter("Forbidden".getBytes(), 403);
        }

        if (Files.isDirectory(filePath)) {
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
                    // Generate directory listing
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
                    return new MemoryResponseWriter(listing.toString().getBytes(), 200);
                } else {
                    return new MemoryResponseWriter("Forbidden".getBytes(), 403);
                }
            }
        }

        switch (request.getMethod()) {
            case GET:
                if (Files.exists(filePath) && !Files.isDirectory(filePath)) {
                    return new FileResponseWriter(filePath, request);
                } else {
                    return new MemoryResponseWriter("Not Found".getBytes(), 404);
                }
            case POST:
                // Handle Upload logic from StaticFileHandler
                if (!request.getParts().isEmpty()) {
                    if (Files.exists(filePath) && !Files.isDirectory(filePath)) {
                        return new MemoryResponseWriter("Conflict".getBytes(), 409);
                    }
                    if (!Files.exists(filePath)) {
                        Files.createDirectories(filePath);
                    }
                    int count = 0;
                    StringBuilder msg = new StringBuilder("Files Created:\n");
                    for (http.MultiPart part : request.getParts()) {
                        String fname = part.getFilename();
                        if (fname != null && !fname.isEmpty()) {
                            if (fname.contains("..") || fname.contains("/") || fname.contains("\\"))
                                continue;
                            Path targetFile = filePath.resolve(fname);
                            Files.write(targetFile, part.getBody());
                            msg.append(fname).append("\n");
                            count++;
                        }
                    }
                    if (count > 0)
                        return new MemoryResponseWriter(msg.toString().getBytes(), 201);
                    else
                        return new MemoryResponseWriter("No files".getBytes(), 200);
                } else {
                    if (!Files.exists(filePath.getParent())) {
                        Files.createDirectories(filePath.getParent());
                    }
                    Files.write(filePath, request.getBody());
                    return new MemoryResponseWriter("Created".getBytes(), 201);
                }
            case DELETE:
                if (Files.exists(filePath)) {
                    if (Files.isDirectory(filePath)) {
                        return new MemoryResponseWriter("Forbidden".getBytes(), 403);
                    } else {
                        Files.delete(filePath);
                        return new MemoryResponseWriter("No Content".getBytes(), 204);
                    }
                } else {
                    return new MemoryResponseWriter("Not Found".getBytes(), 404);
                }
            default:
                return new MemoryResponseWriter("Method Not Allowed".getBytes(), 405);
        }
    }

    private static String escapeHtml(String s) {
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

    @Override
    public boolean write(ByteChannel channel) throws IOException {
        if (!headersWritten) {
            if (!writeHeaders(channel)) {
                return false;
            }
        }

        if (bytesToServe <= 0)
            return true; // Transfer complete

        // Determine request byte count relative to current position
        long count = endRange - position + 1;
        if (count <= 0)
            return true;

        // Efficiently transfer bytes directly from file channel to socket channel
        // This utilizes sendfile() on Linux for zero-copy performance where possible
        long transferred = fileChannel.transferTo(position, count, channel);

        position += transferred;

        // Return true only when we have served up to the endRange
        return position > endRange;
    }
}
