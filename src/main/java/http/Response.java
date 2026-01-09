package http;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import http.context.ResponseWriter;

public class Response {
    private String protocol = "HTTP/1.1"; // Default
    private int status = 200; // Default
    private String statusMessage = "OK"; // Default
    private Map<String, List<String>> headers = new LinkedHashMap<>();
    private byte[] body = new byte[0]; // Default
    private ResponseWriter writer; // ← NEW

    public void setWriter(ResponseWriter writer) {
        this.writer = writer;
    }

    public ResponseWriter getWriter() {
        return writer;
    }

    public boolean isStreaming() {
        return writer != null;
    }

    public Response() {
        // Defaults
    }

    public Response(int status, String statusMessage, byte[] body) {
        this.status = status;
        this.statusMessage = statusMessage;
        this.body = body != null ? body : new byte[0];
    }

    public void setHeader(String key, String value) {
        if (headers.containsKey(key)) {
            headers.get(key).add(value);
        } else {
            headers.put(key, new ArrayList<>(Arrays.asList(value)));
        }
    }

    // Alias for compatibility/completeness
    public void header(String key, String value) {
        setHeader(key, value);
    }

    /**
     * Set a cookie in the response
     * @param name The cookie name
     * @param value The cookie value
     */
    public void setCookie(String name, String value) {
        setCookie(name, value, null, null, -1, false, false);
    }

    /**
     * Set a cookie in the response with additional options
     * @param name The cookie name
     * @param value The cookie value
     * @param path The path for the cookie (null for default)
     * @param domain The domain for the cookie (null for default)
     * @param maxAge Maximum age in seconds (-1 for session cookie)
     * @param httpOnly Whether the cookie is HTTP-only
     * @param secure Whether the cookie requires HTTPS
     */
    public void setCookie(String name, String value, String path, String domain, 
                         int maxAge, boolean httpOnly, boolean secure) {
        StringBuilder cookieBuilder = new StringBuilder();
        cookieBuilder.append(name).append("=").append(value);
        
        if (path != null) {
            cookieBuilder.append("; Path=").append(path);
        }
        if (domain != null) {
            cookieBuilder.append("; Domain=").append(domain);
        }
        if (maxAge >= 0) {
            cookieBuilder.append("; Max-Age=").append(maxAge);
        }
        if (httpOnly) {
            cookieBuilder.append("; HttpOnly");
        }
        if (secure) {
            cookieBuilder.append("; Secure");
        }
        
        setHeader("Set-Cookie", cookieBuilder.toString());
    }

    public void setStatus(int status) {
        this.status = status;
        this.statusMessage = getReasonPhrase(status);
    }

    private String getReasonPhrase(int status) {
        switch (status) {
            case 200:
                return "OK";
            case 201:
                return "Created";
            case 202:
                return "Accepted";
            case 204:
                return "No Content";
            case 301:
                return "Moved Permanently";
            case 302:
                return "Found";
            case 304:
                return "Not Modified";
            case 400:
                return "Bad Request";
            case 401:
                return "Unauthorized";
            case 403:
                return "Forbidden";
            case 404:
                return "Not Found";
            case 405:
                return "Method Not Allowed";
            case 408:
                return "Request Timeout";
            case 413:
                return "Payload Too Large";
            case 500:
                return "Internal Server Error";
            case 501:
                return "Not Implemented";
            case 502:
                return "Bad Gateway";
            case 503:
                return "Service Unavailable";
            default:
                return "Unknown";
        }
    }

    public void setBody(ByteBuffer buffer) {
        if (buffer == null) {
            this.body = new byte[0];
            return;
        }
        // Consume buffer
        this.body = new byte[buffer.remaining()];
        buffer.get(this.body);
    }

    public void setBody(byte[] body) {
        this.body = body != null ? body : new byte[0];
    }

    public String getProtocol() {
        return protocol;
    }

    public int getStatus() {
        return status;
    }

    public String getStatusMessage() {
        return statusMessage;
    }

    public Map<String, List<String>> getHeaders() {
        return headers;
    }

    public byte[] getBody() {
        return body;
    }

    public byte[] toBytes() {
        StringBuilder sb = new StringBuilder();
        sb.append(protocol).append(" ").append(status).append(" ").append(statusMessage).append("\r\n");

        // Auto-set Content-Length if not present
        if (!headers.containsKey("Content-Length")) {
            sb.append("Content-Length: ").append(body.length).append("\r\n");
        }

        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            for (String value : entry.getValue()) {
                sb.append(entry.getKey())
                        .append(": ")
                        .append(value)
                        .append("\r\n");
            }
        }
        sb.append("\r\n");

        byte[] headBytes = sb.toString().getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        byte[] fullResponse = new byte[headBytes.length + body.length];

        System.arraycopy(headBytes, 0, fullResponse, 0, headBytes.length);
        if (body.length > 0) {
            System.arraycopy(body, 0, fullResponse, headBytes.length, body.length);
        }

        return fullResponse;
    }
}
