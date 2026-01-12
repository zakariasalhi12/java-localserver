package http.parser;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class ChunkedBodyReader implements BodyReader {

    private enum State {
        READING_SIZE,
        READING_DATA,
        READING_CRLF_AFTER_DATA,
        FINISHED
    }

    private State state = State.READING_SIZE;
    private int currentChunkSize = 0;
    private int bytesReadInChunk = 0;
    private final ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
    // Buffer to hold line characters until we find CRLF
    private final ByteArrayOutputStream lineBuffer = new ByteArrayOutputStream();

    private final long maxBodySize;
    private long totalBytesRead = 0;

    private static final int MEMORY_LIMIT = 1_048_576; // 1MB
    private Path tempFile;
    private OutputStream fileOutputStream;

    public ChunkedBodyReader(long maxBodySize) {
        this.maxBodySize = maxBodySize;
    }

    @Override
    public boolean process(ByteBuffer buffer) {
        if (state == State.FINISHED)
            return true;

        while (buffer.hasRemaining() || state == State.FINISHED) {
            switch (state) {
                // ... READING_SIZE cases omitted (unchanged) ...
                case READING_SIZE:
                    if (readLine(buffer)) {
                        String line = new String(lineBuffer.toByteArray(), StandardCharsets.US_ASCII);
                        lineBuffer.reset();
                        try {
                            String hexSize = line.split(";")[0].trim();
                            if (hexSize.isEmpty()) continue;
                            currentChunkSize = Integer.parseInt(hexSize, 16);
                            bytesReadInChunk = 0;
                            if (currentChunkSize == 0) {
                                state = State.READING_CRLF_AFTER_DATA;
                                return process(buffer);
                            } else {
                                state = State.READING_DATA;
                            }
                        } catch (NumberFormatException e) {
                            throw new http.HttpError(400, "Bad Request", "Invalid chunk size: " + line);
                        }
                    } else {
                        return false; 
                    }
                    break;

                case READING_DATA:
                    int needed = currentChunkSize - bytesReadInChunk;
                    int available = buffer.remaining();
                    int toRead = Math.min(available, needed);

                    // Check limit
                    if (totalBytesRead + toRead > maxBodySize) {
                        throw new http.HttpError(413, "Payload Too Large", "Chunked body too large: > " + maxBodySize);
                    }

                    // Automatic switch to file if too large
                    if (tempFile == null && totalBytesRead + toRead > MEMORY_LIMIT) {
                        try {
                            tempFile = Files.createTempFile("http-chunked", ".tmp");
                            fileOutputStream = new FileOutputStream(tempFile.toFile());
                            // Flush existing accumulated data
                            outputStream.writeTo(fileOutputStream);
                            outputStream.reset(); // Clear memory buffer
                        } catch (IOException e) {
                            throw new RuntimeException("Failed to offload chunked body to file", e);
                        }
                    }

                    byte[] data = new byte[toRead];
                    buffer.get(data);
                    
                    if (tempFile != null) {
                        try {
                            fileOutputStream.write(data);
                        } catch (IOException e) {
                            throw new RuntimeException("Failed to write to temp file", e);
                        }
                    } else {
                        outputStream.write(data, 0, toRead);
                    }
                    
                    bytesReadInChunk += toRead;
                    totalBytesRead += toRead;

                    if (bytesReadInChunk == currentChunkSize) {
                        state = State.READING_CRLF_AFTER_DATA;
                    } else {
                        return false; 
                    }
                    break;

                case READING_CRLF_AFTER_DATA:
                    // We need to read a CRLF (empty line)
                    if (readLine(buffer)) {
                        String line = new String(lineBuffer.toByteArray(), StandardCharsets.US_ASCII);
                        lineBuffer.reset();
                        if (line.trim().isEmpty()) {
                            // If we came from 0-size chunk, we are done.
                            if (currentChunkSize == 0) {
                                state = State.FINISHED;
                                return true;
                            }
                            // Otherwise, back to next chunk
                            state = State.READING_SIZE;
                        } else {
                            // If we expected CRLF but got something else... maybe trailer?
                            // For simplicity, if we finished 0 chunk, valid trailers might be here.
                            if (currentChunkSize == 0) {
                                // Consume trailers until empty line
                                // loop continues
                            } else {
                                throw new http.HttpError(400, "Bad Request", "Expected CRLF after chunk data");
                            }
                        }
                    } else {
                        return false;
                    }
                    break;

                case FINISHED:
                    if (fileOutputStream != null) {
                        try {
                            fileOutputStream.close();
                        } catch (IOException e) {
                            // ignore
                        }
                    }
                    return true;
            }

            if (state == State.FINISHED)
                return true;
        }

        return false;
    }
    
    private boolean readLine(ByteBuffer buffer) {
        while (buffer.hasRemaining()) {
            byte b = buffer.get();
            if (b == '\n') {
                byte[] bytes = lineBuffer.toByteArray();
                if (bytes.length > 0 && bytes[bytes.length - 1] == '\r') {
                   //
                }
                return true;
            }
            lineBuffer.write(b);
        }
        return false;
    }

    @Override
    public byte[] getBody() {
        if (tempFile != null) return null;
        return outputStream.toByteArray();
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
