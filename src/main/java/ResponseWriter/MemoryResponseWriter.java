package ResponseWriter;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.ByteChannel;

public class MemoryResponseWriter extends AbstractResponseWriter {
    private final ByteBuffer bodyBuffer;

    public MemoryResponseWriter(byte[] body, int status) {
        this.bodyBuffer = ByteBuffer.wrap(body);
        this.status = status;
        setHeader("Content-Length", String.valueOf(body.length));
        setHeader("Content-Type", "text/html");
    }

    @Override
    public boolean write(ByteChannel channel) throws IOException {
        if (!headersWritten) {
            if (!writeHeaders(channel)) {
                return false;
            }
        }
        if (!bodyBuffer.hasRemaining())
            return true;
        channel.write(bodyBuffer);
        return !bodyBuffer.hasRemaining();
    }
}
