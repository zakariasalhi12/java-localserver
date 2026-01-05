package http;

import http.parser.RequestParser;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

public class RequestParserManualTest {

    public static void main(String[] args) {
        testSimpleRequest();
        testContentLengthRequest();
        testChunkedRequest();
        testFragmentedRequest(); // New test
        testFragmentedChunkedRequest(); // 5 parts chunked
        testConcurrentContext(); // 3 concurrent requests
        System.out.println("All manual tests passed!");
    }

    private static void testSimpleRequest() {
        String raw = "GET /index.html HTTP/1.1\r\n" +
                     "Host: localhost\r\n" +
                     "\r\n";
        ByteBuffer buffer = ByteBuffer.allocate(1024);
        buffer.put(raw.getBytes(StandardCharsets.US_ASCII));
        buffer.flip(); // Prepare for reading
        
        RequestParser parser = new RequestParser(h -> Long.MAX_VALUE);
        boolean finished = parser.parse(buffer);
        
        if (!finished) throw new RuntimeException("Should be finished");
        Request req = parser.getRequest();
        
        System.out.println("Parsed Request (Simple):\n" + req);
        
        if (!"GET".equals(req.getMethod().name())) throw new RuntimeException("Method mismatch");
        if (!"/index.html".equals(req.getPath())) throw new RuntimeException("Path mismatch");
        if (req.getBody().length != 0) throw new RuntimeException("Body should be empty");
        
        System.out.println("testSimpleRequest passed");
    }

    private static void testContentLengthRequest() {
        String body = "Hello World";
        String raw = "POST /api/echo HTTP/1.1\r\n" +
                     "Host: localhost\r\n" +
                     "Content-Length: " + body.length() + "\r\n" +
                     "\r\n" +
                     body;
                     
        ByteBuffer buffer = ByteBuffer.allocate(1024);
        buffer.put(raw.getBytes(StandardCharsets.US_ASCII));
        buffer.flip();

        RequestParser parser = new RequestParser(h -> Long.MAX_VALUE);
        boolean finished = parser.parse(buffer);
        
        if (!finished) throw new RuntimeException("Should be finished");
        Request req = parser.getRequest();
        
        System.out.println("Parsed Request (Content-Length):\n" + req);
        
        if (!"POST".equals(req.getMethod().name())) throw new RuntimeException("Method mismatch");
        if (!"Hello World".equals(new String(req.getBody(), StandardCharsets.US_ASCII))) 
            throw new RuntimeException("Body mismatch: " + new String(req.getBody()));
            
        System.out.println("testContentLengthRequest passed");
    }

    private static void testChunkedRequest() {
        String raw = "POST /api/stream HTTP/1.1\r\n" +
                     "Host: localhost\r\n" +
                     "Transfer-Encoding: chunked\r\n" +
                     "\r\n" +
                     "5\r\nHello\r\n" +
                     "6\r\n World\r\n" +
                     "0\r\n\r\n";

        ByteBuffer buffer = ByteBuffer.allocate(1024);
        buffer.put(raw.getBytes(StandardCharsets.US_ASCII));
        buffer.flip();
        
        RequestParser parser = new RequestParser(h -> Long.MAX_VALUE);
        boolean finished = parser.parse(buffer);

        if (!finished) throw new RuntimeException("Should be finished");
        Request req = parser.getRequest();
        
        System.out.println("Parsed Request (Chunked):\n" + req);
        
        String expectedBody = "Hello World";
        String actualBody = new String(req.getBody(), StandardCharsets.US_ASCII);
        
        if (!expectedBody.equals(actualBody))
            throw new RuntimeException("Chunked Body mismatch. Expected '" + expectedBody + "', got '" + actualBody + "'");

        System.out.println("testChunkedRequest passed");
    }

    private static void testFragmentedRequest() {
        System.out.println("Starting testFragmentedRequest...");
        // Split a request into tiny pieces to simulate fragmentation
        String part1 = "POST /fragmented HTTP/1.1\r\nHost: ";
        String part2 = "localhost\r\nContent-Length: 5\r\n\r\nHe";
        String part3 = "llo";
        
        RequestParser parser = new RequestParser(h -> Long.MAX_VALUE);
        
        // 1. Send Part 1
        ByteBuffer buf1 = ByteBuffer.wrap(part1.getBytes(StandardCharsets.US_ASCII));
        if (parser.parse(buf1)) throw new RuntimeException("Should NOT be finished after part 1");
        
        // 2. Send Part 2
        ByteBuffer buf2 = ByteBuffer.wrap(part2.getBytes(StandardCharsets.US_ASCII));
        if (parser.parse(buf2)) throw new RuntimeException("Should NOT be finished after part 2");

        // 3. Send Part 3
        ByteBuffer buf3 = ByteBuffer.wrap(part3.getBytes(StandardCharsets.US_ASCII));
        if (!parser.parse(buf3)) throw new RuntimeException("Should BE finished after part 3");
        
        Request req = parser.getRequest();
        System.out.println("Parsed Request (Fragmented):\n" + req);
        
        if (!"Hello".equals(new String(req.getBody(), StandardCharsets.US_ASCII))) {
             throw new RuntimeException("Fragmented body mismatch");
        }
        
        System.out.println("testFragmentedRequest passed");
    }

