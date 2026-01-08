package http.context;

import java.io.IOException;
import java.nio.channels.SocketChannel;

public interface ResponseWriter {
    boolean write(SocketChannel channel) throws IOException;
}
