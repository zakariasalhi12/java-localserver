package server;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;

import config.AppConfig;
import http.Request;
import http.RequestParser;

public class Server {
    private final AppConfig config;
    private Selector selector;

    public Server(AppConfig config) {
        this.config = config;
    }

    public void start() throws java.io.IOException {
        System.out.println("Starting server...");
        selector = Selector.open();

        for (config.ServerConfig serverConfig : config.getServers()) {
            for (Integer port : serverConfig.getPorts()) {
                java.nio.channels.ServerSocketChannel serverChannel = java.nio.channels.ServerSocketChannel.open();
                serverChannel.configureBlocking(false);
                serverChannel.socket().bind(new java.net.InetSocketAddress(serverConfig.getHost(), port));
                serverChannel.register(selector, java.nio.channels.SelectionKey.OP_ACCEPT);
                System.out.println("Listening on " + serverConfig.getHost() + ":" + port);
            }
        }

        while (true) {
            selector.select();
            java.util.Set<java.nio.channels.SelectionKey> selectedKeys = selector.selectedKeys();
            java.util.Iterator<java.nio.channels.SelectionKey> iter = selectedKeys.iterator();

            while (iter.hasNext()) {
                java.nio.channels.SelectionKey key = iter.next();

                if (key.isAcceptable()) {
                    register(selector, (java.nio.channels.ServerSocketChannel) key.channel());
                }

                if (key.isReadable()) {
                    readAndRespond(key);
                }

                iter.remove();
            }
        }
    }

    private void register(Selector selector, java.nio.channels.ServerSocketChannel serverSocket)
            throws java.io.IOException {
        java.nio.channels.SocketChannel client = serverSocket.accept();
        client.configureBlocking(false);
        client.register(selector, java.nio.channels.SelectionKey.OP_READ);
        System.out.println("Accepted new connection from " + client.getRemoteAddress());
    }

    private void readAndRespond(SelectionKey key) throws IOException {
        SocketChannel client = (SocketChannel) key.channel();

        ByteBuffer buffer = ByteBuffer.allocate(8192);
        int read = client.read(buffer);

        if (read > 0) {
            Request request = RequestParser.parse(buffer);
            System.out.println(request.toString());
            // System.out.println(request.getPath());
            // System.out.println(request.getHeader("host"));
        }

        String response = "HTTP/1.1 200 OK\r\n" +
                "Content-Type: text/plain\r\n" +
                "Content-Length: 12\r\n" +
                "\r\n" +
                "Hello World";

        client.write(ByteBuffer.wrap(response.getBytes()));
        client.close();
    }

}
