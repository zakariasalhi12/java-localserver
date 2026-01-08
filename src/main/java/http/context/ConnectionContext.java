package http.context;

import java.nio.channels.SelectionKey;
import java.nio.channels.SocketChannel;

import http.Request;
import http.parser.RequestParser;

public final class ConnectionContext {

    public final SocketChannel channel;
    public SelectionKey key;

    // Request
    public final RequestParser requestParser;
    public Request request;

    // Response
    public ResponseWriter responseWriter;

    public enum Phase {
        READING,
        CGI_RUNNING,
        WRITING,
        CLOSED
    }

    public Phase phase = Phase.READING;

    public ConnectionContext(SocketChannel channel,
            SelectionKey key,
            RequestParser.BodySizeResolver resolver) {
        this.channel = channel;
        this.key = key;
        this.requestParser = new RequestParser(resolver);
    }
}
