package ResponseWriter;

import java.io.IOException;
import java.nio.channels.ByteChannel;
import java.util.List;

public interface ResponseWriter {
    boolean write(ByteChannel channel) throws IOException;

    int getStatus();

    void setStatus(int status);

    void setHeader(String key, String value);

    List<String> getHeader(String key);

    boolean isHeadersWritten();

    default void cleanup() {}
}
