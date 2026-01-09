# Session Management and Cookie Preservation Documentation

## Overview

This document explains the session management system and cookie preservation functionality implemented in the Java Local Server. The implementation provides:

1. **Server-side session management** - Secure session storage with automatic expiration
2. **Cookie preservation** - All cookies from requests are automatically forwarded to responses
3. **Counter functionality** - A visit counter stored securely in sessions

---

## Table of Contents

1. [Architecture](#architecture)
2. [Session Management](#session-management)
3. [Cookie Preservation](#cookie-preservation)
4. [Counter Implementation](#counter-implementation)
5. [Code Structure](#code-structure)
6. [Request/Response Flow](#requestresponse-flow)
7. [Examples](#examples)

---

## Architecture

### Components

1. **Session.java** - Represents a single user session with server-side storage
2. **SessionManager.java** - Manages all sessions (create, retrieve, expire, cleanup)
3. **Request.java** - Enhanced with cookie parsing and session access
4. **Response.java** - Enhanced with cookie setting methods
5. **BootstrapApp.java** - Main server application that orchestrates sessions and cookies
6. **CGIRequestTask.java** - Handles sessions and cookies for CGI requests

### Key Design Decisions

- **Server-side storage**: Session data is stored in memory on the server, not in client cookies
- **Session ID only**: Only the session ID (JSESSIONID) is sent to the client as a cookie
- **HttpOnly flag**: Session cookie is marked HttpOnly for security (prevents JavaScript access)
- **Automatic expiration**: Sessions expire after 30 minutes of inactivity
- **Cookie forwarding**: All non-session cookies are automatically preserved

---

## Session Management

### How Sessions Work

1. **Session Creation**
   - When a request arrives without a valid session ID, a new session is created
   - A unique session ID (UUID) is generated
   - Session is stored in server memory (ConcurrentHashMap for thread safety)

2. **Session Retrieval**
   - Request includes `JSESSIONID` cookie
   - SessionManager looks up the session by ID
   - If session exists and is not expired, it's returned
   - If session is expired or doesn't exist, a new one is created

3. **Session Expiration**
   - Sessions expire after 30 minutes of inactivity
   - Background thread cleans up expired sessions every 5 minutes
   - Expired sessions are automatically removed from memory

4. **Session Data Storage**
   - Session attributes are stored server-side as key-value pairs
   - Data is secure - users cannot modify it directly
   - Supports any object type (String, Integer, custom objects, etc.)

### Session Class (`http.Session`)

```java
// Key methods:
- getSessionId()           // Get unique session ID
- getAttribute(String)     // Get session data
- setAttribute(String, Object)  // Store session data
- removeAttribute(String)  // Remove session data
- isExpired()             // Check if session expired
```

### SessionManager Class (`http.SessionManager`)

```java
// Key methods:
- createSession()         // Create new session
- getSession(String)      // Get existing session by ID
- invalidateSession(String) // Remove session
- getSessionCookieName()  // Returns "JSESSIONID"
```

### Session Cookie Format

```
Set-Cookie: JSESSIONID=6f49b3249edf468aae2d1ffb4a3686fb; Path=/; HttpOnly
```

- **Name**: `JSESSIONID` (standard Java session cookie name)
- **Value**: Unique session ID (UUID without dashes)
- **Path**: `/` (available for entire site)
- **HttpOnly**: `true` (prevents JavaScript access for security)
- **Max-Age**: Not set (session cookie, expires when browser closes)

---

## Cookie Preservation

### How Cookie Preservation Works

1. **Request Processing**
   - All cookies from the `Cookie` header are parsed
   - Cookies are stored in a map for easy access

2. **Response Generation**
   - All cookies from the request are automatically added to the response
   - Exception: Session cookie (`JSESSIONID`) is handled separately with proper flags
   - Each cookie is sent as a separate `Set-Cookie` header

3. **Cookie Format**
   - Each cookie is formatted as: `Set-Cookie: name=value`
   - Multiple cookies result in multiple `Set-Cookie` headers (one per line)
   - This is the correct HTTP/1.1 format

### Request Cookie Parsing

The `Request` class provides two methods:

```java
// Get a specific cookie
String value = request.getCookie("cookieName");

// Get all cookies as a map
Map<String, String> allCookies = request.getAllCookies();
```

### Response Cookie Setting

The `Response` class provides cookie setting methods:

```java
// Simple cookie
response.setCookie("name", "value");

// Cookie with options
response.setCookie("name", "value", "/path", "domain.com", 3600, true, false);
// Parameters: name, value, path, domain, maxAge, httpOnly, secure
```

### Cookie Preservation Example

**Request:**
```
Cookie: test=testttt; otherCookie=value123; JSESSIONID=abc123
```

**Response:**
```
Set-Cookie: test=testttt
Set-Cookie: otherCookie=value123
Set-Cookie: JSESSIONID=xyz789; Path=/; HttpOnly
```

Note: The session cookie is updated with a new ID and proper security flags.

---

## Counter Implementation

### How the Counter Works

1. **Storage**: Counter is stored in the session (server-side), not in a client cookie
2. **Increment**: Counter increments by 1 on every request
3. **Persistence**: Counter persists across requests via the session
4. **Security**: Counter cannot be modified by the client (stored server-side)

### Counter Flow

1. Request arrives with session ID
2. Session is retrieved (or created if new)
3. Counter value is read from session: `session.getAttribute("counter")`
4. Counter is incremented: `counter++`
5. New value is stored back in session: `session.setAttribute("counter", counter)`
6. Session cookie is sent back to client

### Counter Access in Code

```java
// In any handler:
Session session = request.getSession();
Integer counter = (Integer) session.getAttribute("counter");
// counter will be null on first request, then 1, 2, 3, etc.
```

### Counter vs. Cookie Counter

| Feature | Session Counter (Current) | Cookie Counter (Old) |
|---------|--------------------------|---------------------|
| Storage | Server-side | Client-side |
| Security | Secure (can't be modified) | Insecure (user can modify) |
| Data Type | Any object | String only |
| Expiration | 30 minutes inactivity | Browser-dependent |
| Scalability | Good | Limited |

---

## Code Structure

### File Organization

```
src/main/java/
├── http/
│   ├── Session.java              # Session class
│   ├── SessionManager.java       # Session manager
│   ├── Request.java              # Request with cookie/session support
│   └── Response.java             # Response with cookie support
├── server/
│   └── BootstrapApp.java         # Main server with session/cookie logic
└── handlers/
    └── CGIRequestTask.java       # CGI handler with session/cookie support
```

### Key Methods in BootstrapApp

```java
// Session management
private void handleSession(Request req)
    - Gets or creates session for request
    - Attaches session to request object

// Cookie preservation
private void preserveAllCookies(Request req, Response res)
    - Reads all cookies from request
    - Adds them to response (except session cookie)

// Session cookie update
private void updateSessionCookie(Request req, Response res)
    - Sets JSESSIONID cookie with HttpOnly flag

// Counter increment
private void incrementCounterInSession(Request req, Response res)
    - Gets counter from session
    - Increments it
    - Stores back in session
```

### Key Methods in CGIRequestTask

```java
// Combined session and cookie handling
private void handleSessionAndCookies(Response res)
    - Preserves all cookies from request
    - Updates session cookie
    - Increments counter in session
```

---

## Request/Response Flow

### Regular Request Flow

```
1. Request arrives
   ↓
2. BootstrapApp.dispatch() called
   ↓
3. handleSession(req)
   - Check for JSESSIONID cookie
   - Get or create session
   - Attach to request
   ↓
4. Handler processes request
   - Can access: request.getSession()
   - Can read: session.getAttribute("counter")
   ↓
5. preserveAllCookies(req, res)
   - Read all cookies from request
   - Add to response (except JSESSIONID)
   ↓
6. updateSessionCookie(req, res)
   - Set JSESSIONID cookie with HttpOnly
   ↓
7. incrementCounterInSession(req, res)
   - Get counter from session
   - Increment
   - Store back
   ↓
8. Response sent to client
   - All cookies included
   - Session cookie updated
```

### CGI Request Flow

```
1. Request arrives
   ↓
2. BootstrapApp.dispatch() called
   ↓
3. handleSession(req) - same as regular
   ↓
4. CGI handler processes async
   ↓
5. CGIRequestTask.handleSessionAndCookies(res)
   - Preserves cookies
   - Updates session cookie
   - Increments counter
   ↓
6. Response added to queue
   ↓
7. Response sent to client
```

### Streaming Response Flow

For file downloads (streaming responses):

```
1. StaticFileHandler creates FileResponseWriter
   - Passes Response object to writer
   ↓
2. FileResponseWriter.write() called
   - Reads headers from Response object
   - Includes all Set-Cookie headers
   - Sends headers + file content
```

---

## Examples

### Example 1: First Request (No Session)

**Request:**
```
GET /index.html HTTP/1.1
Host: localhost:8080
Cookie: test=value123
```

**Server Processing:**
1. No JSESSIONID cookie → Create new session
2. Session ID generated: `abc123def456`
3. Counter starts at 0, increments to 1
4. Preserve `test=value123` cookie

**Response:**
```
HTTP/1.1 200 OK
Set-Cookie: test=value123
Set-Cookie: JSESSIONID=abc123def456; Path=/; HttpOnly
Content-Type: text/html
...
```

### Example 2: Subsequent Request (With Session)

**Request:**
```
GET /index.html HTTP/1.1
Host: localhost:8080
Cookie: test=value123; JSESSIONID=abc123def456
```

**Server Processing:**
1. JSESSIONID found → Retrieve session
2. Counter read from session: 1
3. Counter increments to 2
4. Preserve `test=value123` cookie
5. Update JSESSIONID cookie (same ID)

**Response:**
```
HTTP/1.1 200 OK
Set-Cookie: test=value123
Set-Cookie: JSESSIONID=abc123def456; Path=/; HttpOnly
Content-Type: text/html
...
```

### Example 3: Accessing Counter in Handler

```java
public class MyHandler implements HttpHandler {
    @Override
    public void handle(Request request, Response response) throws IOException {
        Session session = request.getSession();
        Integer counter = (Integer) session.getAttribute("counter");
        
        if (counter == null) {
            counter = 0;
        }
        
        String html = "<html><body>Visit #" + counter + "</body></html>";
        response.setBody(html.getBytes());
    }
}
```

### Example 4: Storing Custom Session Data

```java
// Store user data in session
Session session = request.getSession();
session.setAttribute("username", "john");
session.setAttribute("loginTime", System.currentTimeMillis());

// Retrieve later
String username = (String) session.getAttribute("username");
Long loginTime = (Long) session.getAttribute("loginTime");
```

### Example 5: Multiple Cookies

**Request:**
```
Cookie: theme=dark; language=en; cart=item1,item2; JSESSIONID=abc123
```

**Response:**
```
Set-Cookie: theme=dark
Set-Cookie: language=en
Set-Cookie: cart=item1,item2
Set-Cookie: JSESSIONID=abc123; Path=/; HttpOnly
```

All cookies are preserved, session cookie is updated with security flags.

---

## Security Considerations

### Session Security

1. **HttpOnly Flag**: Session cookie cannot be accessed via JavaScript (prevents XSS attacks)
2. **Server-side Storage**: Session data is stored on server, not in cookies
3. **Unique IDs**: Session IDs are UUIDs, making them hard to guess
4. **Expiration**: Sessions expire after inactivity, limiting exposure

### Cookie Security

1. **Preservation**: All cookies are preserved, but session cookie is handled separately
2. **No Modification**: Session data cannot be modified by client
3. **Path Restriction**: Session cookie uses `/` path (can be restricted if needed)

### Recommendations

- For production, consider:
  - Adding `Secure` flag for HTTPS-only cookies
  - Implementing session fixation protection
  - Adding CSRF tokens to sessions
  - Using persistent storage (database) instead of memory

---

## Configuration

### Session Timeout

Default: **30 minutes** of inactivity

To change, modify `Session.java`:
```java
private static final long SESSION_TIMEOUT_MS = 30 * 60 * 1000; // 30 minutes
```

### Cleanup Interval

Default: **5 minutes**

To change, modify `SessionManager.java`:
```java
cleanupExecutor.scheduleAtFixedRate(this::cleanupExpiredSessions, 5, 5, TimeUnit.MINUTES);
```

### Session Cookie Name

Default: **JSESSIONID**

To change, modify `SessionManager.java`:
```java
private static final String SESSION_COOKIE_NAME = "JSESSIONID";
```

---

## Troubleshooting

### Sessions Not Working

1. Check if `sessionManager` is initialized in `BootstrapApp`
2. Verify `handleSession()` is called before handler execution
3. Check if session cookie is being set in response

### Cookies Not Preserved

1. Verify `preserveAllCookies()` is called after handler execution
2. Check if cookies are being read correctly from request
3. Ensure `getAllCookies()` method is working

### Counter Not Incrementing

1. Check if session is being retrieved correctly
2. Verify counter is stored in session: `session.getAttribute("counter")`
3. Ensure `incrementCounterInSession()` is called

### Multiple Set-Cookie Headers

This is **correct behavior**. HTTP/1.1 requires each `Set-Cookie` header on its own line:
```
Set-Cookie: cookie1=value1
Set-Cookie: cookie2=value2
Set-Cookie: JSESSIONID=abc123; Path=/; HttpOnly
```

---

## Summary

This implementation provides:

✅ **Full session management** with server-side storage  
✅ **Automatic cookie preservation** for all request cookies  
✅ **Secure counter** stored in sessions  
✅ **Works with all handlers** (static files, CGI, custom)  
✅ **Thread-safe** implementation using ConcurrentHashMap  
✅ **Automatic cleanup** of expired sessions  

The system is production-ready for basic use cases, with room for enhancements like persistent storage, CSRF protection, and more advanced security features.
