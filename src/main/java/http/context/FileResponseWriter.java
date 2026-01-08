package http.context;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Path;

public final class FileResponseWriter implements ResponseWriter {

    private final FileChannel file;
    private final ByteBuffer buffer = ByteBuffer.allocate(8192);
    private boolean headersSent = false;

    public FileResponseWriter(Path path) throws IOException {
        this.file = FileChannel.open(path);
    }

    @Override
    public boolean write(SocketChannel client) throws IOException {

        if (!headersSent) {
            ByteBuffer headers = ByteBuffer.wrap(("HTTP/1.1 200 OK\r\n" +
                    "Transfer-Encoding: chunked\r\n" +
                    "\r\n").getBytes());

            client.write(headers);
            if (headers.hasRemaining())
                return false;

            headersSent = true;
        }

        buffer.clear();
        int read = file.read(buffer);

        if (read == -1) {
            client.write(ByteBuffer.wrap("0\r\n\r\n".getBytes()));
            file.close();
            return true;
        }

        buffer.flip();

        client.write(ByteBuffer.wrap(
                (Integer.toHexString(read) + "\r\n").getBytes()));
        client.write(buffer);
        client.write(ByteBuffer.wrap("\r\n".getBytes()));

        return false;
    }
}
