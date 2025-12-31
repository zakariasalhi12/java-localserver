import config.*;
import server.Server;

public class Main {

    public static void main(String[] args) throws Exception {
        try {
            // use -c flag to get path to config file
            AppConfig config = ConfigLoader.load("config.conf");
            Server server = new Server(config);
            server.start();
        } catch (Exception e) {
            System.out.println(e.getMessage());
        }
    }
}
