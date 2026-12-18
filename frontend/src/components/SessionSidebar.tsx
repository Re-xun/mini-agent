import React, { useEffect, useRef, useState } from "react";
import type { SessionSummaryVo } from "../types/agent";

interface SessionSidebarProps {
  userId: string;
  activeSessionId: string | null;
  sessions: SessionSummaryVo[];
  isMobile: boolean;
  drawerOpen: boolean;
  onCloseDrawer: () => void;
  onSwitchUser: (nextUserId: string) => void;
  onSelectSession: (sessionId: string) => void;
  onOpenCreate: () => void;
  onOpenRename: (session: SessionSummaryVo) => void;
  onOpenDelete: (session: SessionSummaryVo) => void;
}

const PRESET_USERS = ["userA", "userB"];

export const SessionSidebar: React.FC<SessionSidebarProps> = ({
  userId,
  activeSessionId,
  sessions,
  isMobile,
  drawerOpen,
  onCloseDrawer,
  onSwitchUser,
  onSelectSession,
  onOpenCreate,
  onOpenRename,
  onOpenDelete
}) => {
  const [draftUserId, setDraftUserId] = useState(userId);
  const asideRef = useRef<HTMLElement | null>(null);

  useEffect(() => {
    setDraftUserId(userId);
  }, [userId]);

  useEffect(() => {
    const node = asideRef.current;
    if (!node) return;
    if (isMobile && !drawerOpen) {
      node.setAttribute("inert", "");
    } else {
      node.removeAttribute("inert");
    }
  }, [isMobile, drawerOpen]);

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    onSwitchUser(draftUserId.trim() || "userA");
  };

  return (
    <aside
      ref={asideRef}
      id="sessionsPane"
      className={`sidebar${drawerOpen ? " drawer-open" : ""}`}
      aria-label="多窗口会话管理"
      aria-hidden={isMobile && !drawerOpen ? true : undefined}
    >
      <div className="pane-header">
        <h2>会话窗口</h2>
        <div className="pane-header-actions">
          <button
            type="button"
            className="btn-secondary btn-sm"
            id="newSessionBtn"
            onClick={onOpenCreate}
          >
            + 新建
          </button>
          <button
            type="button"
            className="btn-secondary btn-sm mobile-only"
            aria-label="关闭会话抽屉"
            onClick={onCloseDrawer}
          >
            关闭
          </button>
        </div>
      </div>

      <form className="user-switcher" onSubmit={handleSubmit}>
        <label htmlFor="userIdInput" className="sr-only">
          当前用户 ID
        </label>
        <input
          type="text"
          id="userIdInput"
          value={draftUserId}
          onChange={(e) => setDraftUserId(e.target.value)}
          placeholder="输入用户 ID"
          autoComplete="off"
        />
        <button type="submit" className="btn-secondary btn-sm">
          切换
        </button>
      </form>

      <div className="user-presets" role="group" aria-label="快捷切换测试用户">
        {PRESET_USERS.map((preset) => (
          <button
            key={preset}
            type="button"
            className={`preset-link${userId === preset ? " active" : ""}`}
            onClick={() => onSwitchUser(preset)}
          >
            {preset}
          </button>
        ))}
      </div>

      <ul className="session-list" aria-label="用户会话列表">
        {sessions.map((session) => {
          const isActive = session.sessionId === activeSessionId;
          return (
            <li
              key={session.sessionId}
              className={`session-item${isActive ? " active" : ""}`}
            >
              <button
                type="button"
                className="session-select-btn"
                onClick={() => onSelectSession(session.sessionId)}
              >
                <span className="session-title">{session.title}</span>
                <span className="session-meta">
                  {session.sessionId} · {session.turnCount} 轮 · {session.memoryCount} 记忆
                </span>
              </button>

              <div className="session-row-actions">
                <button
                  type="button"
                  className="action-icon-btn"
                  title="重命名窗口"
                  onClick={() => onOpenRename(session)}
                >
                  改名
                </button>
                <button
                  type="button"
                  className="action-icon-btn danger"
                  title="删除窗口"
                  onClick={() => onOpenDelete(session)}
                >
                  删除
                </button>
              </div>
            </li>
          );
        })}
      </ul>
    </aside>
  );
};
