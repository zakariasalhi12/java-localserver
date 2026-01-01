package server;

import config.*;


public class Main {

    public static void main(String[] args) throws Exception {
        try {
            // use -c flag to get path to config file
            AppConfig config = ConfigLoader.load("config.conf");
            BootstrapApp app = new BootstrapApp(config);
            app.start();
        } catch (Exception e) {
            // System.out
            System.out.println(e);
        }
    }
}
