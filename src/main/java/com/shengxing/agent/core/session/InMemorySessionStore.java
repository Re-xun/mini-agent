package com.shengxing.agent.core.session;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Thread-safe in-memory session store keyed strictly by (userId + ":" + sessionId),
 * ensuring multiple windows of the same user remain completely isolated.
 */
@Component
public class InMemorySessionStore implements SessionStore {

    private final Map<String, AgentSession> sessions = new ConcurrentHashMap<>();
    private final Map<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    @Override
    public AgentSession createOrGet(String userId, String sessionId, String title) {
        String effectiveSessionId = (sessionId == null || sessionId.isBlank())
                ? "win-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8)
                : sessionId.trim();
        String key = compositeKey(userId, effectiveSessionId);
        return sessions.computeIfAbsent(key, k -> {
            long now = System.currentTimeMillis();
            return AgentSession.builder()
                    .sessionId(effectiveSessionId)
                    .userId(userId)
                    .title((title != null && !title.isBlank()) ? title.trim() : "新对话窗口 (" + effectiveSessionId + ")")
                    .createdAt(now)
                    .updatedAt(now)
                    .build();
        });
    }

    @Override
    public Optional<AgentSession> find(String userId, String sessionId) {
        if (userId == null || sessionId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(sessions.get(compositeKey(userId, sessionId)));
    }

    @Override
    public boolean existsForAnyUser(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return false;
        }
        for (AgentSession s : sessions.values()) {
            if (sessionId.equals(s.getSessionId())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public List<AgentSession> listByUser(String userId) {
        if (userId == null) {
            return List.of();
        }
        List<AgentSession> list = new ArrayList<>();
        for (AgentSession session : sessions.values()) {
            if (userId.equals(session.getUserId())) {
                list.add(session);
            }
        }
        list.sort(Comparator.comparingLong(AgentSession::getUpdatedAt).reversed());
        return list;
    }

    @Override
    public void save(AgentSession session) {
        if (session == null || session.getUserId() == null || session.getSessionId() == null) {
            return;
        }
        sessions.put(compositeKey(session.getUserId(), session.getSessionId()), session);
    }

    @Override
    public boolean delete(String userId, String sessionId) {
        if (userId == null || sessionId == null) {
            return false;
        }
        String key = compositeKey(userId, sessionId);
        locks.remove(key);
        return sessions.remove(key) != null;
    }

    @Override
    public ReentrantLock lockFor(String userId, String sessionId) {
        return locks.computeIfAbsent(compositeKey(userId, sessionId), k -> new ReentrantLock());
    }

    private static String compositeKey(String userId, String sessionId) {
        return userId + ":" + sessionId;
    }
}
