package http;

import java.util.HashMap;
import java.util.Map;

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
        this.attributes = new HashMap<>();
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

    public Object getAttribute(String name) {
        return attributes.get(name);
    }

    public void setAttribute(String name, Object value) {
        attributes.put(name, value);
    }

    public void removeAttribute(String name) {
        attributes.remove(name);
    }

    public java.util.Set<String> getAttributeNames() {
        return attributes.keySet();
    }

    public void invalidate() {
        attributes.clear();
    }
}