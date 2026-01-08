package server;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

public class FileResponseSender implements ResponseSender {
    private final FileChannel fileChannel;
    private final long fileSize;
    private long position = 0;
    private final ByteBuffer headers;
    private final ByteBuffer buffer = ByteBuffer.allocate(8192);

    public FileResponseSender(Path filePath, byte[] headerBytes) throws IOException {
        this.fileChannel = FileChannel.open(filePath, StandardOpenOption.READ);
        this.fileSize = fileChannel.size();
        this.headers = ByteBuffer.wrap(headerBytes);
    }

    @Override
    public boolean process(SocketChannel channel) throws IOException {
        // 1. Send Headers if not done
        if (headers.hasRemaining()) {
            System.out.println(headers);
            channel.write(headers);
            if (headers.hasRemaining()) {
                return false;
            }
        }

        // 2. Send Body
        if (buffer.position() == 0) {
            // Read from file
            int r = fileChannel.read(buffer);
            if (r == -1) {
                return true; // Done
            }
            buffer.flip();
        }

        int written = channel.write(buffer);
        if (buffer.hasRemaining()) {
            // Socket full or rate limited
            return false;
        } else {
            buffer.clear(); // Ready for next read
            // Check if we are done?
            // We need to peek or just return false and next read will return -1
            if (position >= fileSize) {
                // We need to track position or just check size?
                // fileChannel position updates automatically on read.
                if (fileChannel.position() >= fileSize)
                    return true;
            }
            return false; // Continue next tick
        }
    }

    @Override
    public void close() throws IOException {
        if (fileChannel != null) {
            fileChannel.close();
        }
    }
}
