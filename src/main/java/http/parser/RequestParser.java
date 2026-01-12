package http.parser;

import http.HttpMethod;
import http.Request;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public class RequestParser {

    private enum State {
        REQUEST_LINE,
        HEADERS,
        BODY,
        FINISHED
    }

    private State state = State.REQUEST_LINE;
    private final ByteArrayOutputStream lineBuffer = new ByteArrayOutputStream();

    // Request parts
    private String method;
    private String path;
    private String protocol;
    private final Map<String, String> headers = new HashMap<>();
    private BodyReader bodyReader;

    // Result
    private Request request;

    // Body Size Resolver Interface
    @FunctionalInterface
    public interface BodySizeResolver {
        long getMaxBodySize(String host);
    }

    private final BodySizeResolver bodySizeResolver;

    // Constructors
    public RequestParser(BodySizeResolver bodySizeResolver) {
        this.bodySizeResolver = bodySizeResolver;
    }

    /**
     * Parses data from the buffer incrementally.
     * 
     * @param buffer The buffer containing incoming data.
     * @return true if the request is fully parsed, false otherwise.
     */
    public boolean parse(ByteBuffer buffer) {
        // Assume buffer is ready to read (flipped)
        // If caller writes to buffer, they must flip it before calling parse.

        while (buffer.hasRemaining() || state == State.BODY || state == State.FINISHED) {
            switch (state) {
                case REQUEST_LINE:
                    if (readLine(buffer)) {
                        String line = new String(lineBuffer.toByteArray(), StandardCharsets.US_ASCII);
                        lineBuffer.reset();

                        if (line.trim().isEmpty()) {
                            continue;
                        }

                        String[] parts = line.split("\\s+");
                        if (parts.length != 3) {
                            throw new http.HttpError(400, "Bad Request", "Invalid Request Line");
                        }
                        method = parts[0];
                        path = parts[1];
                        protocol = parts[2].trim();

                        if (!"HTTP/1.1".equals(protocol)) {
                            throw new http.HttpError(400, "Bad Request", "Unsupported HTTP version: " + protocol);
                        }

                        try {
                            HttpMethod.from(method);
                        } catch (IllegalArgumentException e) {
                            throw new http.HttpError(400, "Bad Request", "Invalid HTTP Method: " + method);
                        }

                        state = State.HEADERS;
                    } else {
                        return false;
                    }
                    break;

                case HEADERS:
                    if (readLine(buffer)) {
                        String line = new String(lineBuffer.toByteArray(), StandardCharsets.US_ASCII);
                        lineBuffer.reset();

                        // Check for empty line (end of headers)
                        if (line.trim().isEmpty()) {
                            // Headers done.
                            if (!headers.containsKey("host")) {
                                throw new http.HttpError(400, "Bad Request", "Missing Host Header");
                            }
                            prepareBodyReader();
                            // If no body needed (e.g. GET with no Content-Length), we might be done.
                            // But usually we check bodyReader logic.
                            state = State.BODY;

                            // Optimization: Check if body is empty / 0 length immediately?
                            // BodyReader.process called next will handle it.
                        } else {
                            int idx = line.indexOf(':');
                            if (idx != -1) {
                                String key = line.substring(0, idx).trim().toLowerCase();
                                String value = line.substring(idx + 1).trim();
                                headers.put(key, value);
                            }
                        }
                    } else {
                        return false;
                    }
                    break;

                case BODY:
                    if (bodyReader.process(buffer)) {
                        state = State.FINISHED;
                        // Construct request
                        HttpMethod httpMethod = HttpMethod.from(method);
                        byte[] body = bodyReader.getBody();
                        java.nio.file.Path bodyFile = bodyReader.getBodyFile();
                        request = new Request(httpMethod, path, protocol.trim(), headers, body, bodyFile);

                        String contentType = headers.get("content-type");
                        if (contentType != null && contentType.toLowerCase().startsWith("multipart/form-data")) {
                            String boundary = null;
                            for (String param : contentType.split(";")) {
                                param = param.trim();
                                if (param.toLowerCase().startsWith("boundary=")) {
                                    boundary = param.substring(9);
                                    if (boundary.startsWith("\"") && boundary.endsWith("\"")) {
                                        boundary = boundary.substring(1, boundary.length() - 1);
                                    }
                                    break;
                                }
                            }

                            if (boundary != null) {
                                MultipartParser multipartParser = new MultipartParser(boundary);
                                try {
                                    if (body != null) {
                                        request.setParts(multipartParser.parse(body));
                                    } else if (bodyFile != null) {
                                        request.setParts(multipartParser.parse(bodyFile));
                                    }
                                } catch (java.io.IOException e) {
                                    System.err.println("Failed to parse multipart body: " + e.getMessage());
                                }
                            }
                        }

                        return true;
                    } else {
                        return false;
                    }

                case FINISHED:
                    return true;
            }
        }

        // If buffer empty but not finished
        return state == State.FINISHED; // Should be covered by loop return
    }

    public Request getRequest() {
        return request;
    }

    public void reset() {
        if (bodyReader != null) {
            bodyReader.cleanup();
        }
        state = State.REQUEST_LINE;
        lineBuffer.reset();
        method = null;
        path = null;
        protocol = null;
        headers.clear();
        bodyReader = null;
        request = null;
    }

    public void cleanup() {
        if (bodyReader != null) {
            bodyReader.cleanup();
        }
        if (request != null) {
            request.cleanup();
        }
    }

    private void prepareBodyReader() {
        String hostHeader = headers.get("host");
        String host = hostHeader != null ? hostHeader.split(":")[0].trim() : "";
        long maxBodySize = bodySizeResolver.getMaxBodySize(host);

        if (headers.containsKey("transfer-encoding") &&
                "chunked".equalsIgnoreCase(headers.get("transfer-encoding"))) {
            bodyReader = new ChunkedBodyReader(maxBodySize);
        } else if (headers.containsKey("content-length")) {
            try {
                long length = Long.parseLong(headers.get("content-length"));
                if (length > maxBodySize) {
                    throw new http.HttpError(413, "Payload Too Large",
                            "Request body too large: " + length + " > " + maxBodySize);
                }
                bodyReader = new FixedLengthReader(length);
            } catch (NumberFormatException e) {
                throw new http.HttpError(400, "Bad Request", "Invalid Content-Length");
            }
        } else {
            bodyReader = new FixedLengthReader(0);
        }
    }

    private boolean readLine(ByteBuffer buffer) {
        while (buffer.hasRemaining()) {
            byte b = buffer.get();
            if (b == '\n') {
                // Line complete
                // Check/Remove \r if present in buffer
                byte[] bytes = lineBuffer.toByteArray();
                if (bytes.length > 0 && bytes[bytes.length - 1] == '\r') {
                    // We verify \r? Or just rely on string trim later?
                    // Header parsing does trim().
                    // Request line parsing does split().
                }
                return true;
            }
            lineBuffer.write(b);
        }
        return false;
    }
}
