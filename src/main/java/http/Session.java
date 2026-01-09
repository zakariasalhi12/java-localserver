package http;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Represents a user session with server-side storage.
 * Session data is stored securely on the server, only the session ID is sent to the client.
 */
public class Session {
    private final String sessionId;
    private final long createdAt;
    private long lastAccessed;
    private final Map<String, Object> attributes;
    private static final long SESSION_TIMEOUT_MS = 30 * 60 * 1000; // 30 minutes

    public Session(String sessionId) {
        this.sessionId = sessionId;
        this.createdAt = System.currentTimeMillis();
        this.lastAccessed = System.currentTimeMillis();
        this.attributes = new ConcurrentHashMap<>();
    }

    public String getSessionId() {
        return sessionId;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public long getLastAccessed() {
        return lastAccessed;
    }

    public void updateLastAccessed() {
        this.lastAccessed = System.currentTimeMillis();
    }

    public boolean isExpired() {
        return (System.currentTimeMillis() - lastAccessed) > SESSION_TIMEOUT_MS;
    }

    /**
     * Get an attribute from the session
     */
    public Object getAttribute(String name) {
        return attributes.get(name);
    }

    /**
     * Set an attribute in the session
     */
    public void setAttribute(String name, Object value) {
        attributes.put(name, value);
    }

    /**
     * Remove an attribute from the session
     */
    public void removeAttribute(String name) {
        attributes.remove(name);
    }

    /**
     * Get all attribute names
     */
    public java.util.Set<String> getAttributeNames() {
        return attributes.keySet();
    }

    /**
     * Invalidate the session (clear all data)
     */
    public void invalidate() {
        attributes.clear();
    }
}
