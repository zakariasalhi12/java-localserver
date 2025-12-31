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
