package http.parser;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

public class RequestParserBodyLimitTest {

    private static final long MAX_BODY_SIZE = 10;

    public static void main(String[] args) {
        testContentLengthTooLarge();
        testContentLengthWithinLimit();
        testChunkedWithinLimit();
        testChunkedTooLarge();
        System.out.println("All body limit tests passed!");
    }

    private static RequestParser createParser() {
        return new RequestParser((host) -> MAX_BODY_SIZE);
    }

    private static void testContentLengthTooLarge() {
        RequestParser parser = createParser();
        String request = "POST / HTTP/1.1\r\n" +
                         "Host: localhost\r\n" +
                         "Content-Length: 11\r\n" +
                         "\r\n";
        ByteBuffer buffer = ByteBuffer.wrap(request.getBytes(StandardCharsets.US_ASCII));
        try {
            parser.parse(buffer);
            throw new RuntimeException("testContentLengthTooLarge failed: Should throw PayloadTooLargeException");
        } catch (PayloadTooLargeException e) {
            // Expected
        }
    }

    private static void testContentLengthWithinLimit() {
        RequestParser parser = createParser();
        String request = "POST / HTTP/1.1\r\n" +
                         "Host: localhost\r\n" +
                         "Content-Length: 5\r\n" +
                         "\r\n" +
                         "12345";
        ByteBuffer buffer = ByteBuffer.wrap(request.getBytes(StandardCharsets.US_ASCII));
        boolean result = parser.parse(buffer);
        if (!result) throw new RuntimeException("testContentLengthWithinLimit failed: Should successfully parse");
    }

    private static void testChunkedWithinLimit() {
        RequestParser parser = createParser();
        String request = "POST / HTTP/1.1\r\n" +
                         "Host: localhost\r\n" +
                         "Transfer-Encoding: chunked\r\n" +
                         "\r\n" +
                         "5\r\n12345\r\n0\r\n\r\n";
        ByteBuffer buffer = ByteBuffer.wrap(request.getBytes(StandardCharsets.US_ASCII));
        boolean result = parser.parse(buffer);
        if (!result) throw new RuntimeException("testChunkedWithinLimit failed: Should successfully parse");
    }

    private static void testChunkedTooLarge() {
        RequestParser parser = createParser();
        String headers = "POST / HTTP/1.1\r\n" +
                         "Host: localhost\r\n" +
                         "Transfer-Encoding: chunked\r\n" +
                         "\r\n";
        ByteBuffer buffer = ByteBuffer.wrap(headers.getBytes(StandardCharsets.US_ASCII));
        parser.parse(buffer); // Parse headers

        // Send a chunk that exceeds the limit relative to 0 (since total is 0 so far)
        // Max is 10. Send 5, then 6 -> 11.
        String chunk1 = "5\r\n12345\r\n";
        parser.parse(ByteBuffer.wrap(chunk1.getBytes(StandardCharsets.US_ASCII)));

        String chunk2 = "6\r\n123456\r\n";
        try {
            parser.parse(ByteBuffer.wrap(chunk2.getBytes(StandardCharsets.US_ASCII)));
            throw new RuntimeException("testChunkedTooLarge failed: Should throw PayloadTooLargeException");
        } catch (PayloadTooLargeException e) {
            // Success
        }
    }
}
