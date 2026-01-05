package server;

import http.Response;
import java.nio.channels.SocketChannel;

public class ResponseTask {
    public final SocketChannel client;
    public final Response response;
    
    public ResponseTask(SocketChannel client, Response response) {
        this.client = client;
        this.response = response;
    }
}