    private static void testFragmentedChunkedRequest() {
        System.out.println("Starting testFragmentedChunkedRequest...");
        // 5 Parts split awkwardly
        String[] parts = {
            "POST /chunked-frag HTTP/1.1\r\nHost: loc",
            "alhost\r\nTransfer-Encoding: chunked\r\n\r\n4\r\nWiki\r\n",
            "5\r\npedia\r\n",
            "E\r\n in\r\n\r\nchunks.\r\n",
            "0\r\n\r\n"
        };
        
        RequestParser parser = new RequestParser(h -> Long.MAX_VALUE);
        
        for (int i = 0; i < parts.length; i++) {
            ByteBuffer buf = ByteBuffer.wrap(parts[i].getBytes(StandardCharsets.US_ASCII));
            boolean finished = parser.parse(buf);
            
            if (i < parts.length - 1) {
                if (finished) throw new RuntimeException("Should NOT be finished after part " + (i+1));
            } else {
                if (!finished) throw new RuntimeException("Should BE finished after part " + (i+1));
            }
        }
        
        Request req = parser.getRequest();
        System.out.println("Parsed Request (Fragmented Chunked):\n" + req);
        
        String expected = "Wikipedia in\r\n\r\nchunks.";
        String actual = new String(req.getBody(), StandardCharsets.US_ASCII);
        if (!expected.equals(actual)) {
             throw new RuntimeException("Fragmented Chunked mismatch. Got: " + actual);
        }
        
        System.out.println("testFragmentedChunkedRequest passed");
    }

    private static void testConcurrentContext() {
        System.out.println("Starting testConcurrentContext...");
        
        int count = 3;
        RequestParser[] parsers = new RequestParser[count];
        StringBuilder[] inputs = new StringBuilder[count];
        String[] expectedBodies = new String[count];
        
        for (int i = 0; i < count; i++) {
            parsers[i] = new RequestParser(h -> Long.MAX_VALUE);
            String id = "Request-" + i;
            expectedBodies[i] = "Body-" + id;
            
            // Construct chunked request
            String raw = "POST /concurrent/" + i + " HTTP/1.1\r\n" +
                         "Host: localhost\r\n" +
                         "Transfer-Encoding: chunked\r\n" +
                         "\r\n" +
                         Integer.toHexString(expectedBodies[i].length()) + "\r\n" + 
                         expectedBodies[i] + "\r\n" +
                         "0\r\n\r\n";
            inputs[i] = new StringBuilder(raw);
        }
        
        boolean[] finished = new boolean[count];
        boolean allFinished = false;
        
        // Feed 1 character at a time to each parser via separate buffers
        while (!allFinished) {
            allFinished = true;
            for (int i = 0; i < count; i++) {
                if (finished[i]) continue;
                
                if (inputs[i].length() == 0) {
                     throw new RuntimeException("Parser " + i + " not finished but input drained");
                }
                
                // Take 1 char
                char c = inputs[i].charAt(0);
                inputs[i].deleteCharAt(0);
                
                ByteBuffer buf = ByteBuffer.allocate(1);
                buf.put((byte) c);
                buf.flip();
                
                if (parsers[i].parse(buf)) {
                    finished[i] = true;
                }
                
                if (!finished[i]) allFinished = false;
            }
        }
        
        // Verify results
        for (int i = 0; i < count; i++) {
            Request req = parsers[i].getRequest();
            String body = new String(req.getBody(), StandardCharsets.US_ASCII);
            if (!expectedBodies[i].equals(body)) {
                throw new RuntimeException("Concurrent mismatch for " + i + ": " + body);
            }
            if (!("/concurrent/" + i).equals(req.getPath())) {
                throw new RuntimeException("Concurrent path mismatch for " + i);
            }
        }
        
        System.out.println("testConcurrentContext passed");
    }
}
