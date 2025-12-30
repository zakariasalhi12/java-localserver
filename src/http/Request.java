package http;

import java.util.Map;

public class Request {
    private HttpMethod method;
    private String path;
    private String protocol;
    private Map<String, String> headers;
    private byte[] body;

    public Request(HttpMethod method, String path, String protocol,
                   Map<String, String> headers, byte[] body) {
        this.method = method;
        this.path = path;
        this.protocol = protocol;
        this.headers = headers;
        this.body = body;
    }

    public HttpMethod getMethod() { return method; }
    public String getPath() { return path; }
    public String getProtocol() { return protocol; }
    public String getHeader(String name) {
        return headers.get(name.toLowerCase());
    }
    public byte[] getBody() { return body; }
}
