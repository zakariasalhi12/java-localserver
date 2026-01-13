package ResponseWriter;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.ByteChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public abstract class AbstractResponseWriter implements ResponseWriter {
    protected int status = 200;
    protected final Map<String, List<String>> headers = new LinkedHashMap<>();
    protected boolean headersWritten = false;
    protected ByteBuffer headerBuffer;

    protected http.Request request;

    public void setRequest(http.Request request) {
        this.request = request;
    }

    @Override
    public void cleanup() {
        if (request != null) {
            request.cleanup();
        }
    }

    @Override
    public int getStatus() {
        return status;
    }

    @Override
    public void setStatus(int status) {
        this.status = status;
    }

    public void addHeader(String key, String value) {
        headers.computeIfAbsent(key, k -> new ArrayList<>()).add(value);
    }

    @Override
    public void setHeader(String key, String value) {
        List<String> vals = new ArrayList<>();
        vals.add(value);
        headers.put(key, vals);
    }

    @Override
    public List<String> getHeader(String key) {
        return headers.get(key);
    }

    public void setCookie(String name, String value, String path, boolean httpOnly) {
        StringBuilder cookieValue = new StringBuilder();
        cookieValue.append(name).append("=").append(value);
        if (path != null && !path.isEmpty()) {
            cookieValue.append("; Path=").append(path);
        } else {
            cookieValue.append("; Path=/");
        }
        if (httpOnly) {
            cookieValue.append("; HttpOnly");
        }
        addHeader("Set-Cookie", cookieValue.toString());
    }

    public void setCookie(String name, String value) {
        setCookie(name, value, "/", true);
    }

    protected void prepareHeaderBuffer() {
        if (headerBuffer != null)
            return;
        StringBuilder sb = new StringBuilder();
        sb.append("HTTP/1.1 ").append(status).append(" ").append(statusMessage(status)).append("\r\n");
        for (Map.Entry<String, List<String>> e : headers.entrySet()) {
            for (String val : e.getValue()) {
                sb.append(e.getKey()).append(": ").append(val).append("\r\n");
            }
        }
        sb.append("\r\n");
        headerBuffer = ByteBuffer.wrap(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    private String statusMessage(int status) {
        switch (status) {
            case 200:
                return "OK";
            case 201:
                return "Created";
            case 400:
                return "Bad Request";
            case 403:
                return "Forbidden";
            case 404:
                return "Not Found";
            case 405:
                return "Method Not Allowed";
            case 413:
                return "Payload Too Large";
            case 500:
                return "Internal Server Error";
            case 206:
                return "Partial Content";
            default:
                return "Unknown";
        }
    }

    protected boolean writeHeaders(ByteChannel channel) throws IOException {
        prepareHeaderBuffer();
        int attempt = channel.write(headerBuffer);

        if (!headerBuffer.hasRemaining()) {
            headersWritten = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean isHeadersWritten() {
        return headersWritten;
    }
}
