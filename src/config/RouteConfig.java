package config;

import java.util.*;
import http.*;

public final class RouteConfig {

    private final String path; // /upload
    private final String root; // ./uploads
    private final Set<HttpMethod> methods; // GET, POST
    private final boolean autoIndex;
    private final List<String> indexFiles;

    private final boolean redirect;
    private final int redirectCode;
    private final String redirectTarget;

    private final Map<String, String> cgiHandlers; // .py -> /usr/bin/python3

    public RouteConfig(
            String path,
            String root,
            Set<HttpMethod> methods,
            boolean autoIndex,
            List<String> indexFiles,
            boolean redirect,
            int redirectCode,
            String redirectTarget,
            Map<String, String> cgiHandlers) {
        this.path = path;
        this.root = root;
        this.methods = Collections.unmodifiableSet(methods);
        this.autoIndex = autoIndex;
        this.indexFiles = indexFiles != null ? Collections.unmodifiableList(indexFiles) : Collections.emptyList();
        this.redirect = redirect;
        this.redirectCode = redirectCode;
        this.redirectTarget = redirectTarget;
        this.cgiHandlers = Collections.unmodifiableMap(cgiHandlers);
    }

    public String getPath() { return path; }
    public String getRoot() { return root; }
    public Set<HttpMethod> getMethods() { return methods; }
    public boolean isAutoIndex() { return autoIndex; }
    public List<String> getIndexFiles() { return indexFiles; }
    public boolean isRedirect() { return redirect; }
    public int getRedirectCode() { return redirectCode; }
    public String getRedirectTarget() { return redirectTarget; }
    public Map<String, String> getCgiHandlers() { return cgiHandlers; }

    @Override
    public String toString() {
        return "      RouteConfig{" +
                "path='" + path + '\'' +
                ", root='" + root + '\'' +
                ", methods=" + methods +
                ", autoIndex=" + autoIndex +
                ", indexFiles=" + indexFiles +
                ", redirect=" + redirect +
                ", redirectCode=" + redirectCode +
                ", redirectTarget='" + redirectTarget + '\'' +
                ", cgiHandlers=" + cgiHandlers +
                '}';
    }
}
