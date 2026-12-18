import React, { useEffect, useRef, useState } from "react";
import { SCENARIO_PRESETS } from "../constants/scenarios";
import type { AgentTrace, SessionDetailVo } from "../types/agent";

interface ChatWorkspaceProps {
  userId: string;
  sessionId: string | null;
  detail: SessionDetailVo | null;
  traces: AgentTrace[];
  sending: boolean;
  pendingMessage: string | null;
  onSendMessage: (message: string) => Promise<boolean>;
  onJumpToTrace: (traceId: string) => void;
}

function renderInlineSegments(text: string, keyPrefix: string): React.ReactNode[] {
  const parts = text.split(/(`[^`]+`)/g);
  return parts.map((part, idx) => {
    if (part.startsWith("`") && part.endsWith("`") && part.length > 2) {
      return <code key={`${keyPrefix}-c-${idx}`}>{part.slice(1, -1)}</code>;
    }
    return <React.Fragment key={`${keyPrefix}-t-${idx}`}>{part}</React.Fragment>;
  });
}

function renderFormattedText(text: string): React.ReactNode[] {
  const lines = String(text || "").split(/\r?\n/);
  const nodes: React.ReactNode[] = [];
  let listItems: string[] = [];

  const flushList = (keyIdx: number) => {
    if (listItems.length > 0) {
      nodes.push(
        <ul key={`ul-${keyIdx}`}>
          {listItems.map((item, idx) => (
            <li key={`li-${keyIdx}-${idx}`}>
              {renderInlineSegments(item, `li-${keyIdx}-${idx}`)}
            </li>
          ))}
        </ul>
      );
      listItems = [];
    }
  };

  lines.forEach((rawLine, idx) => {
    const line = rawLine.trimEnd();
    const bulletMatch = line.match(/^[-*]\s+(.*)$/);
    if (bulletMatch) {
      listItems.push(bulletMatch[1]);
      return;
    }
    flushList(idx);
    if (!line.trim()) {
      return;
    }
    nodes.push(
      <p key={`p-${idx}`}>{renderInlineSegments(line, `p-${idx}`)}</p>
    );
  });

  flushList(lines.length);
  return nodes;
}

export const ChatWorkspace: React.FC<ChatWorkspaceProps> = ({
  userId,
  sessionId,
  detail,
  traces,
  sending,
  pendingMessage,
  onSendMessage,
  onJumpToTrace
}) => {
  const [messageInput, setMessageInput] = useState("");
  const [scenarioValue, setScenarioValue] = useState("");
  const streamRef = useRef<HTMLDivElement | null>(null);
  const textareaRef = useRef<HTMLTextAreaElement | null>(null);

  const turns = detail?.turns ?? [];
  const traceById = new Map(traces.map((t) => [t.traceId, t]));

  useEffect(() => {
    const stream = streamRef.current;
    if (stream) {
      stream.scrollTop = stream.scrollHeight;
    }
  }, [turns.length, sessionId, pendingMessage]);

  const resizeTextarea = (el: HTMLTextAreaElement) => {
    el.style.height = "auto";
    el.style.height = `${Math.min(el.scrollHeight, 150)}px`;
  };

  const applyScenarioPrompt = (prompt: string) => {
    setMessageInput(prompt);
    setScenarioValue("");
    requestAnimationFrame(() => {
      if (textareaRef.current) {
        textareaRef.current.focus();
        resizeTextarea(textareaRef.current);
      }
    });
  };

  const submitCurrentMessage = async () => {
    const trimmed = messageInput.trim();
    if (!trimmed || sending || !sessionId) return;
    const ok = await onSendMessage(trimmed);
    if (ok) {
      setMessageInput("");
      if (textareaRef.current) {
        textareaRef.current.style.height = "auto";
        textareaRef.current.focus();
      }
    }
  };

  const handleFormSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    void submitCurrentMessage();
  };

  const handleKeyDown = (e: React.KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === "Enter" && !e.shiftKey && !e.nativeEvent.isComposing) {
      e.preventDefault();
      void submitCurrentMessage();
    }
  };

  return (
    <main className="workspace">
      <div className="workspace-bar">
        <div className="workspace-title-group">
          <h1 className="workspace-title" id="activeWindowTitle">
            {detail?.title ?? "加载中..."}
          </h1>
          <span className="workspace-meta" id="activeSessionMeta">
            {detail
              ? `${detail.userId} / ${detail.sessionId} · ${detail.turnCount} 轮`
              : `${userId} / ${sessionId ?? "-"}`}
          </span>
        </div>

        <div className="workspace-controls">
          <label htmlFor="scenarioSelect" className="sr-only">
            选择示例场景
          </label>
          <select
            id="scenarioSelect"
            className="scenario-select"
            aria-label="示例场景快捷填充"
            value={scenarioValue}
            onChange={(e) => {
              const val = e.target.value;
              if (val) applyScenarioPrompt(val);
            }}
          >
            <option value="">示例场景预设...</option>
            {SCENARIO_PRESETS.map((item) => (
              <option key={item.id} value={item.prompt}>
                {item.label}
              </option>
            ))}
          </select>
        </div>
      </div>

      <div className="chat-stream" ref={streamRef} aria-live="polite">
        {turns.length === 0 && !pendingMessage ? (
          <div className="empty-state">
            <h3>独立窗口已就绪</h3>
            <p>
              当前窗口拥有完全隔离的对话历史、待办列表与记忆空间。你可以直接提问，或点击下方示例场景快速体验。
            </p>
            <div className="empty-scenarios">
              {SCENARIO_PRESETS.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  className="scenario-chip"
                  onClick={() => applyScenarioPrompt(item.prompt)}
                >
                  {item.shortLabel}
                </button>
              ))}
            </div>
          </div>
        ) : (
          <>
            {turns.map((turn) => {
              const trace = traceById.get(turn.traceId);
              const toolCount = turn.toolDigests ? turn.toolDigests.length : 0;
              const duration = trace ? ` · ${trace.totalDurationMs}ms` : "";
              const stepsCount = trace ? trace.llmCallCount : 1;
              return (
                <div key={`${turn.turnIndex}-${turn.traceId}`} className="turn-block">
                  <div className="bubble user">{turn.userInput}</div>
                  <div className="bubble assistant">
                    {renderFormattedText(turn.assistantAnswer)}
                    <div className="turn-trace-strip">
                      <span>
                        第 {turn.turnIndex} 轮 · {stepsCount} 次决策 · {toolCount} 次工具调用
                        {duration}
                      </span>
                      {turn.traceId ? (
                        <button
                          type="button"
                          className="trace-jump-btn"
                          onClick={() => onJumpToTrace(turn.traceId)}
                        >
                          查看 Trace
                        </button>
                      ) : null}
                    </div>
                  </div>
                </div>
              );
            })}

            {pendingMessage ? (
              <div className="turn-block">
                <div className="bubble user">{pendingMessage}</div>
                <div className="bubble assistant pending-bubble">
                  <p className="muted-copy">正在进行 Agent 决策与工具执行...</p>
                </div>
              </div>
            ) : null}
          </>
        )}
      </div>

      <form className="composer" onSubmit={handleFormSubmit}>
        <label htmlFor="messageInput" className="sr-only">
          输入对话消息
        </label>
        <textarea
          ref={textareaRef}
          id="messageInput"
          rows={2}
          value={messageInput}
          onChange={(e) => {
            setMessageInput(e.target.value);
            resizeTextarea(e.target);
          }}
          onKeyDown={handleKeyDown}
          placeholder="输入消息，Enter 发送，Shift+Enter 换行..."
          required
        />
        <button
          type="submit"
          className="btn-primary"
          id="sendBtn"
          disabled={sending || !sessionId}
        >
          {sending ? "思考中..." : "发送"}
        </button>
      </form>
    </main>
  );
};
