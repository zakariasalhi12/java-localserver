# Java Local Server Documentation

## Overview

This is a high-performance, non-blocking HTTP server written in Java using NIO (New I/O) for asynchronous I/O operations. The server supports multiple virtual hosts, static file serving, CGI script execution, file uploads, redirects, and custom error pages.

## Architecture

### High-Level Flow

```
Config File (config.conf)
    ↓
ConfigLoader → AppConfig
    ↓
BootstrapApp
    ↓
ServerSocketChannel (NIO Selector)
    ↓
ConnectionHandler (per connection)
    ↓
RequestParser (incremental parsing)
    ↓
Router (route matching)
    ↓
HttpHandler (StaticFileHandler, CGIHandler, RedirectHandler)
    ↓
Response (sent back to client)
```

### Core Design Principles

1. **Single-Threaded Event Loop**: Uses Java NIO Selector with a single event loop thread for handling all I/O operations
2. **Non-Blocking I/O**: All socket operations are non-blocking to maximize throughput
3. **Incremental Parsing**: HTTP requests are parsed incrementally as data arrives
4. **Virtual Host Support**: Multiple servers can be configured on different ports/hostnames
5. **Async CGI**: CGI scripts run in separate threads to avoid blocking the main event loop

## Request Processing Flow

### 1. Server Startup (`Main.java` → `BootstrapApp.java`)

1. **Configuration Loading**: 
   - `Main.main()` accepts `-c <config-file>` argument
   - `ConfigLoader.load()` reads and parses the configuration file
   - `ConfigParser` parses the configuration into `AppConfig` object

2. **Server Initialization**:
   - `BootstrapApp.start()` creates a NIO `Selector`
   - For each `ServerConfig` in the configuration:
     - Creates a logical `Server` instance
     - Registers routes with appropriate handlers (`StaticFileHandler`, `CGIHandler`, `RedirectHandler`)
     - Binds `ServerSocketChannel` to configured ports
     - Registers channels with the selector for `OP_ACCEPT` events

3. **Event Loop**:
   - Main loop continuously calls `selector.select(1000)`
   - Processes three types of events:
     - **ACCEPT**: New client connections
     - **READ**: Incoming data from clients
     - **WRITE**: Ready to send data to clients

### 2. Connection Acceptance (`accept()`)

When a new client connects:

1. `ServerSocketChannel.accept()` creates a new `SocketChannel`
2. Channel is configured as non-blocking
3. A `ConnectionContext` is created to track the connection state:
   - `SocketChannel` reference
   - `RequestParser` instance (with `BodySizeResolver` for host-specific limits)
   - Connection phase (READING, WRITING, CLOSED)
4. Channel is registered with selector for `OP_READ` events

### 3. Request Reading (`read()`)

1. **Data Reading**:
   - Reads up to 8192 bytes into a `ByteBuffer`
   - If `read()` returns -1, connection is closed

2. **Incremental Parsing** (`RequestParser.parse()`):
   - **REQUEST_LINE**: Parses `METHOD PATH PROTOCOL`
     - Validates HTTP version (must be HTTP/1.1)
     - Validates HTTP method
   - **HEADERS**: Parses header lines until empty line
     - Headers stored in case-insensitive map
     - Validates `Host` header is present
   - **BODY**: Determines body reading strategy:
     - **Chunked Transfer-Encoding**: Uses `ChunkedBodyReader`
     - **Content-Length**: Uses `FixedLengthReader`
     - **No body**: Empty body reader
   - **FINISHED**: Request object is constructed

3. **Multipart Parsing** (if applicable):
   - If `Content-Type` is `multipart/form-data`, extracts boundary
   - `MultipartParser` parses the body into `MultiPart` objects
   - Parts are attached to the `Request` object

4. **Dispatch**: Once parsing is complete, `dispatch()` is called

### 4. Request Routing (`dispatch()`)

1. **Server Resolution**:
   - Extracts hostname from `Host` header
   - Looks up server in `hostMap`
   - Falls back to `defaultServer` if host not found

2. **Route Matching** (`Router.getHandler()`):
   - **Exact Match**: Checks if path exactly matches a route
   - **Longest Prefix Match**: Finds the route with the longest matching prefix
   - **Not Found**: Returns `NotFoundHandler` (returns 404)

3. **Handler Selection**:
   - Based on route configuration:
     - **Redirect**: `RedirectHandler` (returns 3xx with Location header)
     - **CGI**: `CGIHandler` (executes scripts asynchronously)
     - **Static**: `StaticFileHandler` (serves files)

### 5. Response Generation

