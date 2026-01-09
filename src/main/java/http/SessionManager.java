package http;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Manages HTTP sessions server-side.
 * Sessions are stored in memory with automatic expiration cleanup.
 */
public class SessionManager {
    private static final String SESSION_COOKIE_NAME = "JSESSIONID";
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final ScheduledExecutorService cleanupExecutor;

    public SessionManager() {
        // Cleanup expired sessions every 5 minutes
        cleanupExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "SessionCleanup");
            t.setDaemon(true);
            return t;
        });
        cleanupExecutor.scheduleAtFixedRate(this::cleanupExpiredSessions, 5, 5, TimeUnit.MINUTES);
    }

    /**
     * Get or create a session for the given session ID
     */
    public Session getSession(String sessionId) {
        if (sessionId == null || sessionId.isEmpty()) {
            return null;
        }

        Session session = sessions.get(sessionId);
        if (session != null) {
            if (session.isExpired()) {
                sessions.remove(sessionId);
                return null;
            }
            session.updateLastAccessed();
        }
        return session;
    }

    /**
     * Create a new session
     */
    public Session createSession() {
        String sessionId = generateSessionId();
        Session session = new Session(sessionId);
        sessions.put(sessionId, session);
        return session;
    }

    /**
     * Get the session cookie name
     */
    public String getSessionCookieName() {
        return SESSION_COOKIE_NAME;
    }

    /**
     * Generate a unique session ID
     */
    private String generateSessionId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * Remove expired sessions
     */
    private void cleanupExpiredSessions() {
        sessions.entrySet().removeIf(entry -> entry.getValue().isExpired());
    }

    /**
     * Invalidate a session
     */
    public void invalidateSession(String sessionId) {
        sessions.remove(sessionId);
    }

    /**
     * Shutdown the session manager and cleanup executor
     */
    public void shutdown() {
        cleanupExecutor.shutdown();
    }
}
