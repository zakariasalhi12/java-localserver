package http;

import http.parser.RequestParser;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

public class ReproduceUserError {
    public static void main(String[] args) {
        // User's case:
        // A (10)
        // hello (6)
        // world\r\n (7)
        // Total data sent before next size: 13 bytes.
        // Expected data: 10 bytes + CRLF (2) = 12 bytes.
        
        String part1 = "POST /upload HTTP/1.1\r\nHost: test.com\r\nTransfer-Encoding: chunked\r\n\r\n";
        String part2 = "A\r\n"; // 10 bytes
        String part3 = "hello "; // 6 bytes
        String part4 = "world\r\n"; // 7 bytes (but user might imply this includes the trailing CRLF?)
        // If "world\r\n" includes the trailing CRLF, then data is "hello world" (11). 11 != 10.
        
        String part5 = "0\r\n\r\n";

        RequestParser parser = new RequestParser(h -> Long.MAX_VALUE);
        
        parser.parse(ByteBuffer.wrap(part1.getBytes(StandardCharsets.US_ASCII)));
        parser.parse(ByteBuffer.wrap(part2.getBytes(StandardCharsets.US_ASCII)));
        parser.parse(ByteBuffer.wrap(part3.getBytes(StandardCharsets.US_ASCII)));
        
        try {
            boolean finished = parser.parse(ByteBuffer.wrap(part4.getBytes(StandardCharsets.US_ASCII)));
            // parser.parse(ByteBuffer.wrap(part5.getBytes(StandardCharsets.US_ASCII)));
        } catch (IllegalArgumentException e) {
            System.out.println("Caught expected error: " + e.getMessage());
            return;
        }
        
        System.out.println("Did not catch error? status: " + parser.getRequest());
    }
}
