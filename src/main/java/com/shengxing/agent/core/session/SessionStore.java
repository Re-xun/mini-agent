package com.shengxing.agent.core.session;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Storage contract for independent window sessions.
 */
public interface SessionStore {

    AgentSession createOrGet(String userId, String sessionId, String title);

    Optional<AgentSession> find(String userId, String sessionId);

    /**
     * Checks whether a sessionId already exists under a different userId (used for ownership checks).
     */
    boolean existsForAnyUser(String sessionId);

    List<AgentSession> listByUser(String userId);

    void save(AgentSession session);

    boolean delete(String userId, String sessionId);

    ReentrantLock lockFor(String userId, String sessionId);
}
