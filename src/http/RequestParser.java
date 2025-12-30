package http;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public class RequestParser {

    public static Request parse(ByteBuffer buffer) {
        buffer.flip();

        byte[] data = new byte[buffer.remaining()];
        buffer.get(data);

        String raw = new String(data, StandardCharsets.US_ASCII);

        // Split headers & body
        String[] parts = raw.split("\r\n\r\n", 2);
        String headerPart = parts[0];
        byte[] body = parts.length > 1
                ? parts[1].getBytes(StandardCharsets.US_ASCII)
                : new byte[0];

        String[] lines = headerPart.split("\r\n");

        // ---- Request line ----
        String[] requestLine = lines[0].split(" ");
        HttpMethod method = HttpMethod.from(requestLine[0]);
        String path = requestLine[1];
        String protocol = requestLine[2];

        // ---- Headers ----
        Map<String, String> headers = new HashMap<>();
        for (int i = 1; i < lines.length; i++) {
            int idx = lines[i].indexOf(':');
            if (idx == -1)
                continue;

            String key = lines[i].substring(0, idx).trim().toLowerCase();
            String value = lines[i].substring(idx + 1).trim();
            headers.put(key, value);
        }

        return new Request(method, path, protocol, headers, body);
    }
}
