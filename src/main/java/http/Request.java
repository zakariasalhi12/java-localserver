package http;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;



public class Request {
    private HttpMethod method;
    private String path;
    private Map<String, String> queryParameters;
    private String protocol;
    private Map<String, String> headers;
    private byte[] body;
    private List<MultiPart> parts = new ArrayList<>();

    public Request(HttpMethod method, String path, String protocol,
                   Map<String, String> headers, byte[] body) {

        PathInfos pathInfos = PathInfos.extract(path);
        this.path = pathInfos.getPath();
        this.queryParameters = pathInfos.getQueryParams();

      
        
        this.method = method;
        this.protocol = protocol;
        this.headers = headers;
        this.body = body;
    }


    public HttpMethod getMethod() { return method; }
    public String getPath() { return path; }
    public Map<String,String> getQueryParams (){
        return this.queryParameters;
    }
    public String getProtocol() { return protocol; }
    public String getHeader(String name) {
        return headers.get(name.toLowerCase());
    }
    public byte[] getBody() { return body; }

    public void setParts(List<MultiPart> parts) {
        this.parts = parts;
    }

    public List<MultiPart> getParts() {
        return parts;
    }

    public MultiPart getPart(String name) {
        for (MultiPart part : parts) {
            if (name.equals(part.getName())) {
                return part;
            }
        }
        return null;
    }

    /**
     * Get a cookie value by name from the Cookie header
     * @param name The cookie name
     * @return The cookie value, or null if not found
     */
    public String getCookie(String name) {
        String cookieHeader = getHeader("Cookie");
        if (cookieHeader == null || cookieHeader.isEmpty()) {
            return null;
        }

        // Parse cookies: "name1=value1; name2=value2; ..."
        String[] cookies = cookieHeader.split(";");
        for (String cookie : cookies) {
            cookie = cookie.trim();
            int eqIndex = cookie.indexOf('=');
            if (eqIndex > 0) {
                String cookieName = cookie.substring(0, eqIndex).trim();
                if (name.equals(cookieName)) {
                    String cookieValue = cookie.substring(eqIndex + 1).trim();
                    return cookieValue;
                }
            }
        }
        return null;
    }

    /**
     * Get all cookies from the request as a map
     * @return Map of cookie name to cookie value
     */
    public Map<String, String> getAllCookies() {
        Map<String, String> cookies = new HashMap<>();
        String cookieHeader = getHeader("Cookie");
        if (cookieHeader == null || cookieHeader.isEmpty()) {
            return cookies;
        }

        // Parse cookies: "name1=value1; name2=value2; ..."
        String[] cookiePairs = cookieHeader.split(";");
        for (String cookie : cookiePairs) {
            cookie = cookie.trim();
            int eqIndex = cookie.indexOf('=');
            if (eqIndex > 0) {
                String cookieName = cookie.substring(0, eqIndex).trim();
                String cookieValue = cookie.substring(eqIndex + 1).trim();
                cookies.put(cookieName, cookieValue);
            }
        }
        return cookies;
    }

    // Session support - set by BootstrapApp during request processing
    private Session session;

    /**
     * Get the current session (set by session manager)
     */
    public Session getSession() {
        return session;
    }

    /**
     * Set the session for this request (internal use by session manager)
     */
    public void setSession(Session session) {
        this.session = session;
    }
    
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append(method).append(' ').append(path).append(' ').append(protocol).append("\r\n");
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                sb.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
            }
        }
        sb.append("\r\n");
        if (body != null && body.length > 0) {
            sb.append(new String(body));
        }
        return sb.toString();
    }
}


class PathInfos {
    private final String path;
    private final Map<String, String> queryParams;

    private PathInfos(String path, Map<String, String> queryParams) {
        this.path = path;
        this.queryParams = queryParams;
    }

    public String getPath() {
        return path;
    }

    public Map<String, String> getQueryParams() {
        return queryParams;
    }

    public static PathInfos extract(String rawPath) {
        if (rawPath == null || rawPath.isEmpty()) {
            return new PathInfos("/", Map.of());
        }

        String path = rawPath;
        Map<String, String> params = new HashMap<>();

        int queryIndex = rawPath.indexOf('?');
        if (queryIndex != -1) {
            path = rawPath.substring(0, queryIndex);
            String query = rawPath.substring(queryIndex + 1);

            for (String pair : query.split("&")) {
                if (pair.isEmpty()) continue;

                String[] kv = pair.split("=", 2);
                String key = kv[0];
                String value = kv.length == 2 ? kv[1] : "";
                params.put(key, value);
            }
        }

        return new PathInfos(path, params);
    }
}