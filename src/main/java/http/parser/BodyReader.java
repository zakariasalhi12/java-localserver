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
}
