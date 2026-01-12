
package http;

import java.util.HashMap;
import java.util.Map;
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

    public Session createSession() {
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
}