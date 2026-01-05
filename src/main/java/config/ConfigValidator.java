package config;

import java.util.List;

public class ConfigValidator {

    public static void validate(ServerConfig config) throws IllegalArgumentException {
        if (config == null) {
            throw new IllegalArgumentException("Server config cannot be null");
        }

        // Host check
        if (config.getHost() == null || config.getHost().trim().isEmpty()) {
            throw new IllegalArgumentException("Server host cannot be empty");
        }

        if (config.getServerName() == null || config.getServerName().trim().isEmpty()) {
            throw new IllegalArgumentException("Server name cannot be empty");
        }

        // Ports check
        List<Integer> ports = config.getPorts();
        if (ports == null || ports.isEmpty()) {
            throw new IllegalArgumentException("Server must have at least one port defined");
        }
        for (Integer port : ports) {
            if (port == null || port < 1 || port > 65535) {
                throw new IllegalArgumentException("Invalid port number: " + port);
            }
        }

        if (config.getRoutes().isEmpty()) {
            throw new IllegalArgumentException("Routes cannot be empty");
        }else{
            for (RouteConfig route : config.getRoutes()) {
                validateRoute(route);
            }
        }
    }

    private static void validateRoute(RouteConfig route) throws IllegalArgumentException {
        if (route == null) return;

        if (route.getPath() == null || route.getPath().trim().isEmpty()) {
            throw new IllegalArgumentException("Route path cannot be empty");
        }
        
        if (!route.getPath().startsWith("/")) {
             throw new IllegalArgumentException("Route path must start with '/': " + route.getPath());
        }


        if (!route.isRedirect()) {
            if ((route.getRoot() == null || route.getRoot().trim().isEmpty()) && 
                (route.getCgiHandlers() == null || route.getCgiHandlers().isEmpty())) {
                    System.out.printf("No root for %s \n", route.getPath());
            }
        }
    }
}
