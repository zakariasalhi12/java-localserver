package server;

import config.*;

public class Main {

    public static void main(String[] args) throws Exception {
        try {
            if (args.length != 2 || !"-c".equals(args[0])) {
                System.err.println("Usage: java -jar myserver.jar -c <config-file>");
                System.exit(1);
            }

            String configPath = args[1];
            AppConfig config = ConfigLoader.load(configPath);
            BootstrapApp app = new BootstrapApp(config);
            app.start();

        } catch (Exception e) {
            System.err.println("Error starting server: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }
}
