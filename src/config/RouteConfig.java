package config;

import java.util.*;
import http.*;

public final class RouteConfig {

    private final String path; // /upload
    private final String root; // ./uploads
    private final Set<HttpMethod> methods; // GET, POST
    private final boolean autoIndex;
    private final String indexFile;

    private final boolean redirect;
    private final int redirectCode;
    private final String redirectTarget;

    private final Map<String, String> cgiHandlers; // .py -> /usr/bin/python3

    public RouteConfig(
            String path,
            String root,
            Set<HttpMethod> methods,
            boolean autoIndex,
            String indexFile,
            boolean redirect,
            int redirectCode,
            String redirectTarget,
            Map<String, String> cgiHandlers) {
        this.path = path;
        this.root = root;
        this.methods = Collections.unmodifiableSet(methods);
        this.autoIndex = autoIndex;
        this.indexFile = indexFile;
        this.redirect = redirect;
        this.redirectCode = redirectCode;
        this.redirectTarget = redirectTarget;
        this.cgiHandlers = Collections.unmodifiableMap(cgiHandlers);
    }

    // getters...
}
