const JSON_HEADERS = { "Content-Type": "application/json" };

async function request(url, options = {}) {
    const response = await fetch(url, {
        headers: JSON_HEADERS,
        ...options
    });
    let payload;
    try {
        payload = await response.json();
    } catch (e) {
        throw new Error(`HTTP ${response.status} 响应格式异常`);
    }
    if (!payload.status || payload.status.code !== 0) {
        throw new Error(payload.status ? payload.status.msg : `HTTP ${response.status}`);
    }
    return payload.result;
}

export const agentApi = {
    getHealth() {
        return request("/api/agent/health");
    },

    getConfig() {
        return request("/api/agent/config");
    },

    updateRuntimeConfig(body) {
        return request("/api/agent/config/runtime", {
            method: "POST",
            body: JSON.stringify(body)
        });
    },

    listTools() {
        return request("/api/agent/tools");
    },

    listSessions(userId) {
        return request(`/api/agent/sessions?userId=${encodeURIComponent(userId)}`);
    },

    createSession(userId, sessionId, title) {
        return request("/api/agent/sessions", {
            method: "POST",
            body: JSON.stringify({ userId, sessionId, title })
        });
    },

    getSessionDetail(userId, sessionId) {
        return request(`/api/agent/sessions/${encodeURIComponent(sessionId)}?userId=${encodeURIComponent(userId)}`);
    },

    renameSession(userId, sessionId, title) {
        return request(`/api/agent/sessions/${encodeURIComponent(sessionId)}`, {
            method: "PATCH",
            body: JSON.stringify({ userId, title })
        });
    },

    deleteSession(userId, sessionId) {
        return request(`/api/agent/sessions/${encodeURIComponent(sessionId)}?userId=${encodeURIComponent(userId)}`, {
            method: "DELETE"
        });
    },

    compressSession(userId, sessionId) {
        return request(`/api/agent/sessions/${encodeURIComponent(sessionId)}/compress?userId=${encodeURIComponent(userId)}`, {
            method: "POST"
        });
    },

    toggleTodo(userId, sessionId, todoId) {
        return request(
            `/api/agent/sessions/${encodeURIComponent(sessionId)}/todos/${encodeURIComponent(todoId)}/toggle?userId=${encodeURIComponent(userId)}`,
            { method: "POST" }
        );
    },

    deleteTodo(userId, sessionId, todoId) {
        return request(
            `/api/agent/sessions/${encodeURIComponent(sessionId)}/todos/${encodeURIComponent(todoId)}?userId=${encodeURIComponent(userId)}`,
            { method: "DELETE" }
        );
    },

    chat(userId, sessionId, message) {
        return request("/api/agent/chat", {
            method: "POST",
            body: JSON.stringify({ userId, sessionId, message })
        });
    },

    listSessionTraces(userId, sessionId) {
        return request(`/api/agent/sessions/${encodeURIComponent(sessionId)}/traces?userId=${encodeURIComponent(userId)}`);
    }
};
