package com.shengxing.agent.service.tool;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Thread-safe in-memory TodoStore partitioned by (userId + ":" + sessionId).
 * Guarantees User A's Window 1 todos and Window 2 todos never mix.
 */
@Component
public class TodoStore {

    private final Map<String, List<TodoItem>> store = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> sequences = new ConcurrentHashMap<>();

    public TodoItem add(String userId, String sessionId, String title, String priority) {
        String key = compositeKey(userId, sessionId);
        List<TodoItem> list = store.computeIfAbsent(key, k -> Collections.synchronizedList(new ArrayList<>()));
        AtomicInteger seq = sequences.computeIfAbsent(key, k -> new AtomicInteger(0));
        long now = System.currentTimeMillis();
        TodoItem item = TodoItem.builder()
                .id("T" + seq.incrementAndGet())
                .userId(userId)
                .sessionId(sessionId)
                .title(title)
                .priority((priority != null && !priority.isBlank()) ? priority : "medium")
                .completed(false)
                .createdAt(now)
                .updatedAt(now)
                .build();
        list.add(item);
        return item;
    }

    public List<TodoItem> list(String userId, String sessionId) {
        List<TodoItem> list = store.get(compositeKey(userId, sessionId));
        if (list == null) {
            return List.of();
        }
        synchronized (list) {
            return new ArrayList<>(list);
        }
    }

    public TodoItem complete(String userId, String sessionId, String todoId) {
        List<TodoItem> list = store.get(compositeKey(userId, sessionId));
        if (list == null) {
            return null;
        }
        synchronized (list) {
            for (TodoItem item : list) {
                if (item.getId().equalsIgnoreCase(todoId)) {
                    item.setCompleted(true);
                    item.setUpdatedAt(System.currentTimeMillis());
                    return item;
                }
            }
        }
        return null;
    }

    public TodoItem toggleComplete(String userId, String sessionId, String todoId) {
        List<TodoItem> list = store.get(compositeKey(userId, sessionId));
        if (list == null) {
            return null;
        }
        synchronized (list) {
            for (TodoItem item : list) {
                if (item.getId().equalsIgnoreCase(todoId)) {
                    item.setCompleted(!item.isCompleted());
                    item.setUpdatedAt(System.currentTimeMillis());
                    return item;
                }
            }
        }
        return null;
    }

    public boolean delete(String userId, String sessionId, String todoId) {
        List<TodoItem> list = store.get(compositeKey(userId, sessionId));
        if (list == null) {
            return false;
        }
        synchronized (list) {
            return list.removeIf(item -> item.getId().equalsIgnoreCase(todoId));
        }
    }

    public void clearSession(String userId, String sessionId) {
        String key = compositeKey(userId, sessionId);
        store.remove(key);
        sequences.remove(key);
    }

    private static String compositeKey(String userId, String sessionId) {
        return userId + ":" + sessionId;
    }
}
