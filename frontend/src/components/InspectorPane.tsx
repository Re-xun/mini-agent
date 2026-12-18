import React, { useEffect, useRef } from "react";
import type {
  AgentTrace,
  InspectorTabId,
  RuntimeConfigVo,
  SessionDetailVo,
  ToolDefinitionVo
} from "../types/agent";

interface InspectorPaneProps {
  activeTab: InspectorTabId;
  onSelectTab: (tab: InspectorTabId) => void;
  detail: SessionDetailVo | null;
  traces: AgentTrace[];
  activeTrace: AgentTrace | null;
  activeTraceId: string | null;
  onSelectTrace: (traceId: string) => void;
  config: RuntimeConfigVo | null;
  tools: ToolDefinitionVo[];
  isMobile: boolean;
  drawerOpen: boolean;
  onCloseDrawer: () => void;
  onCompressNow: () => void;
  onToggleTodo: (todoId: string) => void;
  onDeleteTodo: (todoId: string) => void;
}

const TABS: { id: InspectorTabId; label: string }[] = [
  { id: "trace", label: "Trace 链路" },
  { id: "context", label: "Context" },
  { id: "memory", label: "Memory" },
  { id: "todos", label: "Todos" },
  { id: "tools", label: "Tools" }
];

export const InspectorPane: React.FC<InspectorPaneProps> = ({
  activeTab,
  onSelectTab,
  detail,
  traces,
  activeTrace,
  activeTraceId,
  onSelectTrace,
  config,
  tools,
  isMobile,
  drawerOpen,
  onCloseDrawer,
  onCompressNow,
  onToggleTodo,
  onDeleteTodo
}) => {
  const asideRef = useRef<HTMLElement | null>(null);
  const tabRefs = useRef<Record<InspectorTabId, HTMLButtonElement | null>>({
    trace: null,
    context: null,
    memory: null,
    todos: null,
    tools: null
  });
  const panelRefs = useRef<Record<InspectorTabId, HTMLElement | null>>({
    trace: null,
    context: null,
    memory: null,
    todos: null,
    tools: null
  });

  useEffect(() => {
    const node = asideRef.current;
    if (!node) return;
    if (isMobile && !drawerOpen) {
      node.setAttribute("inert", "");
    } else {
      node.removeAttribute("inert");
    }
  }, [isMobile, drawerOpen]);

  useEffect(() => {
    const tabBtn = tabRefs.current[activeTab];
    tabBtn?.scrollIntoView({ block: "nearest", inline: "nearest" });
  }, [activeTab]);

  useEffect(() => {
    const cleanups: Array<() => void> = [];
    for (const { id } of TABS) {
      const panel = panelRefs.current[id];
      if (!panel) continue;
      const handler = () => onSelectTab(id);
      panel.addEventListener("beforematch", handler);
      cleanups.push(() => panel.removeEventListener("beforematch", handler));
    }
    return () => {
      cleanups.forEach((fn) => fn());
    };
  }, [onSelectTab]);

  const handleTabKeyDown = (
    e: React.KeyboardEvent<HTMLButtonElement>,
    index: number
  ) => {
    let nextIndex: number | null = null;
    if (e.key === "ArrowRight") nextIndex = (index + 1) % TABS.length;
    else if (e.key === "ArrowLeft")
      nextIndex = (index - 1 + TABS.length) % TABS.length;
    else if (e.key === "Home") nextIndex = 0;
    else if (e.key === "End") nextIndex = TABS.length - 1;

    if (nextIndex !== null) {
      e.preventDefault();
      const targetTab = TABS[nextIndex].id;
      onSelectTab(targetTab);
      tabRefs.current[targetTab]?.focus();
    }
  };

  const stats = activeTrace?.contextStats ?? null;
  const maxChars = config?.maxContextChars || 6000;
  const usedChars = stats?.estimatedPromptChars || 0;
  const pct = Math.min(100, Math.round((usedChars / maxChars) * 100));

  const memories = detail?.memories ?? [];
  const recalledSet = new Set(stats?.recalledMemoryKeys ?? []);
  const todos = detail?.todos ?? [];

  return (
    <aside
      ref={asideRef}
      id="inspectorPane"
      className={`inspector${drawerOpen ? " drawer-open" : ""}`}
      aria-label="运行时检查器"
      aria-hidden={isMobile && !drawerOpen ? true : undefined}
    >
      <div className="pane-header mobile-only-bar">
        <h2>运行时检查器</h2>
        <button
          type="button"
          className="btn-secondary btn-sm"
          aria-label="关闭检查器抽屉"
          onClick={onCloseDrawer}
        >
          关闭
        </button>
      </div>

      <div className="tablist" role="tablist" aria-label="运行时检查面板">
        {TABS.map((tab, idx) => {
          const isSelected = activeTab === tab.id;
          return (
            <button
              key={tab.id}
              ref={(el) => {
                tabRefs.current[tab.id] = el;
              }}
              type="button"
              role="tab"
              id={`tab-${tab.id}`}
              aria-selected={isSelected}
              tabIndex={isSelected ? 0 : -1}
              onClick={() => onSelectTab(tab.id)}
              onKeyDown={(e) => handleTabKeyDown(e, idx)}
            >
              {tab.label}
            </button>
          );
        })}
      </div>

      <div className="tabpanels">
        {/* Trace Panel */}
        <section
          ref={(el) => {
            panelRefs.current.trace = el;
          }}
          role="tabpanel"
          id="panel-trace"
          aria-labelledby="tab-trace"
          tabIndex={activeTab === "trace" ? 0 : undefined}
          {...({
            hidden: activeTab === "trace" ? undefined : "until-found"
          } as Record<string, unknown>)}
        >
          <div className="panel-body">
            <div className="panel-toolbar">
              <label htmlFor="traceHistorySelect" className="toolbar-label">
                轮次记录
              </label>
              <select
                id="traceHistorySelect"
                className="compact-select"
                aria-label="选择历史轮次 Trace"
                value={activeTraceId ?? activeTrace?.traceId ?? ""}
                onChange={(e) => onSelectTrace(e.target.value)}
              >
                {traces.length === 0 ? (
                  <option value="">暂无执行记录</option>
                ) : (
                  traces.map((trace, idx) => {
                    const snippet = (trace.userInput || "").slice(0, 18);
                    return (
                      <option key={trace.traceId} value={trace.traceId}>
                        #{idx + 1} {snippet} ({trace.totalDurationMs}ms)
                      </option>
                    );
                  })
                )}
              </select>
            </div>

            <div className="panel-stack">
              {!activeTrace ? (
                <p className="muted-copy">
                  发送消息后，此处将展示每轮 LLM 决策思考、工具参数校验、执行结果与耗时明细。
                </p>
              ) : (
                <>
                  <div className="inspector-section">
                    <div className="kv-grid">
                      <span className="kv-label">Trace ID</span>
                      <span className="kv-value">{activeTrace.traceId}</span>
                      <span className="kv-label">终止原因</span>
                      <span className="kv-value">
                        {activeTrace.terminationReason}
                      </span>
                      <span className="kv-label">LLM / 工具次数</span>
                      <span className="kv-value">
                        {activeTrace.llmCallCount} / {activeTrace.toolCallCount}
                      </span>
                      <span className="kv-label">总耗时</span>
                      <span className="kv-value">
                        {activeTrace.totalDurationMs} ms
                      </span>
                    </div>
                  </div>

                  {activeTrace.errorMessage ? (
                    <div className="trace-step is-error">
                      <div className="trace-step-head">
                        <span>异常信息</span>
                      </div>
                      <pre className="code-block">{activeTrace.errorMessage}</pre>
                    </div>
                  ) : null}

                  {(activeTrace.steps ?? []).map((step) => {
                    const hasError =
                      step.toolSuccess === false || Boolean(step.errorMessage);
                    const title = step.toolName
                      ? `Step ${step.stepIndex} · ${step.phase} (${step.toolName})`
                      : `Step ${step.stepIndex} · ${step.phase}`;
                    return (
                      <div
                        key={`${step.stepIndex}-${step.phase}-${step.toolCallId ?? ""}`}
                        className={`trace-step${hasError ? " is-error" : ""}`}
                      >
                        <div className="trace-step-head">
                          <span>{title}</span>
                          <span>{step.durationMs || 0}ms</span>
                        </div>
                        {step.thought ? (
                          <p className="muted-copy">思考: {step.thought}</p>
                        ) : null}
                        {step.toolArguments ? (
                          <pre className="code-block">
                            {`Args: ${JSON.stringify(step.toolArguments, null, 2)}`}
                          </pre>
                        ) : null}
                        {step.toolResult ? (
                          <pre className="code-block">{`Result: ${step.toolResult}`}</pre>
                        ) : null}
                        {step.errorMessage ? (
                          <pre className="code-block">{`Error: ${step.errorMessage}`}</pre>
                        ) : null}
                      </div>
                    );
                  })}
                </>
              )}
            </div>
          </div>
        </section>

        {/* Context Panel */}
        <section
          ref={(el) => {
            panelRefs.current.context = el;
          }}
          role="tabpanel"
          id="panel-context"
          aria-labelledby="tab-context"
          tabIndex={activeTab === "context" ? 0 : undefined}
          {...({
            hidden: activeTab === "context" ? undefined : "until-found"
          } as Record<string, unknown>)}
        >
          <div className="panel-body">
            <div className="panel-toolbar">
              <span className="toolbar-label">上下文窗口预算与压缩</span>
              <button
                type="button"
                className="btn-secondary btn-sm"
                id="compressNowBtn"
                onClick={onCompressNow}
                disabled={!detail}
              >
                立即压缩
              </button>
            </div>

            {detail ? (
              <div className="panel-stack">
                <div className="inspector-section">
                  <h3 className="inspector-heading">上下文字符预算</h3>
                  <div className="progress-track">
                    <div
                      className="progress-fill"
                      style={{ width: `${pct}%` }}
                    />
                  </div>
                  <div className="kv-grid">
                    <span className="kv-label">总轮次 / 注入历史轮次</span>
                    <span className="kv-value">
                      {detail.turnCount} /{" "}
                      {stats ? stats.historyTurnsIncluded : detail.turnCount}
                    </span>
                    <span className="kv-label">已压缩至轮次</span>
                    <span className="kv-value">
                      {detail.compressedUpToTurnIndex || 0}
                    </span>
                    <span className="kv-label">估算 Prompt 字符 / Tokens</span>
                    <span className="kv-value">
                      {stats
                        ? `${stats.estimatedPromptChars} / ~${stats.estimatedPromptTokens}`
                        : "0 / 0"}
                    </span>
                    <span className="kv-label">触发过压缩</span>
                    <span className="kv-value">
                      {stats?.compressionTriggered ? "是" : "否"}
                    </span>
                  </div>
                </div>

                <div className="inspector-section">
                  <h3 className="inspector-heading">滚动压缩摘要</h3>
                  {detail.compressedSummary ? (
                    <pre className="code-block">{detail.compressedSummary}</pre>
                  ) : (
                    <p className="muted-copy">
                      当前尚未触发滚动压缩；当对话超过阈值或点击「立即压缩」时，早期对话会折叠至此。
                    </p>
                  )}
                </div>
              </div>
            ) : null}
          </div>
        </section>

        {/* Memory Panel */}
        <section
          ref={(el) => {
            panelRefs.current.memory = el;
          }}
          role="tabpanel"
          id="panel-memory"
          aria-labelledby="tab-memory"
          tabIndex={activeTab === "memory" ? 0 : undefined}
          {...({
            hidden: activeTab === "memory" ? undefined : "until-found"
          } as Record<string, unknown>)}
        >
          <div className="panel-body">
            <div className="panel-toolbar">
              <span className="toolbar-label">会话记忆沉淀与召回</span>
            </div>

            <div className="panel-stack">
              {memories.length === 0 ? (
                <p className="muted-copy">
                  当前窗口暂无记忆条目。执行工具或表达个人偏好后，系统将在 Turn 结束后自动提取并去重存储。
                </p>
              ) : (
                memories.map((mem) => {
                  const isRecalled = recalledSet.has(mem.key);
                  return (
                    <div
                      key={mem.id}
                      className={`memory-row${isRecalled ? " recalled" : ""}`}
                    >
                      <div className="memory-meta">
                        {isRecalled ? (
                          <span className="recalled-badge">本轮已召回</span>
                        ) : null}
                        <span>
                          {mem.type} | {mem.key} · 重要度 {mem.importance} · 命中{" "}
                          {mem.accessCount} 次
                        </span>
                      </div>
                      <div className="memory-content">{mem.content}</div>
                    </div>
                  );
                })
              )}
            </div>
          </div>
        </section>

        {/* Todos Panel */}
        <section
          ref={(el) => {
            panelRefs.current.todos = el;
          }}
          role="tabpanel"
          id="panel-todos"
          aria-labelledby="tab-todos"
          tabIndex={activeTab === "todos" ? 0 : undefined}
          {...({
            hidden: activeTab === "todos" ? undefined : "until-found"
          } as Record<string, unknown>)}
        >
          <div className="panel-body">
            <div className="panel-toolbar">
              <span className="toolbar-label">当前窗口专属待办</span>
            </div>

            <div className="panel-stack">
              {todos.length === 0 ? (
                <p className="muted-copy">
                  当前窗口暂无待办事项。各窗口待办按 userId + sessionId 严格隔离。
                </p>
              ) : (
                todos.map((item) => (
                  <div key={item.id} className="todo-row">
                    <label className="todo-check">
                      <input
                        type="checkbox"
                        checked={Boolean(item.completed)}
                        onChange={() => onToggleTodo(item.id)}
                      />
                      <span
                        className={`todo-title${item.completed ? " completed" : ""}`}
                      >
                        [{item.id}] {item.title} ({item.priority})
                      </span>
                    </label>
                    <button
                      type="button"
                      className="action-icon-btn danger"
                      onClick={() => onDeleteTodo(item.id)}
                    >
                      删除
                    </button>
                  </div>
                ))
              )}
            </div>
          </div>
        </section>

        {/* Tools Panel */}
        <section
          ref={(el) => {
            panelRefs.current.tools = el;
          }}
          role="tabpanel"
          id="panel-tools"
          aria-labelledby="tab-tools"
          tabIndex={activeTab === "tools" ? 0 : undefined}
          {...({
            hidden: activeTab === "tools" ? undefined : "until-found"
          } as Record<string, unknown>)}
        >
          <div className="panel-body">
            <div className="panel-toolbar">
              <span className="toolbar-label">已注册工具与 Schema</span>
            </div>

            <div className="panel-stack">
              {tools.length === 0 ? (
                <p className="muted-copy">暂无已注册工具。</p>
              ) : (
                tools.map((tool) => (
                  <div key={tool.name} className="tool-item">
                    <div className="tool-name">{tool.name}</div>
                    <p className="muted-copy">{tool.description}</p>
                    {tool.parametersSchema ? (
                      <pre className="code-block">
                        {JSON.stringify(tool.parametersSchema, null, 2)}
                      </pre>
                    ) : null}
                  </div>
                ))
              )}
            </div>
          </div>
        </section>
      </div>
    </aside>
  );
};
