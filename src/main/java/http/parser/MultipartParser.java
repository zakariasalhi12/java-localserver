package http.parser;

import http.MultiPart;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MultipartParser {

    private final String boundary;

    public MultipartParser(String boundary) {
        this.boundary = boundary;
    }

    public List<MultiPart> parse(byte[] body) {
        List<MultiPart> parts = new ArrayList<>();
        String boundaryMarker = "--" + boundary;
        byte[] boundaryBytes = boundaryMarker.getBytes(StandardCharsets.US_ASCII);
        
        List<Integer> boundaryPositions = new ArrayList<>();
        
        for (int i = 0; i < body.length - boundaryBytes.length + 1; i++) {
            boolean match = true;
            for (int j = 0; j < boundaryBytes.length; j++) {
                if (body[i + j] != boundaryBytes[j]) {
                    match = false;
                    break;
                }
            }
            if (match) {
                boundaryPositions.add(i);
                i += boundaryBytes.length - 1; 
            }
        }
        
        if (boundaryPositions.size() < 2) {
            return parts;
        }

        for (int i = 0; i < boundaryPositions.size() - 1; i++) {
            int start = boundaryPositions.get(i) + boundaryBytes.length;
            int end = boundaryPositions.get(i + 1);
            
            // Check for CRLF after boundary
            if (start + 2 <= body.length && body[start] == '\r' && body[start+1] == '\n') {
                start += 2;
            } else if (start + 2 <= body.length && body[start] == '-' && body[start+1] == '-') {
                continue; 
            }

            // Before the next boundary there is usually a CRLF
            if (end - 2 >= start && body[end - 2] == '\r' && body[end - 1] == '\n') {
                end -= 2;
            }
            
            if (end <= start) continue;

            int split = -1;
            for (int k = start; k < end - 3; k++) {
                if (body[k] == '\r' && body[k+1] == '\n' && body[k+2] == '\r' && body[k+3] == '\n') {
                    split = k;
                    break;
                }
            }

            if (split != -1) {
                // Headers are from start to split
                String headerStr = new String(body, start, split - start, StandardCharsets.US_ASCII);
                Map<String, String> headers = parseHeaders(headerStr);
                
                int bodyLen = end - (split + 4);
                byte[] partBody = new byte[bodyLen];
                System.arraycopy(body, split + 4, partBody, 0, bodyLen);
                
                String contentDisposition = headers.get("content-disposition");
                String name = null;
                String filename = null;
                
                if (contentDisposition != null) {
                    for (String param : contentDisposition.split(";")) {
                        param = param.trim();
                        if (param.startsWith("name=")) {
                            name = unquote(param.substring(5));
                        } else if (param.startsWith("filename=")) {
                            filename = unquote(param.substring(9));
                        }
                    }
                }
                
                parts.add(new MultiPart(name, filename, headers, partBody));
            }
        }

        return parts;
    }

    private Map<String, String> parseHeaders(String headerStr) {
        Map<String, String> headers = new HashMap<>();
        for (String line : headerStr.split("\r\n")) {
            int idx = line.indexOf(':');
            if (idx != -1) {
                String key = line.substring(0, idx).trim().toLowerCase();
                String value = line.substring(idx + 1).trim();
                headers.put(key, value);
            }
        }
        return headers;
    }
    
    private String unquote(String val) {
        if (val.startsWith("\"") && val.endsWith("\"")) {
            return val.substring(1, val.length() - 1);
        }
        return val;
    }

    public List<MultiPart> parse(java.nio.file.Path file) throws java.io.IOException {
        List<MultiPart> parts = new ArrayList<>();
        String boundaryMarker = "--" + boundary;
        byte[] boundaryBytes = boundaryMarker.getBytes(StandardCharsets.US_ASCII);
        long fileSize = java.nio.file.Files.size(file);

        try (java.nio.channels.FileChannel channel = java.nio.channels.FileChannel.open(file, java.nio.file.StandardOpenOption.READ)) {
            
            // List of boundary starts
            List<Long> boundaryPositions = new ArrayList<>();
            
            // Buffer for chunked reading
            int bufferSize = 64 * 1024; // 64KB
            java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(bufferSize);
            
            long position = 0;
            
            while (position < fileSize) {
                buffer.clear();
                long bytesRead = channel.read(buffer, position);
                if (bytesRead == -1) break;
                
                buffer.flip();
                int limit = buffer.limit();
                
                // We scan this buffer for the boundary sequence.
                // We need to handle boundaries crossing buffer boundaries.
                // Approach: We iterate up to limit. If we find a potential start, we verify.
                // If the check goes beyond the current buffer, we can either:
                // 1. Read a bit more (peek)
                // 2. Or simplified: overlap chunks by boundaryBytes.length - 1.
                
                // Using overlap approach:
                // We search in the buffer.
                // The position of the NEXT chunk should be current_pos + bytesRead - overlap.
                
                for (int i = 0; i < limit; i++) {
                    // Quick check first byte
                    if (buffer.get(i) == boundaryBytes[0]) {
                        // Potential match
                        boolean match = true;
                        for (int j = 1; j < boundaryBytes.length; j++) {
                            // If i + j is within buffer, check it
                            if (i + j < limit) {
                                if (buffer.get(i + j) != boundaryBytes[j]) {
                                    match = false;
                                    break;
                                }
                            } else {
                                // Crossed buffer boundary.
                                // Read specifically from file to check the rest.
                                long checkPos = position + i + j;
                                if (checkPos >= fileSize) {
                                    match = false; // EOF
                                    break;
                                }
                                java.nio.ByteBuffer oneByte = java.nio.ByteBuffer.allocate(1);
                                channel.read(oneByte, checkPos);
                                oneByte.flip();
                                if (oneByte.get() != boundaryBytes[j]) {
                                    match = false;
                                    break;
                                }
                            }
                        }
                        
                        if (match) {
                            boundaryPositions.add(position + i);
                            // Optimization: we could skip ahead, but simple scan is safer for now
                            // i += boundaryBytes.length - 1; 
                        }
                    }
                }
                
                // Prepare for next chunk
                // We must overlap to ensure we don't miss a boundary starting near the end of this buffer
                // but not fully contained.
                // Actually with the logic above (peek read), strictly non-overlapping chunks *could* work 
                // IF we check every byte.
                // BUT, to avoid re-reading or complex peeking logic often, let's just overlap.
                
                long overlap = boundaryBytes.length - 1;
                long advance = bytesRead - overlap;
                if (advance <= 0) advance = 1; // Progress at least 1 byte if buffer is tiny (should not happen with 64KB)
                
                // Special case: if we are at EOF, we advance fully to exit loop
                if (position + bytesRead >= fileSize) {
                    advance = bytesRead;
                }
                
                position += advance;
            }
            
            if (boundaryPositions.size() < 2) return parts;
            
            for (int i = 0; i < boundaryPositions.size() - 1; i++) {
                long start = boundaryPositions.get(i) + boundaryBytes.length;
                long end = boundaryPositions.get(i+1);
                 
                // CRLF check needs random access reading
                // We cannot use MappedByteBuffer, so we use channel reads.
                
                // Check start + 2 for CRLF or --
                if (start + 2 <= fileSize) {
                   java.nio.ByteBuffer twoBytes = java.nio.ByteBuffer.allocate(2);
                   channel.read(twoBytes, start);
                   twoBytes.flip();
                   byte b1 = twoBytes.get();
                   byte b2 = twoBytes.get();
                   if (b1 == '\r' && b2 == '\n') start += 2;
                   else if (b1 == '-' && b2 == '-') continue; // end of multipart
                }

                // Check end - 2 for CRLF
                if (end - 2 >= start) {
                   java.nio.ByteBuffer twoBytes = java.nio.ByteBuffer.allocate(2);
                   channel.read(twoBytes, end - 2);
                   twoBytes.flip();
                   if (twoBytes.get() == '\r' && twoBytes.get() == '\n') end -= 2;
                }
                 
                if (end <= start) continue;
                 
                // Find headers split (\r\n\r\n) from 'start'
                // We scan from start up to a reasonable header limit (e.g., 8KB) or 'end'.
                long headerLimit = Math.min(end, start + 8192);
                long split = -1;
                
                java.nio.ByteBuffer headBuf = java.nio.ByteBuffer.allocate((int)(headerLimit - start));
                channel.read(headBuf, start);
                headBuf.flip();
                
                int len = headBuf.remaining();
                for (int k = 0; k < len - 3; k++) {
                    if (headBuf.get(k) == '\r' && headBuf.get(k+1) == '\n' && headBuf.get(k+2) == '\r' && headBuf.get(k+3) == '\n') {
                        split = start + k;
                        break;
                    }
                }
                 
                if (split != -1) {
                    int headerLen = (int)(split - start);
                    byte[] headerBytes = new byte[headerLen];
                    // We can re-read or extract from headBuf
                    headBuf.position(0);
                    headBuf.get(headerBytes, 0, headerLen);
                    
                    String headerStr = new String(headerBytes, StandardCharsets.US_ASCII);
                    Map<String, String> headers = parseHeaders(headerStr);
                     
                    String contentDisposition = headers.get("content-disposition");
                    String name = null;
                    String filename = null;
                     
                    if (contentDisposition != null) {
                        for (String param : contentDisposition.split(";")) {
                            param = param.trim();
                            if (param.startsWith("name=")) {
                                name = unquote(param.substring(5));
                            } else if (param.startsWith("filename=")) {
                                filename = unquote(param.substring(9));
                            }
                        }
                    }
                     
                    long partBodyStart = split + 4;
                    long partBodyLen = end - partBodyStart;
                     
                    parts.add(new MultiPart(name, filename, headers, file, partBodyStart, partBodyLen));
                }
            }
        }
        
        return parts;
    }
}
