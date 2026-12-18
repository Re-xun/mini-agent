package com.miniagent.agent.service;

import com.miniagent.agent.api.exception.AgentException;
import com.miniagent.agent.api.model.enums.AgentStatusEnum;
import com.miniagent.agent.api.model.vo.SessionDetailVo;
import com.miniagent.agent.api.model.vo.SessionSummaryVo;
import com.miniagent.agent.core.context.ContextCompressor;
import com.miniagent.agent.core.llm.LlmClient;
import com.miniagent.agent.core.llm.LlmClientRouter;
import com.miniagent.agent.core.session.AgentSession;
import com.miniagent.agent.core.session.SessionStore;
import com.miniagent.agent.core.trace.TraceStore;
import com.miniagent.agent.service.tool.TodoItem;
import com.miniagent.agent.service.tool.TodoStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

/**
 * Service layer for managing independent multi-window sessions per user.
 */
@Service
public class SessionService {

    private final SessionStore sessionStore;
    private final TodoStore todoStore;
    private final TraceStore traceStore;
    private final ContextCompressor contextCompressor;
    private final LlmClientRouter llmClientRouter;

    public SessionService(SessionStore sessionStore, TodoStore todoStore, TraceStore traceStore) {
        this(sessionStore, todoStore, traceStore, null, null);
    }

    @Autowired
    public SessionService(SessionStore sessionStore,
                          TodoStore todoStore,
                          TraceStore traceStore,
                          ContextCompressor contextCompressor,
                          LlmClientRouter llmClientRouter) {
        this.sessionStore = sessionStore;
        this.todoStore = todoStore;
        this.traceStore = traceStore;
        this.contextCompressor = contextCompressor;
        this.llmClientRouter = llmClientRouter;
    }

    public SessionSummaryVo createSession(String userId, String sessionId, String title) {
        String uid = requireNonBlank(userId, "userId");
        if (sessionId != null && !sessionId.isBlank()
                && sessionStore.find(uid, sessionId.trim()).isEmpty()
                && sessionStore.existsForAnyUser(sessionId.trim())) {
            throw new AgentException(AgentStatusEnum.SESSION_ACCESS_DENIED, sessionId.trim());
        }
        AgentSession session = sessionStore.createOrGet(uid, sessionId, title);
        return toSummary(session);
    }

    public List<SessionSummaryVo> listSessions(String userId) {
        String uid = requireNonBlank(userId, "userId");
        return sessionStore.listByUser(uid).stream()
                .map(this::toSummary)
                .collect(Collectors.toList());
    }

    public SessionDetailVo getSessionDetail(String userId, String sessionId) {
        AgentSession session = requireOwnedSession(userId, sessionId);
        return SessionDetailVo.builder()
                .sessionId(session.getSessionId())
                .userId(session.getUserId())
                .title(session.getTitle())
                .turnCount(session.getTurns().size())
                .compressedUpToTurnIndex(session.getCompressedUpToTurnIndex())
                .compressedSummary(session.getCompressedSummary())
                .turns(List.copyOf(session.getTurns()))
                .memories(List.copyOf(session.getMemories()))
                .todos(todoStore.list(session.getUserId(), session.getSessionId()))
                .createdAt(session.getCreatedAt())
                .updatedAt(session.getUpdatedAt())
                .build();
    }

    public SessionSummaryVo renameSession(String userId, String sessionId, String title) {
        String newTitle = requireNonBlank(title, "title");
        AgentSession session = requireOwnedSession(userId, sessionId);
        session.setTitle(newTitle);
        session.setUpdatedAt(System.currentTimeMillis());
        sessionStore.save(session);
        return toSummary(session);
    }

    public boolean deleteSession(String userId, String sessionId) {
        AgentSession session = requireOwnedSession(userId, sessionId);
        todoStore.clearSession(session.getUserId(), session.getSessionId());
        traceStore.deleteBySession(session.getUserId(), session.getSessionId());
        return sessionStore.delete(session.getUserId(), session.getSessionId());
    }

    public TodoItem toggleTodo(String userId, String sessionId, String todoId) {
        AgentSession session = requireOwnedSession(userId, sessionId);
        String tid = requireNonBlank(todoId, "todoId");
        TodoItem updated = todoStore.toggleComplete(session.getUserId(), session.getSessionId(), tid);
        if (updated == null) {
            throw new AgentException(AgentStatusEnum.ILLEGAL_ARGUMENTS, "当前会话中未找到待办 " + tid);
        }
        return updated;
    }

    public boolean deleteTodo(String userId, String sessionId, String todoId) {
        AgentSession session = requireOwnedSession(userId, sessionId);
        String tid = requireNonBlank(todoId, "todoId");
        boolean deleted = todoStore.delete(session.getUserId(), session.getSessionId(), tid);
        if (!deleted) {
            throw new AgentException(AgentStatusEnum.ILLEGAL_ARGUMENTS, "当前会话中未找到待办 " + tid);
        }
        return true;
    }

    public SessionDetailVo compressSessionNow(String userId, String sessionId) {
        AgentSession session = requireOwnedSession(userId, sessionId);
        if (contextCompressor != null) {
            ReentrantLock lock = sessionStore.lockFor(session.getUserId(), session.getSessionId());
            lock.lock();
            try {
                LlmClient client = llmClientRouter != null ? llmClientRouter.activeClient() : null;
                boolean compressed = contextCompressor.forceCompress(session, client);
                if (compressed) {
                    session.setUpdatedAt(System.currentTimeMillis());
                    sessionStore.save(session);
                }
            } finally {
                lock.unlock();
            }
        }
        return getSessionDetail(session.getUserId(), session.getSessionId());
    }

    private AgentSession requireOwnedSession(String userId, String sessionId) {
        String uid = requireNonBlank(userId, "userId");
        String sid = requireNonBlank(sessionId, "sessionId");
        return sessionStore.find(uid, sid).orElseThrow(() -> {
            if (sessionStore.existsForAnyUser(sid)) {
                return new AgentException(AgentStatusEnum.SESSION_ACCESS_DENIED, sid);
            }
            return new AgentException(AgentStatusEnum.SESSION_NOT_FOUND, sid);
        });
    }

    private SessionSummaryVo toSummary(AgentSession s) {
        return SessionSummaryVo.builder()
                .sessionId(s.getSessionId())
                .userId(s.getUserId())
                .title(s.getTitle())
                .turnCount(s.getTurns() != null ? s.getTurns().size() : 0)
                .compressedUpToTurnIndex(s.getCompressedUpToTurnIndex())
                .memoryCount(s.getMemories() != null ? s.getMemories().size() : 0)
                .createdAt(s.getCreatedAt())
                .updatedAt(s.getUpdatedAt())
                .build();
    }

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new AgentException(AgentStatusEnum.ILLEGAL_ARGUMENTS, fieldName + " 不能为空");
        }
        return value.trim();
    }
}
