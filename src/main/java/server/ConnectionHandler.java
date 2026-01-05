package server;

import http.parser.RequestParser;
import java.nio.channels.SocketChannel;

public class ConnectionHandler {
    private final SocketChannel channel;
    private final RequestParser parser;
    private long lastAccessedTime;

    public ConnectionHandler(SocketChannel channel, RequestParser.BodySizeResolver bodySizeResolver) {
        this.channel = channel;
        this.parser = new RequestParser(bodySizeResolver);
        this.lastAccessedTime = System.currentTimeMillis();
    }

    public SocketChannel getChannel() {
        return channel;
    }

    public RequestParser getParser() {
        return parser;
    }

    public long getLastAccessedTime() {
        return lastAccessedTime;
    }

    public void updateLastAccessedTime() {
        this.lastAccessedTime = System.currentTimeMillis();
    }
    
    public void reset() {
        this.parser.reset();
    }
}
