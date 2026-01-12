package http.parser;

import java.nio.ByteBuffer;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

public class FixedLengthReader implements BodyReader {
    private final long totalLength;
    private final byte[] body;
    private long bytesRead;
    private Path tempFile;
    private OutputStream fileOutputStream;

    private static final int MEMORY_LIMIT = 1_048_576; // 1MB

    public FixedLengthReader(long length) {
        this.totalLength = length;
        this.bytesRead = 0;

        if (length > MEMORY_LIMIT) {
            try {
                this.tempFile = Files.createTempFile("http-body", ".tmp");
                this.fileOutputStream = new FileOutputStream(tempFile.toFile());
            } catch (IOException e) {
                throw new RuntimeException("Failed to create temp file for request body", e);
            }
            this.body = null;
        } else {
            this.body = new byte[(int) length];
            this.tempFile = null;
        }
    }

    @Override
    public boolean process(ByteBuffer buffer) {
        if (totalLength == 0) return true;
        if (!buffer.hasRemaining()) return false;

        long remainingNeeded = totalLength - bytesRead;
        int toRead = (int) Math.min(buffer.remaining(), remainingNeeded);

        if (tempFile != null) {
            byte[] buf = new byte[toRead];
            buffer.get(buf);
            try {
                fileOutputStream.write(buf);
            } catch (IOException e) {
                throw new RuntimeException("Failed to write to temp file", e);
            }
        } else {
            buffer.get(body, (int) bytesRead, toRead);
        }
        
        bytesRead += toRead;

        if (bytesRead == totalLength) {
             if (fileOutputStream != null) {
                try {
                    fileOutputStream.close();
                } catch (IOException e) {
                    // ignore
                }
             }
             return true;
        }
        return false;
    }

    @Override
    public byte[] getBody() {
        return body;
    }

    @Override
    public Path getBodyFile() {
        return tempFile;
    }

    @Override
    public void cleanup() {
        if (fileOutputStream != null) {
            try {
                fileOutputStream.close();
            } catch (IOException e) {
                // ignore
            }
        }
        if (tempFile != null) {
            try {
                Files.deleteIfExists(tempFile);
            } catch (IOException e) {
                // ignore
            }
        }
    }
}
