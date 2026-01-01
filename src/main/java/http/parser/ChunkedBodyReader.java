package http.parser;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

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

    @Override
    public boolean process(ByteBuffer buffer) {
        if (state == State.FINISHED) return true;

        while (buffer.hasRemaining() || state == State.FINISHED) {
            switch (state) {
                case READING_SIZE:
                    if (readLine(buffer)) {
                        String line = new String(lineBuffer.toByteArray(), StandardCharsets.US_ASCII);
                        lineBuffer.reset();
                        
                        try {
                            // Extract hex size
                            String hexSize = line.split(";")[0].trim();
                            if (hexSize.isEmpty()) {
                                // Empty line? Maybe previous CRLF issue or Keep-Alive stuff?
                                // Protocol says chunk size line.
                                continue; 
                            }
                            currentChunkSize = Integer.parseInt(hexSize, 16);
                            bytesReadInChunk = 0;
                            
                            if (currentChunkSize == 0) {
                                // Parse trailers if we wanted, for now just expect empty line (CRLF)
                                // Actually protocol says: 0 CRLF [Headers] CRLF.
                                // We'll just switch to a state to consume final CRLF.
                                // Reuse READING_SIZE logic? No, let's treat it as reading final CRLF.
                                // Simple approach: read one more blank line.
                                state = State.READING_CRLF_AFTER_DATA; // Reusing this for trailing CRLF
                                // But handle special case where 0 means end.
                                // Let's just consume the trailers until empty line?
                                // For simplicity: Read next line, if empty, finished.
                                // Actually, standard flow: 
                                // (chunk-size CRLF chunk-data CRLF) ... 0 CRLF header-field CRLF ... CRLF
                                // Let's simplify: after 0, assume we just need to consume everything until double CRLF or just valid end.
                                // Minimal viable: expect one CRLF after 0 and done.
                                state = State.READING_CRLF_AFTER_DATA; // Expect final CRLF
                                return process(buffer); // Recurse to handle immediatelly if buffer has data
                            } else {
                                state = State.READING_DATA;
                            }
                        } catch (NumberFormatException e) {
                            throw new IllegalArgumentException("Invalid chunk size: " + line);
                        }
                    } else {
                        return false; // Need more data for line
                    }
                    break;

                case READING_DATA:
                    int needed = currentChunkSize - bytesReadInChunk;
                    int available = buffer.remaining();
                    int toRead = Math.min(available, needed);
                    
                    byte[] data = new byte[toRead];
                    buffer.get(data);
                    outputStream.write(data, 0, toRead);
                    bytesReadInChunk += toRead;
                    
                    if (bytesReadInChunk == currentChunkSize) {
                        state = State.READING_CRLF_AFTER_DATA;
                    } else {
                         return false; // Need more data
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
                                throw new IllegalArgumentException("Expected CRLF after chunk data");
                            }
                        }
                    } else {
                        return false;
                    }
                    break;
                    
                case FINISHED:
                    return true;
            }
            
            if (state == State.FINISHED) return true;
        }

        return false;
    }

    private boolean readLine(ByteBuffer buffer) {
        while (buffer.hasRemaining()) {
            byte b = buffer.get();
            if (b == '\n') {
                // Check if previous was \r
                int size = lineBuffer.size();
                // We handle lineBuffer manually. 
                // Note: toByteArray creates copy. 
                // Using reflection or subclass to check last byte? 
                // Or just keep track of last byte?
                // Let's use a flag or check buffer content before flip? 
                // Actually, lineBuffer doesn't support random access.
                // Simple: if line ends with \r, remove it.
                byte[] bytes = lineBuffer.toByteArray();
                if (bytes.length > 0 && bytes[bytes.length - 1] == '\r') {
                     // Remove \r from buffer? 
                     // We can't easily remove from ByteArrayOutputStream.
                     // But we can return string without it.
                     // IMPORTANT: The caller converts to String. 
                     // Let's just accept \r is in buffer and trim it in caller or here.
                }
                return true;
            }
            lineBuffer.write(b);
        }
        return false;
    }
    
    // Override readLine to handle stripping \r more cleanly? 
    // The current caller does trim() on hex size so \r is gone. 
    // For empty line check, string might be "\r" or "".
    // check: new String(..., US_ASCII).trim().isEmpty() covers it.

    @Override
    public byte[] getBody() {
        return outputStream.toByteArray();
    }
}
