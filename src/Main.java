import config.*;
import server.Server;

public class Main {

    public static void main(String[] args) throws Exception {
        try {
            AppConfig config = ConfigLoader.load("config.conf");
            System.out.println(config.toString());
            Server server = new Server(config);
            server.start();
        } catch (Exception e) {
            System.out.println(e.getMessage());
        }

    }
}
