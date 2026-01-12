package ResponseWriter;

import http.HttpMethod;
import http.Request;
import config.RouteConfig;
import java.io.IOException;
import java.nio.channels.ByteChannel;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;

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
        String rangeHeader = (request != null) ? request.getHeader("Range") : null;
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
                throw new http.HttpError(416, "Range Not Satisfiable");
            }
        } else {
            this.status = 200;
        }

        setHeader("Content-Length", String.valueOf(bytesToServe));
        setHeader("Content-Type", guessContentType(filePath));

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
        if (name.endsWith(".mp3"))
            return "audio/mp3";
        if (name.endsWith(".json"))
            return "application/json";
        if (name.endsWith(".txt"))
            return "text/plain";
        if (name.endsWith(".xml"))
            return "text/xml";
        if (name.endsWith(".ico"))
            return "image/x-icon";
        return "application/octet-stream";
    }

    public static ResponseWriter create(Request request, RouteConfig config) throws IOException {
        if (config.getMethods() != null && !config.getMethods().isEmpty()) {
            if (!config.getMethods().contains(request.getMethod())) {
                throw new http.HttpError(405, "Method Not Allowed");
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
            throw new http.HttpError(400, "Bad Request", "Invalid URL encoding");
        }

        if (relativePath.indexOf('\0') != -1) {
            throw new http.HttpError(400, "Bad Request", "Null character in path");
        }

        String rootDir = config.getRoot();
        if (rootDir.isEmpty()) {
            throw new http.HttpError(500, "Server Error", "Root directory is not configured");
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
            throw new http.HttpError(403, "Forbidden", e.getMessage());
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
                    throw new http.HttpError(403, "Forbidden");
                }
            }
        }

        switch (request.getMethod()) {
            case GET:
                if (Files.exists(filePath) && !Files.isDirectory(filePath)) {
                    return new FileResponseWriter(filePath, request);
                } else {
                    throw new http.HttpError(404, "Not Found");
                }
            case POST:
                // Handle Upload logic from StaticFileHandler
                if (!request.getParts().isEmpty()) {
                    if (Files.exists(filePath) && !Files.isDirectory(filePath)) {
                        throw new http.HttpError(409, "Conflict");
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
                            
                            if (part.isFile()) {
                                try (FileChannel src = FileChannel.open(part.getFile(), StandardOpenOption.READ);
                                     FileChannel dest = FileChannel.open(targetFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                                    
                                    long position = part.getOffset();
                                    long bytesToTransfer = part.getLength();
                                    while (bytesToTransfer > 0) {
                                        long transferred = src.transferTo(position, bytesToTransfer, dest);
                                        if (transferred == 0) {
                                            break; 
                                        }
                                        position += transferred;
                                        bytesToTransfer -= transferred;
                                    }
                                }
                            } else {
                                Files.write(targetFile, part.getBody());
                            }
                            
                            msg.append(fname).append("\n");
                            count++;
                        }
                    }
                    if (count > 0)
                        return new MemoryResponseWriter(msg.toString().getBytes(), 201);
                    else
                        throw new http.HttpError(400, "Bad Request", "No files uploaded");
                } else {
                    if (Files.exists(filePath) && Files.isDirectory(filePath)) {
                        throw new http.HttpError(409, "Conflict", "Cannot overwrite directory with raw body");
                    }
                    if (!Files.exists(filePath.getParent())) {
                        Files.createDirectories(filePath.getParent());
                    }
                    try (java.io.InputStream is = request.getBodyStream()) {
                        Files.copy(is, filePath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    }
                    MemoryResponseWriter mrw = new MemoryResponseWriter("Created".getBytes(), 201);
                    mrw.setRequest(request);
                    return mrw;
                }
            case DELETE:
                if (Files.exists(filePath)) {
                    if (Files.isDirectory(filePath)) {
                        throw new http.HttpError(403, "Forbidden");
                    } else {
                        Files.delete(filePath);
                        return new MemoryResponseWriter("No Content".getBytes(), 204);
                    }
                } else {
                    throw new http.HttpError(404, "Not Found");
                }
            default:
                throw new http.HttpError(405, "Method Not Allowed");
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
