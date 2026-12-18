package com.miniagent.agent.core.trace;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Thread-safe in-memory store for Agent turn traces.
 */
@Component
public class TraceStore {

    private final Map<String, AgentTrace> tracesById = new ConcurrentHashMap<>();
    private final Map<String, List<AgentTrace>> tracesBySessionKey = new ConcurrentHashMap<>();

    public void save(AgentTrace trace) {
        if (trace == null || trace.getTraceId() == null) {
            return;
        }
        tracesById.put(trace.getTraceId(), trace);
        String key = sessionKey(trace.getUserId(), trace.getSessionId());
        tracesBySessionKey.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>()).add(trace);
    }

    public Optional<AgentTrace> findByTraceId(String traceId) {
        if (traceId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(tracesById.get(traceId));
    }

    public List<AgentTrace> listBySession(String userId, String sessionId) {
        List<AgentTrace> list = tracesBySessionKey.get(sessionKey(userId, sessionId));
        if (list == null) {
            return Collections.emptyList();
        }
        return new ArrayList<>(list);
    }

    public void deleteBySession(String userId, String sessionId) {
        List<AgentTrace> removed = tracesBySessionKey.remove(sessionKey(userId, sessionId));
        if (removed != null) {
            for (AgentTrace trace : removed) {
                if (trace.getTraceId() != null) {
                    tracesById.remove(trace.getTraceId());
                }
            }
        }
    }

    private static String sessionKey(String userId, String sessionId) {
        return userId + ":" + sessionId;
    }
}
