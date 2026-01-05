package handlers;

import config.RouteConfig;
import http.HttpHandler;
import http.Request;
import http.Response;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.concurrent.TimeUnit;


// We need to make cgi non blocking by using async pipe for example
public class CGIHandler implements HttpHandler {
    private final RouteConfig config;
    private final HttpHandler fallbackHandler;

    public CGIHandler(RouteConfig config, HttpHandler fallbackHandler) {
        this.config = config;
        this.fallbackHandler = fallbackHandler;
    }

    @Override
    public void handle(Request request, Response response) throws IOException {
        String reqPath = request.getPath();
        String routePath = config.getPath();

        // Relativize path
        String relativePath = reqPath.startsWith(routePath) ? reqPath.substring(routePath.length()) : reqPath;
        if (relativePath.startsWith("/"))
            relativePath = relativePath.substring(1);

        Path scriptPath = Paths.get(config.getRoot(), relativePath);

        if (!Files.exists(scriptPath)) {
            response.setStatus(404);
            return;
        }

        // Find interpreter
        String extension = "";
        int i = scriptPath.toString().lastIndexOf('.');
        if (i > 0) {
            extension = scriptPath.toString().substring(i);
        }

        String interpreter = config.getCgiHandlers().get(extension);
        if (interpreter == null) {
            if (fallbackHandler != null) {
                fallbackHandler.handle(request, response);
                return;
            }
            response.setStatus(403); // CGI not configured for this extension
            return;
        }

        try {
            // Setup Process
            ProcessBuilder pb = new ProcessBuilder(interpreter, scriptPath.toAbsolutePath().toString());
            Map<String, String> env = pb.environment();

            // Set CGI Environment Variables
            env.put("REQUEST_METHOD", request.getMethod().toString());
            env.put("CONTENT_LENGTH", String.valueOf(request.getBody().length));
            env.put("CONTENT_TYPE", request.getHeader("Content-Type") != null ? request.getHeader("Content-Type") : "");
            env.put("SCRIPT_FILENAME", scriptPath.toAbsolutePath().toString());

            StringBuilder qs = new StringBuilder();

            for (Map.Entry<String, String> entry : request.getQueryParams().entrySet()) {
                if (!qs.isEmpty())
                    qs.append("&");
                qs.append(entry.getKey())
                        .append("=")
                        .append(entry.getValue());
            }

            env.put("QUERY_STRING", qs.toString());

            pb.directory(scriptPath.getParent().toFile());

            Process process = pb.start();

            // Write Body to stdin
            if (request.getBody().length > 0) {
                try (var stdin = process.getOutputStream()) {
                    stdin.write(request.getBody());
                }
            }

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream stdout = process.getInputStream()) {
                byte[] buf = new byte[1024];
                int n;
                while ((n = stdout.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
            }

            boolean finished = process.waitFor(5, TimeUnit.SECONDS);
            if (!finished) {
                process.destroy();
                response.setStatus(504); // Gateway Timeout
                return;
            }

            // Parse Output
            byte[] fullOutput = out.toByteArray();

            // Find header split (\r\n\r\n) called "Message Header" in CGI
            int split = -1;
            for (int k = 0; k < fullOutput.length - 3; k++) {
                if (fullOutput[k] == '\r' && fullOutput[k + 1] == '\n' &&
                        fullOutput[k + 2] == '\r' && fullOutput[k + 3] == '\n') {
                    split = k;
                    break;
                }
            }

            if (split != -1) {
                // Headers present
                String rawHeaders = new String(fullOutput, 0, split, StandardCharsets.US_ASCII);
                byte[] body = new byte[fullOutput.length - (split + 4)];
                System.arraycopy(fullOutput, split + 4, body, 0, body.length);

                // Parse headers to find Status? CGI typically "Status: 200 OK"
                String[] lines = rawHeaders.split("\r\n");
                for (String line : lines) {
                    if (line.toLowerCase().startsWith("status:")) {
                        String statusPart = line.substring(7).trim(); // "200 OK"
                        String codeStr = statusPart.split(" ")[0];
                        try {
                            response.setStatus(Integer.parseInt(codeStr));
                        } catch (NumberFormatException e) {
                        }
                    } else if (line.contains(":")) {
                        int idx = line.indexOf(':');
                        response.setHeader(line.substring(0, idx).trim(), line.substring(idx + 1).trim());
                    }
                }

                response.setBody(body);
                if (response.getStatus() == 0)
                    response.setStatus(200); // Default if script didn't set status

            } else {
                // No headers? Treat as body? Or error?
                // Simple CGI apps might just output body.
                response.setStatus(200);
                response.setBody(fullOutput);
            }

        } catch (Exception e) {
            e.printStackTrace();
            response.setStatus(500);
        }
    }
}
