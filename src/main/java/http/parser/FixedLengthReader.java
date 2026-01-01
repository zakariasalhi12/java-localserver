package http.parser;

import java.nio.ByteBuffer;

public class FixedLengthReader implements BodyReader {
    private final int totalLength;
    private final byte[] body;
    private int bytesRead;

    public FixedLengthReader(int length) {
        this.totalLength = length;
        this.body = new byte[length];
        this.bytesRead = 0;
    }

    @Override
    public boolean process(ByteBuffer buffer) {
        if (totalLength == 0) return true;
        if (!buffer.hasRemaining()) return false;

        int remainingNeeded = totalLength - bytesRead;
        int toRead = Math.min(buffer.remaining(), remainingNeeded);

        buffer.get(body, bytesRead, toRead);
        bytesRead += toRead;

        return bytesRead == totalLength;
    }

    @Override
    public byte[] getBody() {
        return body;
    }
}
