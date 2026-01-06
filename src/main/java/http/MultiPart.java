package http;

import java.util.Collections;
import java.util.Map;

public class MultiPart {
    private final String name;
    private final String filename;
    private final Map<String, String> headers;
    private final byte[] body;

    public MultiPart(String name, String filename, Map<String, String> headers, byte[] body) {
        this.name = name;
        this.filename = filename;
        this.headers = headers;
        this.body = body;
    }

    public String getName() {
        return name;
    }

    public String getFilename() {
        return filename;
    }

    public Map<String, String> getHeaders() {
        return Collections.unmodifiableMap(headers);
    }

    public byte[] getBody() {
        return body;
    }
}