#### Static File Handler (`StaticFileHandler`)

**GET Requests**:
1. Resolves file path relative to route root
2. Security checks:
   - URL decoding
   - Null byte detection
   - Path traversal prevention (`resolveSafeRealPath()`)
   - Symlink escape prevention
3. Directory handling:
   - Checks for index files (`index.html`, etc.)
   - If `autoIndex` enabled, generates directory listing HTML
   - Otherwise returns 403
4. File serving:
   - Sets `Content-Type` using `Files.probeContentType()`
   - Uses `FileResponseWriter` for chunked streaming
   - Large files are streamed without loading into memory

**POST Requests**:
1. **Multipart Upload**:
   - Extracts files from `MultiPart` objects
   - Sanitizes filenames (prevents `..`, `/`, `\`)
   - Writes files to target directory
   - Creates directory if it doesn't exist
   - Returns 201 with list of created files
2. **Simple Upload**:
   - Writes request body directly to file
   - Creates parent directories if needed
   - Returns 201

**DELETE Requests**:
1. Checks if file exists
2. Deletes file (directories return 403 for safety)
3. Returns 204 (No Content)

#### CGI Handler (`CGIHandler`)

1. **Synchronous Check**:
   - `shouldHandleAsync()` checks if file extension matches CGI handler
   - If yes, throws exception (must use async path)

2. **Asynchronous Execution** (`handleAsync()`):
   - Creates `CGIRequestTask` (runnable)
   - Starts in separate thread
   - Returns immediately (non-blocking)

#### CGI Request Task (`CGIRequestTask`)

Runs in a separate thread to avoid blocking the event loop:

1. **Process Startup** (`startProcess()`):
   - Resolves script path relative to route root
   - Validates script file exists
   - Determines file extension
   - Looks up interpreter from `cgiHandlers` map
   - Falls back to `StaticFileHandler` if no handler configured
   - Creates `ProcessBuilder` with interpreter and script
   - Sets up CGI environment variables:
     - `REQUEST_METHOD`
     - `CONTENT_LENGTH`
     - `CONTENT_TYPE`
     - `SCRIPT_FILENAME`
     - `SCRIPT_NAME`
     - `QUERY_STRING`
     - `PYTHONUNBUFFERED=1` (for Python scripts)

2. **State Machine**:
   - **WRITE_STDIN**: Writes request body to process stdin (8KB chunks)
   - **READ_STDOUT**: Reads process stdout (8KB chunks)
   - **DONE**: Process finished, parse output

3. **Output Parsing** (`parseOutput()`):
   - Looks for `\r\n\r\n` separator (end of headers)
   - Parses CGI headers:
     - `Status: XXX` → sets response status
     - `Header-Name: value` → sets response headers
   - Remaining data is response body
   - If no headers found, entire output is body (status 200)

4. **Response Queueing**:
   - Creates `ResponseTask` with client channel and response
   - Adds to `responseQueue` (thread-safe queue)
   - Main event loop processes queue and writes responses

#### Redirect Handler (`RedirectHandler`)

1. Extracts redirect code and target from route config
2. Validates code is 3xx
3. Sets `Location` header
4. Returns empty body

### 6. Response Writing

**Synchronous Responses**:
- Response is converted to bytes via `Response.toBytes()`
- Written directly to `SocketChannel`
- `afterResponse()` handles connection lifecycle

**Streaming Responses** (`FileResponseWriter`):
- Response has `ResponseWriter` set
- `isStreaming()` returns true
- Connection phase set to `WRITING`
- Selector interest changed to `OP_WRITE`
- `write()` method called when channel is writable
- Streams file in chunks until complete

**CGI Responses**:
- Added to `responseQueue` by CGI thread
- Main event loop polls queue
- Writes response when channel is ready

### 7. Connection Lifecycle (`afterResponse()`)

1. **Keep-Alive Check**:
   - Checks `Connection` header
   - If not "close", connection is kept alive

2. **Keep-Alive Handling**:
   - Resets `RequestParser` state
   - Clears request object
   - Sets phase back to `READING`
   - Changes selector interest to `OP_READ`
   - Connection ready for next request

3. **Connection Close**:
   - If `Connection: close` or error occurred:
   - `close()` cancels selection key and closes channel

## CGI (Common Gateway Interface) - Detailed Guide

### What is CGI?

CGI allows the web server to execute external programs (scripts) and return their output as HTTP responses. In this server, CGI scripts run in separate threads to avoid blocking the main event loop.

### How CGI Works in This Server

#### 1. Configuration

CGI is enabled per route in the configuration file:

```conf
location /cgi {
    root ./cgi;                    # Directory containing scripts
    methods GET POST;              # Allowed HTTP methods
    cgi .py /usr/bin/python3;     # Map .py extension to Python interpreter
}
```

**Key Points:**
- `cgi <extension> <interpreter>` maps file extensions to interpreters
- Multiple extensions can be configured: `cgi .py /usr/bin/python3; cgi .sh /bin/bash;`
- Scripts must be in the `root` directory (or subdirectories)
- The route path determines the URL prefix

#### 2. Request Routing to CGI

When a request arrives:

1. **Route Matching**: Router finds the matching route (e.g., `/cgi`)
2. **Handler Selection**: If route has `cgi` directives, `CGIHandler` is registered
3. **Extension Check**: `CGIHandler.shouldHandleAsync()` checks if requested file has a configured extension
4. **Async Execution**: If match found, `handleAsync()` is called (runs in separate thread)

#### 3. Script Execution Process (`CGIRequestTask`)

The CGI execution happens in a separate thread with a state machine:

**State 1: WRITE_STDIN** - Writing Request Body
- Reads request body in 8KB chunks
- Writes to process's stdin
- When body is fully written, closes stdin and moves to next state

**State 2: READ_STDOUT** - Reading Script Output
- Reads script's stdout in 8KB chunks
- Buffers all output
- When process terminates, parses the output

**State 3: DONE** - Processing Complete
- Output is parsed and response is queued

#### 4. Process Startup (`startProcess()`)

```java
ProcessBuilder pb = new ProcessBuilder(interpreter, "-u", scriptPath);
```

**Process Creation:**
- **Interpreter**: The configured interpreter (e.g., `/usr/bin/python3`)
- **Arguments**: `-u` flag (unbuffered mode for Python), then script path
- **Working Directory**: Set to script's parent directory
- **Environment Variables**: CGI standard variables are set

**Environment Variables Set:**

| Variable | Source | Description |
|----------|--------|-------------|
| `REQUEST_METHOD` | Request method | GET, POST, DELETE, etc. |
| `CONTENT_LENGTH` | Request body length | Size of request body in bytes |
| `CONTENT_TYPE` | Content-Type header | MIME type of request body |
| `SCRIPT_FILENAME` | Resolved file path | Absolute path to script file |
| `SCRIPT_NAME` | Request path | URL path that invoked the script |
| `QUERY_STRING` | Query parameters | URL-encoded query string (e.g., `name=value&age=30`) |
| `PYTHONUNBUFFERED` | Always set | Set to `1` for Python scripts |

**Path Resolution:**
1. Request path: `/cgi/test.py`
2. Route path: `/cgi`
3. Relative path: `test.py`
4. Resolved: `./cgi/test.py` (canonical path)

#### 5. Output Parsing (`parseOutput()`)

CGI scripts output HTTP headers followed by body, separated by `\r\n\r\n`:

**Format 1: With Headers (Recommended)**
```
Status: 200 OK\r\n
Content-Type: text/html\r\n
Set-Cookie: session=abc123\r\n
\r\n
<html>...</html>
```

**Format 2: Headers Only (Body Empty)**
```
Content-Type: text/plain\r\n
\r\n
```

**Format 3: No Headers (Body Only)**
```
Hello World
```

**Parsing Logic:**
1. Searches for `\r\n\r\n` separator
2. If found:
   - Parses header lines
   - `Status: XXX` → Sets HTTP status code
   - `Header-Name: value` → Sets response headers
   - Remaining data → Response body
3. If not found:
   - Entire output is treated as body
   - Status defaults to 200

#### 6. Response Delivery

- Response is wrapped in `ResponseTask`
- Added to thread-safe `responseQueue`
- Main event loop polls queue and writes responses
- Client receives the HTTP response

### Writing CGI Scripts

#### Python Example

**Basic Script** (`cgi/hello.py`):
```python
#!/usr/bin/env python3
import os

# Read environment variables
method = os.environ.get("REQUEST_METHOD", "GET")
query = os.environ.get("QUERY_STRING", "")

# Output headers
print("Content-Type: text/html")
print()  # Empty line separates headers from body

# Output body
print(f"<h1>Hello from CGI!</h1>")
print(f"<p>Method: {method}</p>")
print(f"<p>Query: {query}</p>")
```

**POST Request Handler** (`cgi/test-cgi.py`):
```python
#!/usr/bin/env python3
import os
import sys
from urllib.parse import parse_qs

# Parse query string
qs = parse_qs(os.environ.get("QUERY_STRING", ""))
name = qs.get("name", [""])[0]
age = qs.get("age", [""])[0]

# Read POST body
try:
    length = int(os.environ.get("CONTENT_LENGTH", 0))
except ValueError:
    length = 0

post_body = sys.stdin.read(length) if length > 0 else ""

# Output response
print("Content-Type: text/html")
print()
print(f"""
<!DOCTYPE html>
<html>
<head>
    <title>CGI Test</title>
</head>
<body>
    <h1>CGI Test</h1>
    <p>Query name: {name}</p>
    <p>Query age: {age}</p>
    <p>POST body: {post_body}</p>
</body>
</html>
""")
```

**Setting Cookies and Status** (`cgi/streaming.py`):
```python
#!/usr/bin/env python3
import sys

# Set multiple headers
sys.stdout.write("Set-Cookie: sessionId=abc123\r\n")
sys.stdout.write("Set-Cookie: sessionId1=abc123\r\n")
sys.stdout.write("Content-Type: text/plain\r\n")
sys.stdout.write("\r\n")  # End of headers

# Output body
print("Hello World")
```

#### Script Requirements

1. **Shebang Line**: First line should specify interpreter:
   ```python
   #!/usr/bin/env python3
   ```
   Or:
   ```bash
   #!/bin/bash
   ```

2. **Executable Permissions**: Scripts must be executable:
   ```bash
   chmod +x cgi/hello.py
   ```

3. **Output Format**:
   - Headers first (one per line)
   - Empty line (`\r\n` or `\n\n`) separates headers from body
   - Body follows

4. **Error Handling**: Scripts should handle missing environment variables gracefully

### Testing CGI Scripts

#### 1. GET Request
```bash
# Simple GET
curl http://localhost:8080/cgi/hello.py

# With query parameters
curl "http://localhost:8080/cgi/test-cgi.py?name=John&age=30"
```

#### 2. POST Request
```bash
# POST with body
curl -X POST http://localhost:8080/cgi/test-cgi.py \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "data=test"

# POST with JSON
curl -X POST http://localhost:8080/cgi/api.py \
  -H "Content-Type: application/json" \
  -d '{"key": "value"}'
```

#### 3. Browser Testing
- Navigate to: `http://localhost:8080/cgi/hello.py`
- For POST: Create an HTML form that submits to the script

### Fallback Behavior

If a file doesn't match any CGI extension:
- **Fallback Handler**: `StaticFileHandler` is used (serves file as static content)
- This allows mixing static files and CGI scripts in the same directory

Example:
- `/cgi/script.py` → Executed as CGI (if `.py` is configured)
- `/cgi/style.css` → Served as static file

### Security Considerations

1. **Path Validation**: Script paths are validated to prevent directory traversal
2. **File Existence**: Script must exist and be a regular file
3. **Extension Matching**: Only configured extensions are executed
4. **Process Isolation**: Each request spawns a new process
5. **Resource Limits**: No built-in timeout (process runs until completion)

### Performance Notes

- **Process Overhead**: Each CGI request spawns a new process (expensive)
- **Threading**: CGI runs in separate threads (doesn't block event loop)
- **Buffering**: Output is buffered until process completes
- **Concurrency**: Multiple CGI requests can run simultaneously

### Troubleshooting

**Script Not Executing:**
1. Check file extension matches configuration
2. Verify script has executable permissions
3. Check interpreter path is correct
4. Ensure script file exists in root directory

**404 Error:**
- Script file not found at expected path
- Check route `root` directory matches script location

**403 Error:**
- File extension not configured in route
- Add `cgi .py /usr/bin/python3;` to route config

**500 Error:**
- Script execution failed
- Check script syntax
- Verify interpreter is installed
- Check script output format (headers + body)

**Empty Response:**
- Script may not be outputting anything
- Ensure script writes to stdout
- Check for buffering issues (use `-u` flag for Python)

## Key Components

### Configuration System

**ConfigLoader**: Loads configuration file from disk
**ConfigParser**: Parses configuration syntax into Java objects
**AppConfig**: Top-level configuration container
**ServerConfig**: Represents a virtual server (host, ports, routes, error pages)
**RouteConfig**: Represents a route (path, root, methods, CGI handlers, redirects)

### HTTP Components

**Request**: Immutable request object containing:
- HTTP method
- Path and query parameters
- Headers
- Body (byte array)
- Multipart parts (if applicable)

**Response**: Mutable response object:
- Status code and message
- Headers (supports multiple values)
- Body (byte array or streaming writer)
- Auto-generates `Content-Length` if not set

**Router**: Route matching engine:
- Exact match first
- Longest prefix match fallback
- Returns `NotFoundHandler` if no match

### Parsing Components

**RequestParser**: State machine for incremental HTTP parsing:
- Handles partial data (multiple reads)
- Supports chunked and fixed-length bodies
- Validates HTTP version and method
- Parses multipart data

**BodyReader**: Abstract interface for reading request bodies:
- `FixedLengthReader`: Reads exact number of bytes
- `ChunkedBodyReader`: Parses chunked transfer encoding

**MultipartParser**: Parses `multipart/form-data` bodies:
- Extracts boundary from Content-Type
- Parses parts with headers and body
- Handles nested boundaries

### Server Components

**BootstrapApp**: Main application class:
- Manages selector and event loop
- Handles connection lifecycle
- Routes requests to appropriate handlers
- Processes response queue

**Server**: Logical server instance:
- Represents a virtual host
- Contains router with routes
- Has error pages and body size limits

**ConnectionContext**: Per-connection state:
- Socket channel reference
- Request parser instance
- Current request/response
- Connection phase (READING/WRITING/CLOSED)

### Handler Components

**HttpHandler**: Interface for request handlers
**StaticFileHandler**: Serves static files with security checks
**CGIHandler**: Manages CGI script execution
**CGIRequestTask**: Runnable task for async CGI execution
**RedirectHandler**: Handles HTTP redirects

## Security Features

### Path Traversal Prevention

1. **URL Decoding**: Decodes URL-encoded paths before processing
2. **Null Byte Detection**: Rejects paths containing null bytes
3. **Path Normalization**: Uses `Path.normalize()` to resolve `..` and `.`
4. **Root Validation**: Ensures resolved path stays within root directory
5. **Symlink Protection**: Uses `toRealPath()` to resolve symlinks and validate they don't escape root

### File Upload Security

1. **Filename Sanitization**: Rejects filenames containing `..`, `/`, or `\`
2. **Directory Creation**: Only creates directories within configured root
3. **Content Validation**: Can be extended to validate file types

### Body Size Limits

1. **Host-Specific Limits**: Each server can have different `client_max_body_size`
2. **Early Rejection**: Large bodies are rejected before full parsing
3. **Chunked Encoding Limits**: Chunked bodies respect size limits

## Error Handling

### Error Pages

- Custom error pages can be configured per server
- Falls back to default error pages if custom page not found
- Error pages are HTML files served with appropriate status code

### Exception Handling

- **BadRequestException**: Returns 400 (invalid request format)
- **PayloadTooLargeException**: Returns 413 (body too large)
- **SecurityException**: Returns 403 (path traversal attempt)
- **IOException**: Returns 500 (server error)

## Performance Optimizations

1. **Non-Blocking I/O**: Single thread handles thousands of connections
2. **Incremental Parsing**: Doesn't wait for full request before processing
3. **Streaming Responses**: Large files streamed without loading into memory
4. **Async CGI**: CGI scripts don't block event loop
5. **Connection Reuse**: Keep-Alive allows multiple requests per connection
6. **Chunked Transfer**: Efficient for unknown-length responses

## Configuration Example

```conf
server {
    host 0.0.0.0;
    ports 8080 8081;
    server_name api.localhost;
    client_max_body_size 10485760;  # 10 MB

    error_page 404 error_pages/404.html;

    location / {
        root ./www;
        methods GET POST DELETE;
        index index.html;
        autoindex on;
        cgi .py /usr/bin/python3;
    }

    location /upload {
        root ./upload;
        methods GET POST DELETE;
        autoindex off;
    }

    location /old {
        redirect 301 /new;
    }
}
```

## Threading Model

- **Main Thread**: Event loop (selector operations, request parsing, routing)
- **CGI Threads**: One thread per CGI request (blocking I/O with process)
- **Response Queue**: Thread-safe queue for CGI responses

## Limitations

1. **Single Event Loop**: All I/O operations run on one thread (can be bottleneck)
2. **CGI Overhead**: Each CGI request spawns a new process
3. **No HTTPS**: Only HTTP/1.1 supported
4. **Limited HTTP Methods**: Supports GET, POST, DELETE (others return 405)
5. **No Authentication**: No built-in authentication/authorization

## Future Enhancements

Potential improvements:
- Multi-threaded event loops (worker threads)
- HTTPS/TLS support
- WebSocket support
- More HTTP methods (PUT, PATCH, etc.)
- Authentication middleware
- Request/response compression
- Caching layer
- Rate limiting
