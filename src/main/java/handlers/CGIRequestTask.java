package handlers;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.SocketChannel;
import java.util.Map;
import java.util.Queue;

import config.RouteConfig;
import http.Request;
import http.Response;
import server.ResponseTask;

public class CGIRequestTask implements Runnable {

    private final Request request;
    private final SocketChannel client;
    private final RouteConfig config;
    private final Queue<ResponseTask> responseQueue;
    private final http.HttpHandler fallbackHandler;

    private Process process;
    private final ByteArrayInputStream bodyInput;
    private final ByteArrayOutputStream stdoutBuffer = new ByteArrayOutputStream();

    private enum State {WRITE_STDIN, READ_STDOUT, DONE}
    private State state = State.WRITE_STDIN;

    public CGIRequestTask(Request request, SocketChannel client, Queue<ResponseTask> responseQueue, RouteConfig config, http.HttpHandler fallbackHandler) {
        this.request = request;
        this.client = client;
        this.responseQueue = responseQueue;
        this.config = config;
        this.fallbackHandler = fallbackHandler;
        this.bodyInput = new ByteArrayInputStream(request.getBody());
    }

    @Override
    public void run() {
        try {
            if (!startProcess()) return;

            while (state != State.DONE) {
                if (state == State.WRITE_STDIN) writeStdin();
                if (state == State.READ_STDOUT) readStdout();
            }

        } catch (Exception e) {
            e.printStackTrace();
            pushResponse(500, ("Internal CGI Error: " + e.getMessage()).getBytes());
        } finally {
            cleanup();
        }
    }

    private boolean startProcess() throws IOException {
        String routePath = config.getPath();
        String requestPath = request.getPath();

        String relativePath = requestPath.startsWith(routePath) ? requestPath.substring(routePath.length()) : requestPath;
        if (relativePath.startsWith("/")) relativePath = relativePath.substring(1);

        String scriptPath = new File(config.getRoot(), relativePath).getCanonicalPath();

        File scriptFile = new File(scriptPath);
        if (!scriptFile.exists() || !scriptFile.isFile()) {
            pushResponse(404, ("CGI Script not found: " + scriptPath).getBytes());
            return false;
        }

        String extension = "";
        int i = scriptPath.lastIndexOf('.');
        if (i > 0) extension = scriptPath.substring(i);

        String interpreter = config.getCgiHandlers().get(extension);
        if (interpreter == null) {
            if (fallbackHandler != null) {
                // Execute fallback synchronously in this thread
                Response res = new Response();
                try {
                    fallbackHandler.handle(request, res);
                    // Preserve cookies, update session, and increment counter after handling
                    handleSessionAndCookies(res);
                    responseQueue.add(new ResponseTask(client, res));
                } catch (Exception e) {
                    pushResponse(500, ("Fallback Error: " + e.getMessage()).getBytes());
                }
                return false;
            }
            pushResponse(403, ("CGI not configured for extension: " + extension).getBytes());
            return false;
        }

        ProcessBuilder pb = new ProcessBuilder(interpreter, "-u", scriptPath);
        Map<String, String> env = pb.environment();

        env.put("REQUEST_METHOD", request.getMethod().toString());
        env.put("CONTENT_LENGTH", String.valueOf(request.getBody().length));
        env.put("CONTENT_TYPE", request.getHeader("Content-Type") != null ? request.getHeader("Content-Type") : "");
        env.put("SCRIPT_FILENAME", scriptPath);
        env.put("SCRIPT_NAME", requestPath);
        env.put("PYTHONUNBUFFERED", "1");

        StringBuilder qs = new StringBuilder();
        for (Map.Entry<String, String> entry : request.getQueryParams().entrySet()) {
            if (qs.length() > 0) qs.append("&");
            qs.append(entry.getKey()).append("=").append(entry.getValue());
        }
        env.put("QUERY_STRING", qs.toString());

        pb.directory(scriptFile.getParentFile());

        process = pb.start();
        return true;
    }

