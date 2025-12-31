package config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.concurrent.ExecutionException;

public class ConfigLoader {
    public static AppConfig load(String path) throws IOException {
        try {
            String content = new String(Files.readAllBytes(Paths.get(path)));
            return new ConfigParser().parse(content);
        } catch (ExecutionException e) {
            throw new IOException(e);
        }
    }
}
