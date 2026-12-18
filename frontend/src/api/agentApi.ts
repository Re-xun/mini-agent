import type {
  AgentChatResponse,
  AgentTrace,
  HealthInfo,
  RuntimeConfigUpdateRequest,
  RuntimeConfigVo,
  SessionDetailVo,
  SessionSummaryVo,
  TodoItem,
  ToolDefinitionVo,
  ResVo
} from "../types/agent";

const JSON_HEADERS: HeadersInit = {
  "Content-Type": "application/json"
};

async function request<T>(url: string, options: RequestInit = {}): Promise<T> {
  const response = await fetch(url, {
    ...options,
    headers: {
      ...JSON_HEADERS,
      ...(options.headers ?? {})
    }
  });

  let payload: ResVo<T>;
  try {
    payload = (await response.json()) as ResVo<T>;
  } catch {
    throw new Error(`HTTP ${response.status} 响应格式异常`);
  }

  if (!payload.status || payload.status.code !== 0) {
    throw new Error(payload.status?.msg || `HTTP ${response.status}`);
  }

  return payload.result;
}

export const agentApi = {
  getHealth(): Promise<HealthInfo> {
    return request<HealthInfo>("/api/agent/health");
  },

  getConfig(): Promise<RuntimeConfigVo> {
    return request<RuntimeConfigVo>("/api/agent/config");
  },

  updateRuntimeConfig(body: RuntimeConfigUpdateRequest): Promise<RuntimeConfigVo> {
    return request<RuntimeConfigVo>("/api/agent/config/runtime", {
      method: "POST",
      body: JSON.stringify(body)
    });
  },

  listTools(): Promise<ToolDefinitionVo[]> {
    return request<ToolDefinitionVo[]>("/api/agent/tools");
  },

  listSessions(userId: string): Promise<SessionSummaryVo[]> {
    return request<SessionSummaryVo[]>(
      `/api/agent/sessions?userId=${encodeURIComponent(userId)}`
    );
  },

  createSession(
    userId: string,
    sessionId: string | null,
    title: string
  ): Promise<SessionSummaryVo> {
    return request<SessionSummaryVo>("/api/agent/sessions", {
      method: "POST",
      body: JSON.stringify({ userId, sessionId, title })
    });
  },

  getSessionDetail(userId: string, sessionId: string): Promise<SessionDetailVo> {
    return request<SessionDetailVo>(
      `/api/agent/sessions/${encodeURIComponent(sessionId)}?userId=${encodeURIComponent(userId)}`
    );
  },

  renameSession(
    userId: string,
    sessionId: string,
    title: string
  ): Promise<SessionSummaryVo> {
    return request<SessionSummaryVo>(
      `/api/agent/sessions/${encodeURIComponent(sessionId)}`,
      {
        method: "PATCH",
        body: JSON.stringify({ userId, title })
      }
    );
  },

  deleteSession(userId: string, sessionId: string): Promise<boolean> {
    return request<boolean>(
      `/api/agent/sessions/${encodeURIComponent(sessionId)}?userId=${encodeURIComponent(userId)}`,
      { method: "DELETE" }
    );
  },

  compressSession(userId: string, sessionId: string): Promise<SessionDetailVo> {
    return request<SessionDetailVo>(
      `/api/agent/sessions/${encodeURIComponent(sessionId)}/compress?userId=${encodeURIComponent(userId)}`,
      { method: "POST" }
    );
  },

  toggleTodo(
    userId: string,
    sessionId: string,
    todoId: string
  ): Promise<TodoItem> {
    return request<TodoItem>(
      `/api/agent/sessions/${encodeURIComponent(sessionId)}/todos/${encodeURIComponent(todoId)}/toggle?userId=${encodeURIComponent(userId)}`,
      { method: "POST" }
    );
  },

  deleteTodo(
    userId: string,
    sessionId: string,
    todoId: string
  ): Promise<boolean> {
    return request<boolean>(
      `/api/agent/sessions/${encodeURIComponent(sessionId)}/todos/${encodeURIComponent(todoId)}?userId=${encodeURIComponent(userId)}`,
      { method: "DELETE" }
    );
  },

  chat(
    userId: string,
    sessionId: string,
    message: string
  ): Promise<AgentChatResponse> {
    return request<AgentChatResponse>("/api/agent/chat", {
      method: "POST",
      body: JSON.stringify({ userId, sessionId, message })
    });
  },

  getTrace(traceId: string): Promise<AgentTrace> {
    return request<AgentTrace>(
      `/api/agent/traces/${encodeURIComponent(traceId)}`
    );
  },

  listSessionTraces(
    userId: string,
    sessionId: string
  ): Promise<AgentTrace[]> {
    return request<AgentTrace[]>(
      `/api/agent/sessions/${encodeURIComponent(sessionId)}/traces?userId=${encodeURIComponent(userId)}`
    );
  }
};
