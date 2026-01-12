package ResponseWriter;

import http.Request;
import config.RouteConfig;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.ByteChannel;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public class CGIResponseWriter extends AbstractResponseWriter {
    private final Process process;
    private final InputStream stdout;
    private final ByteBuffer buffer = ByteBuffer.allocate(8192);

    private enum State {
        READING_HEADERS, READING_BODY, DONE, ERROR
    }

    private State state = State.READING_HEADERS;

    private final ByteArrayOutputStream headerTemp = new ByteArrayOutputStream();
    private ByteBuffer bodyBuffer;
    private boolean isChunked = false;

    private final long startTime;
    private final long timeoutMs;

    public CGIResponseWriter(Process process, long timeoutMs) {
        this.process = process;
        this.stdout = process.getInputStream();
        this.startTime = System.currentTimeMillis();
        this.timeoutMs = timeoutMs;
    }

    public static ResponseWriter create(Request req, RouteConfig config) throws IOException {
        String reqPath = req.getPath();
        String routePath = config.getPath();

        String relativePath = reqPath.startsWith(routePath) ? reqPath.substring(routePath.length()) : reqPath;
        if (relativePath.startsWith("/"))
            relativePath = relativePath.substring(1);

        Path scriptPath = Paths.get(config.getRoot(), relativePath);
        System.out.println(scriptPath);
        if (!java.nio.file.Files.exists(scriptPath)) {
            throw new http.HttpError(404, "Not Found");
        }

        String extension = "";
        int i = scriptPath.toString().lastIndexOf('.');
        if (i > 0) {
            extension = scriptPath.toString().substring(i);
        }

        if (!config.getCgiHandlers().containsKey(extension)) {
            throw new http.HttpError(500, "CGI Not Configured for extension: " + extension);
        }

        String interpreter = config.getCgiHandlers().get(extension);

        ProcessBuilder pb = new ProcessBuilder(interpreter, scriptPath.toAbsolutePath().toString());
        Map<String, String> env = pb.environment();
        env.put("REQUEST_METHOD", req.getMethod().toString());
        env.put("PATH_INFO", reqPath);
        env.put("QUERY_STRING", req.getQueryString());
        // Add other CGI vars as needed

        Process p;
        try {
            p = pb.start();
        } catch (IOException e) {
            throw new http.HttpError(500, "Internal Server Error", "Failed to start CGI process: " + e.getMessage());
        }

        // Write body to stdin if POST
        if (req.getBody().length > 0) {
            try (OutputStream os = p.getOutputStream()) {
                os.write(req.getBody());
            } catch (IOException e) {
                p.destroy();
                throw new http.HttpError(500, "Internal Server Error",
                        "Failed to write to CGI stdin: " + e.getMessage());
            }
        }

        // Default timeout 30s
        // Default timeout 30s
        CGIResponseWriter writer = new CGIResponseWriter(p, 30000);
        writer.setRequest(req);
        return writer;
    } // End create

    @Override
    public boolean write(ByteChannel channel) throws IOException {
        if (state == State.DONE || state == State.ERROR) {
            cleanup();
            return true;
        }

        // Check timeout
        if (System.currentTimeMillis() - startTime > timeoutMs) {
            state = State.ERROR;
            pushError(channel, 504, "CGI Timeout");
            cleanup();
            return true;
        }

        // 1. Flush Pending Data
        // Prioritize writing any buffered data (headers or body chunks) to the client.
        // This ensures the response stream doesn't stall even if the CGI process is
        // slow.
        if (state == State.READING_BODY) {
            if (!headersWritten) {
                writeHeaders(channel);
            }
            if (headersWritten && bodyBuffer != null && bodyBuffer.hasRemaining()) {
                channel.write(bodyBuffer);
                if (!bodyBuffer.hasRemaining()) {
                    bodyBuffer = null;
                }
            }
        }

        // 2. Read from CGI Process
        // Poll the process output for new data only after attempting to flush.
        boolean processAlive = process.isAlive();
        int available = 0;
        try {
            available = stdout.available();
        } catch (IOException e) {
            processAlive = false;
        }

        if (available > 0) {
            buffer.clear();
            int toRead = Math.min(available, buffer.capacity());
            int read = stdout.read(buffer.array(), 0, toRead);

            if (read == -1) {
                handleEOF(channel);
                return false;
            }

            buffer.limit(read);
            processBuffer(channel);
            return false;
        } else {
            if (!processAlive) {
                handleEOF(channel);
                return false;
            }
            return false;
        }
    }

    private void handleEOF(ByteChannel channel) throws IOException {
        if (state == State.DONE)
            return;

        if (isChunked) {
            byte[] terminatingChunk = "0\r\n\r\n".getBytes();
            if (bodyBuffer != null) {
                ByteBuffer newBuffer = ByteBuffer.allocate(bodyBuffer.remaining() + terminatingChunk.length);
                newBuffer.put(bodyBuffer);
                newBuffer.put(terminatingChunk);
                newBuffer.flip();
                bodyBuffer = newBuffer;
            } else {
                bodyBuffer = ByteBuffer.wrap(terminatingChunk);
            }
            isChunked = false; // Prevent adding it again if we re-enter
        }

        // Try to flush now
        if (bodyBuffer != null && bodyBuffer.hasRemaining()) {
            channel.write(bodyBuffer);
        }

        if (bodyBuffer == null || !bodyBuffer.hasRemaining()) {
            state = State.DONE;
            cleanup();
        }
    }

    private void processBuffer(ByteChannel channel) throws IOException {
        // Handle headers
        if (state == State.READING_HEADERS) {
            headerTemp.write(buffer.array(), 0, buffer.limit());
            byte[] tempBytes = headerTemp.toByteArray();

            // Scan for double CRLF limiting the header section
            int headerEnd = -1;
            for (int i = 0; i < tempBytes.length - 3; i++) {
                if (tempBytes[i] == '\r' && tempBytes[i + 1] == '\n' && tempBytes[i + 2] == '\r'
                        && tempBytes[i + 3] == '\n') {
                    headerEnd = i;
                    break;
                }
            }

            if (headerEnd != -1) {
                parseHeaders(tempBytes, headerEnd);
                headersWritten = false;

                // Process any body data immediately following the headers
                int bodyStart = headerEnd + 4;
                int bodyLen = tempBytes.length - bodyStart;
                if (isChunked && bodyLen > 0) {
                    byte[] chunkHeader = (Integer.toHexString(bodyLen) + "\r\n").getBytes();
                    byte[] chunkFooter = "\r\n".getBytes();
                    int totalLen = chunkHeader.length + bodyLen + chunkFooter.length;
                    byte[] chunkedBytes = new byte[totalLen];
                    System.arraycopy(chunkHeader, 0, chunkedBytes, 0, chunkHeader.length);
                    System.arraycopy(tempBytes, bodyStart, chunkedBytes, chunkHeader.length, bodyLen);
                    System.arraycopy(chunkFooter, 0, chunkedBytes, chunkHeader.length + bodyLen, chunkFooter.length);
                    bodyBuffer = ByteBuffer.wrap(chunkedBytes);
                } else if (bodyLen > 0) {
                    byte[] remaining = new byte[bodyLen];
                    System.arraycopy(tempBytes, bodyStart, remaining, 0, bodyLen);
                    bodyBuffer = ByteBuffer.wrap(remaining);
                }
                state = State.READING_BODY;
            }
            // If headers are incomplete, wait for more data from the process
        } else if (state == State.READING_BODY) {
            ByteBuffer dataToAppend = buffer;
            if (isChunked && buffer.remaining() > 0) {
                byte[] data = new byte[buffer.remaining()];
                buffer.get(data);
                String header = Integer.toHexString(data.length) + "\r\n";
                byte[] headerBytes = header.getBytes();
                byte[] footerBytes = "\r\n".getBytes();
                ByteBuffer chunk = ByteBuffer.allocate(headerBytes.length + data.length + footerBytes.length);
                chunk.put(headerBytes);
                chunk.put(data);
                chunk.put(footerBytes);
                chunk.flip();
                dataToAppend = chunk;
            }

            if (bodyBuffer == null) {
                bodyBuffer = ByteBuffer.allocate(dataToAppend.remaining());
                bodyBuffer.put(dataToAppend);
                bodyBuffer.flip();
            } else {
                // Append newly read bytes
                ByteBuffer newBuffer = ByteBuffer.allocate(bodyBuffer.remaining() + dataToAppend.remaining());
                newBuffer.put(bodyBuffer);
                newBuffer.put(dataToAppend);
                newBuffer.flip();
                bodyBuffer = newBuffer;
            }

        }
    }

    private void parseHeaders(byte[] tempBytes, int headerEnd) {
        String headerPart = new String(tempBytes, 0, headerEnd);
        String[] lines = headerPart.split("\r\n");
        boolean hasContentLength = false;
        for (String line : lines) {
            String lowerLine = line.toLowerCase();
            if (lowerLine.startsWith("status")) {
                try {
                    status = Integer.parseInt(line.split(" ")[1].trim());
                } catch (Exception ignored) {
                }
            } else {
                int idx = line.indexOf(':');
                if (idx != -1) {
                    String key = line.substring(0, idx).trim();
                    String val = line.substring(idx + 1).trim();
                    setHeader(key, val);
                    if (key.equalsIgnoreCase("Content-Length")) {
                        hasContentLength = true;
                    }
                }
            }
        }
        if (!hasContentLength) {
            isChunked = true;
            setHeader("Transfer-Encoding", "chunked");
        }
    }

    private void pushError(ByteChannel channel, int code, String message) throws IOException {
        status = code;
        setHeader("Content-Type", "text/plain");
        byte[] msg = message.getBytes();
        setHeader("Content-Length", String.valueOf(msg.length));

        if (!headersWritten)
            writeHeaders(channel);
        ByteBuffer buf = ByteBuffer.wrap(msg);
        while (buf.hasRemaining()) {
            channel.write(buf);
        }
    }

    @Override
    public void cleanup() {
        try {
            stdout.close();
        } catch (IOException ignored) {
        }
        process.destroy();
        try {
            process.waitFor(100, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
        }
        super.cleanup();
    }
}
