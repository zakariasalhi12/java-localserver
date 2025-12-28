package config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;

public class ConfigLoader {
     public static AppConfig load(String path) throws IOException {
        String content = new String(Files.readAllBytes(Paths.get(path)));
        return new ConfigParser().parse(content);
    }
}
