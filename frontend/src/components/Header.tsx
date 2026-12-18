import React from "react";
import type { HealthInfo, RuntimeConfigVo } from "../types/agent";

interface HeaderProps {
  health: HealthInfo | null;
  config: RuntimeConfigVo | null;
  connectionError: boolean;
  sessionsDrawerOpen: boolean;
  inspectorDrawerOpen: boolean;
  onOpenSessionsDrawer: () => void;
  onOpenInspectorDrawer: () => void;
  onOpenSettings: () => void;
}

export const Header: React.FC<HeaderProps> = ({
  health,
  config,
  connectionError,
  sessionsDrawerOpen,
  inspectorDrawerOpen,
  onOpenSessionsDrawer,
  onOpenInspectorDrawer,
  onOpenSettings
}) => {
  const statusText = connectionError
    ? "后端连接异常"
    : config
      ? `${health?.status === "UP" ? "UP · " : ""}${config.activeMode} · ${config.registeredToolCount} 个工具就绪`
      : "正在连接运行时...";

  return (
    <header className="app-header">
      <div className="header-left">
        <button
          type="button"
          className="btn-icon mobile-only"
          aria-label="打开会话窗口列表"
          aria-expanded={sessionsDrawerOpen}
          aria-controls="sessionsPane"
          onClick={onOpenSessionsDrawer}
        >
          <svg
            width="18"
            height="18"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            aria-hidden="true"
          >
            <path d="M4 6h16M4 12h16M4 18h10" />
          </svg>
          <span>会话</span>
        </button>

        <div className="brand-lockup">
          <svg
            className="brand-mark"
            width="22"
            height="22"
            viewBox="0 0 24 24"
            fill="none"
            aria-hidden="true"
          >
            <rect
              x="3"
              y="3"
              width="18"
              height="18"
              rx="4"
              stroke="currentColor"
              strokeWidth="1.8"
            />
            <path
              d="M8 15l4-7 4 7M9.5 12.5h5"
              stroke="currentColor"
              strokeWidth="1.8"
              strokeLinecap="round"
              strokeLinejoin="round"
            />
          </svg>
          <span className="brand-name">Shengxing Agent</span>
        </div>
      </div>

      <div className="header-right">
        <span
          className={`runtime-status${connectionError ? " is-error" : ""}`}
          title={statusText}
        >
          {statusText}
        </span>
        <button
          type="button"
          className="btn-secondary"
          id="openSettingsBtn"
          onClick={onOpenSettings}
        >
          设置
        </button>
        <button
          type="button"
          className="btn-icon mobile-only"
          aria-label="打开运行时检查器"
          aria-expanded={inspectorDrawerOpen}
          aria-controls="inspectorPane"
          onClick={onOpenInspectorDrawer}
        >
          <span>检查器</span>
          <svg
            width="18"
            height="18"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth="2"
            aria-hidden="true"
          >
            <path d="M12 3v18M3 12h18" />
          </svg>
        </button>
      </div>
    </header>
  );
};
