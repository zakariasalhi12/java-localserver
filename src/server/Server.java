package server;

import java.nio.channels.Selector;

import config.AppConfig;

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
                
                iter.remove();
            }
        }
    }

    private void register(Selector selector, java.nio.channels.ServerSocketChannel serverSocket) throws java.io.IOException {
        java.nio.channels.SocketChannel client = serverSocket.accept();
        client.configureBlocking(false);
        client.register(selector, java.nio.channels.SelectionKey.OP_READ);
        System.out.println("Accepted new connection from " + client.getRemoteAddress());
    }
}
