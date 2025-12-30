package http;

import java.util.LinkedHashMap;
import java.util.Map;

public class Response {
    private String protocol = "HTTP/1.1";
    private int status;
    private String statusMessage;
    private Map<String, String> headers = new LinkedHashMap<>();
    private byte[] body;

    public Response(int status, String statusMessage, byte[] body) {
        this.status = status;
        this.statusMessage = statusMessage;
        this.body = body;
    }

    public void header(String key, String value) {
        headers.put(key, value);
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

    public byte[] getBody() {
        return body;
    }
}
