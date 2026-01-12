package http.parser;

import java.nio.ByteBuffer;

public interface BodyReader {
    /**
     * Consumes data from the buffer to read the body.
     * @param buffer The buffer containing incoming data.
     * @return true if the body is fully read, false otherwise.
     */
    boolean process(ByteBuffer buffer);

    /**
     * Returns the fully read body.
     * Should only be called after process() returns true.
     */
    byte[] getBody();

    /**
     * Returns the path to the temporary file containing the body, or null if body is in memory.
     */
    java.nio.file.Path getBodyFile();
    
    /**
     * Cleans up any resources (like temporary files) used by the reader.
     */
    void cleanup();
}
