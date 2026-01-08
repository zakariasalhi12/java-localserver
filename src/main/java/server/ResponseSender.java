package server;

import java.io.IOException;
import java.nio.channels.SocketChannel;

public interface ResponseSender {
    /**
     * Processes the sending logic.
     * @param channel The client channel to write to.
     * @return true if the response is fully sent, false otherwise.
     * @throws IOException If an I/O error occurs.
     */
    boolean process(SocketChannel channel) throws IOException;

    /**
     * Closes any resources held by the sender.
     */
    void close() throws IOException;
}
