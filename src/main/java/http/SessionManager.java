
package http;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Map.Entry;
import java.util.UUID;

public class SessionManager {
    private static final String SESSION_COOKIE_NAME = "JSESSIONID";
    private final Map<String, Session> sessions = new HashMap<>();

    public SessionManager() {

    }

    public Session getSession(String sessionId) {
        if (sessionId == null || sessionId.isEmpty()) {
            return null;
        }

        // Lazy cleanup of expired sessions on access (no background thread)
        cleanupExpiredSessions();

        Session session = sessions.get(sessionId);
        if (session != null) {
            session.updateLastAccessed();
        }
        return session;
    }

    public Session createSession() {
        // Clean up expired sessions lazily before creating a new one
        cleanupExpiredSessions();

        String sessionId = generateSessionId();
        Session session = new Session(sessionId);
        sessions.put(sessionId, session);
        return session;
    }

    public String getSessionCookieName() {
        return SESSION_COOKIE_NAME;
    }

    private String generateSessionId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    public void invalidateSession(String sessionId) {
        sessions.remove(sessionId);
    }

    public void cleanupExpiredSessions() {
        if (sessions.isEmpty()) {
            return;
        }

        Iterator<Entry<String, Session>> it = sessions.entrySet().iterator();
        while (it.hasNext()) {
            Entry<String, Session> e = it.next();
            Session s = e.getValue();
            if (s == null || s.isExpired()) {
                it.remove();
            }
        }
    }
}