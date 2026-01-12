package http;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.nio.file.Path;

public class Request {
    private HttpMethod method;
    private String path;
    private Map<String, String> queryParameters;
    private String protocol;
    private Map<String, String> headers;
    private byte[] body;
    private List<MultiPart> parts = new ArrayList<>();

    public Map<String, String> getQueryParams() {
        return this.queryParameters;
    }

    // Better idea: Store queryString in Request directly.
    private String queryString;

    // Changing constructor to not break things, but we need to update how we
    // populat it.
    // The previous constructor didn't take queryString.

    // Let's modify Request constructor logic in place to extract query string from
    // path passed in.

    private Path bodyFile;
    private Map<String, String> cookies;

    public Request(HttpMethod method, String path, String protocol,
            Map<String, String> headers, byte[] body, Path bodyFile) {

        PathInfos pathInfos = PathInfos.extract(path);
        this.path = pathInfos.getPath();
        this.queryParameters = pathInfos.getQueryParams();
        this.queryString = pathInfos.getQueryString();

        this.method = method;
        this.protocol = protocol;
        this.headers = headers;
        this.body = body;
        this.bodyFile = bodyFile;
        this.cookies = parseCookies(headers);
    }

    // Constructor for backward compatibility or small bodies
    public Request(HttpMethod method, String path, String protocol,
            Map<String, String> headers, byte[] body) {
        this(method, path, protocol, headers, body, null);
    }

    public String getQueryString() {
        return queryString != null ? queryString : "";
    }

    public HttpMethod getMethod() {
        return method;
    }

    // ... rest of getters
    public String getPath() {
        return path;
    }

    // ...
    public String getProtocol() {
        return protocol;
    }

    public String getHeader(String name) {
        return headers.get(name.toLowerCase());
    }

    public byte[] getBody() {
        return body;
    }

    public Path getBodyFile() {
        return bodyFile;
    }

    public java.io.InputStream getBodyStream() throws java.io.IOException {
        if (bodyFile != null) {
            return java.nio.file.Files.newInputStream(bodyFile);
        } else if (body != null) {
            return new java.io.ByteArrayInputStream(body);
        } else {
            return new java.io.ByteArrayInputStream(new byte[0]);
        }
    }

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
        if (bodyFile != null) {
            sb.append("[Body stored in file: ").append(bodyFile).append("]");
        } else if (body != null && body.length > 0) {
            sb.append(new String(body));
        }
        return sb.toString();
    }

    public void cleanup() {
        if (bodyFile != null) {
            try {
                java.nio.file.Files.deleteIfExists(bodyFile);
            } catch (java.io.IOException e) {
                // ignore
            }
        }
    }

    public String getCookie(String name) {
        return cookies != null ? cookies.get(name) : null;
    }

    public Map<String, String> getCookies() {
        return cookies != null ? cookies : new HashMap<>();
    }

    private Map<String, String> parseCookies(Map<String, String> headers) {
        Map<String, String> cookieMap = new HashMap<>();
        String cookieHeader = headers.get("cookie");
        if (cookieHeader != null && !cookieHeader.isEmpty()) {
            String[] cookies = cookieHeader.split(";");
            for (String cookie : cookies) {
                cookie = cookie.trim();
                int eqIndex = cookie.indexOf('=');
                if (eqIndex > 0) {
                    String name = cookie.substring(0, eqIndex).trim();
                    String value = cookie.substring(eqIndex + 1).trim();
                    cookieMap.put(name, value);
                }
            }
        }
        return cookieMap;
    }
}

class PathInfos {
    private final String path;
    private final Map<String, String> queryParams;
    private final String queryString;

    private PathInfos(String path, Map<String, String> queryParams, String queryString) {
        this.path = path;
        this.queryParams = queryParams;
        this.queryString = queryString;
    }

    public String getPath() {
        return path;
    }

    public Map<String, String> getQueryParams() {
        return queryParams;
    }

    public String getQueryString() {
        return queryString;
    }

    public static PathInfos extract(String rawPath) {
        if (rawPath == null || rawPath.isEmpty()) {
            return new PathInfos("/", Map.of(), "");
        }

        String path = rawPath;
        Map<String, String> params = new HashMap<>();
        String queryString = "";

        int queryIndex = rawPath.indexOf('?');
        if (queryIndex != -1) {
            path = rawPath.substring(0, queryIndex);
            queryString = rawPath.substring(queryIndex + 1);

            for (String pair : queryString.split("&")) {
                if (pair.isEmpty())
                    continue;

                String[] kv = pair.split("=", 2);
                String key = kv[0];
                String value = kv.length == 2 ? kv[1] : "";
                params.put(key, value);
            }
        }

        return new PathInfos(path, params, queryString);
    }
}