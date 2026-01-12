package http;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;

public class MultiPart {
    private final String name;
    private final String filename;
    private final Map<String, String> headers;
    private final byte[] body;
    
    // File-backed support
    private final Path file;
    private final long offset;
    private final long length;

    // Memory-backed constructor
    public MultiPart(String name, String filename, Map<String, String> headers, byte[] body) {
        this.name = name;
        this.filename = filename;
        this.headers = headers;
        this.body = body;
        this.file = null;
        this.offset = 0;
        this.length = body != null ? body.length : 0;
    }

    // File-backed constructor
    public MultiPart(String name, String filename, Map<String, String> headers, Path file, long offset, long length) {
        this.name = name;
        this.filename = filename;
        this.headers = headers;
        this.body = null;
        this.file = file;
        this.offset = offset;
        this.length = length;
    }

    public String getName() {
        return name;
    }

    public String getFilename() {
        return filename;
    }

    public Map<String, String> getHeaders() {
        return Collections.unmodifiableMap(headers);
    }

    /**
     * returns body if in memory, or reads from file if file-backed.
     * WARNING: Avoid using this for large files.
     */
    public byte[] getBody() {
        if (body != null) {
            return body;
        } else if (file != null) {
            try (java.nio.channels.FileChannel ch = java.nio.channels.FileChannel.open(file, java.nio.file.StandardOpenOption.READ)) {
                java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocate((int)length);
                ch.read(buf, offset);
                return buf.array();
            } catch (IOException e) {
                e.printStackTrace();
                return new byte[0];
            }
        }
        return new byte[0];
    }
    
    public boolean isFile() {
        return file != null;
    }
    
    public Path getFile() {
        return file;
    }
    
    public long getOffset() {
        return offset;
    }
    
    public long getLength() {
        return length;
    }
}
