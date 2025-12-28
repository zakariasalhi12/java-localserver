import config.*;
import server.Server;

public class Main {

    public static void main(String[] args) throws Exception {

        // 1. Load config
        AppConfig config = ConfigLoader.load("server.conf");

        // 2. creat server
        Server server = new Server(config);
        // 3. then start it
        server.start();

    }
}
