package http.context;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Path;

import http.Response;

public final class FileResponseWriter implements ResponseWriter {

    private final FileChannel file;
    private final ByteBuffer buffer = ByteBuffer.allocate(8192);
    private final Response response;
    private boolean headersSent = false;

    public FileResponseWriter(Path path, Response response) throws IOException {
        this.file = FileChannel.open(path);
        this.response = response;
    }

    @Override
    public boolean write(SocketChannel client) throws IOException {

        if (!headersSent) {
            // Build headers from Response object to include Set-Cookie and other headers
            StringBuilder headerBuilder = new StringBuilder();
            headerBuilder.append(response.getProtocol())
                    .append(" ")
                    .append(response.getStatus())
                    .append(" ")
                    .append(response.getStatusMessage())
                    .append("\r\n");

            // Add all headers from Response (including Set-Cookie)
            for (java.util.Map.Entry<String, java.util.List<String>> entry : response.getHeaders().entrySet()) {
                for (String value : entry.getValue()) {
                    headerBuilder.append(entry.getKey())
                            .append(": ")
                            .append(value)
                            .append("\r\n");
                }
            }

            // Ensure Transfer-Encoding: chunked is present
            boolean hasTransferEncoding = false;
            for (String key : response.getHeaders().keySet()) {
                if ("Transfer-Encoding".equalsIgnoreCase(key)) {
                    hasTransferEncoding = true;
                    break;
                }
            }
            if (!hasTransferEncoding) {
                headerBuilder.append("Transfer-Encoding: chunked\r\n");
            }

            headerBuilder.append("\r\n");

            ByteBuffer headers = ByteBuffer.wrap(headerBuilder.toString().getBytes(java.nio.charset.StandardCharsets.US_ASCII));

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