    private void writeStdin() throws IOException {
        OutputStream stdin = process.getOutputStream();
        byte[] buf = new byte[8192];
        int read = bodyInput.read(buf);
        if (read > 0) {
            stdin.write(buf, 0, read);
        } else {
            stdin.close();
            state = State.READ_STDOUT;
        }
    }

    private void readStdout() throws IOException {
        InputStream stdout = process.getInputStream();
        byte[] buf = new byte[8192];
        int n = stdout.read(buf);
        if (n > 0) stdoutBuffer.write(buf, 0, n);

        if (!process.isAlive()) {
            while (stdout.available() > 0) {
                n = stdout.read(buf);
                if (n > 0) stdoutBuffer.write(buf, 0, n);
            }
            parseOutput(stdoutBuffer.toByteArray());
            state = State.DONE;
        }
    }

    private void parseOutput(byte[] fullOutput) {
        Response res = new Response();

        if (fullOutput.length == 0) {
            res.setStatus(200);
            // Preserve cookies, update session, and increment counter
            handleSessionAndCookies(res);
            responseQueue.add(new ResponseTask(client, res));
            return;
        }

        int split = -1;
        for (int k = 0; k < fullOutput.length - 3; k++) {
            if (fullOutput[k] == '\r' && fullOutput[k + 1] == '\n' &&
                fullOutput[k + 2] == '\r' && fullOutput[k + 3] == '\n') {
                split = k;
                break;
            }
        }

        if (split != -1) {
            String rawHeaders = new String(fullOutput, 0, split);
            byte[] body = new byte[fullOutput.length - (split + 4)];
            System.arraycopy(fullOutput, split + 4, body, 0, body.length);

            for (String line : rawHeaders.split("\r\n")) {
                if (line.toLowerCase().startsWith("status:")) {
                    try {
                        int code = Integer.parseInt(line.substring(7).trim().split(" ")[0]);
                        res.setStatus(code);
                    } catch (Exception ignored) {}
                } else if (line.contains(":")) {
                    int idx = line.indexOf(':');
                    res.setHeader(line.substring(0, idx).trim(), line.substring(idx + 1).trim());
                }
            }

            res.setBody(body);
            if (res.getStatus() == 0) res.setStatus(200);
        } else {
            res.setStatus(200);
            res.setBody(fullOutput);
        }

        // Preserve cookies, update session, and increment counter for CGI responses
        handleSessionAndCookies(res);

        responseQueue.add(new ResponseTask(client, res));
    }

    /**
     * Handles session management, preserves all cookies, and increments counter in session
     */
    private void handleSessionAndCookies(Response res) {
        // Preserve all cookies from request to response (except session cookie)
        Map<String, String> requestCookies = request.getAllCookies();
        String sessionCookieName = "JSESSIONID"; // SessionManager uses this
        
        for (Map.Entry<String, String> entry : requestCookies.entrySet()) {
            String cookieName = entry.getKey();
            String cookieValue = entry.getValue();
            
            // Skip session cookie - it will be set separately with proper flags
            if (!sessionCookieName.equals(cookieName)) {
                // Preserve the cookie as-is
                res.setCookie(cookieName, cookieValue);
            }
        }
        
        // Update session cookie
        http.Session session = request.getSession();
        if (session != null) {
            res.setCookie(sessionCookieName, session.getSessionId(), "/", null, -1, true, false);
            
            // Increment counter in session (server-side)
            Object counterObj = session.getAttribute("counter");
            int counter = 0;

            if (counterObj instanceof Integer) {
                counter = (Integer) counterObj;
            } else if (counterObj != null) {
                try {
                    counter = Integer.parseInt(counterObj.toString());
                } catch (NumberFormatException e) {
                    counter = 0;
                }
            }

            // Increment counter
            counter++;

            // Store in session (server-side)
            session.setAttribute("counter", counter);
        }
    }

    private void pushResponse(int code, byte[] body) {
        Response res = new Response();
        res.setStatus(code);
        res.setBody(body);
        // Preserve cookies, update session, and increment counter even for error responses
        handleSessionAndCookies(res);
        responseQueue.add(new ResponseTask(client, res));
        state = State.DONE;
    }

    private void cleanup() {
        if (process != null) process.destroy();
    }
}
