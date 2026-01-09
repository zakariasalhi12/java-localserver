package http;

import config.RouteConfig;
import java.util.LinkedHashMap;
import java.util.Map;

public class Router {
    private final Map<String, RouteConfig> routes = new LinkedHashMap<>();

    public void addRoute(String path, RouteConfig config) {
        routes.put(path, config);
    }

    public RouteConfig getRouteConfig(String path) {
        // Exact match
        if (routes.containsKey(path)) {
            return routes.get(path);
        }

        // Longest Prefix Match
        String bestMatch = null;
        for (String routePath : routes.keySet()) {
            if (path.startsWith(routePath)) {
                if (bestMatch == null || routePath.length() > bestMatch.length()) {
                    bestMatch = routePath;
                }
            }
        }

        if (bestMatch != null) {
            return routes.get(bestMatch);
        }

        return null;
    }
}
