import React, { useCallback, useEffect, useRef, useState } from "react";
import { agentApi } from "./api/agentApi";
import { ChatWorkspace } from "./components/ChatWorkspace";
import { Header } from "./components/Header";
import { InspectorPane } from "./components/InspectorPane";
import {
  CreateSessionDialog,
  DeleteSessionDialog,
  RenameSessionDialog,
  SettingsDialog
} from "./components/Modals";
import { SessionSidebar } from "./components/SessionSidebar";
import { ToastRegion } from "./components/ToastRegion";
import { useColorScheme } from "./hooks/useColorScheme";
import type {
  AgentTrace,
  HealthInfo,
  InspectorTabId,
  RuntimeConfigUpdateRequest,
  RuntimeConfigVo,
  SessionDetailVo,
  SessionSummaryVo,
  ToastMessage,
  ToolDefinitionVo
} from "./types/agent";

export const App: React.FC = () => {
  const { scheme, setScheme, systemPrefersDark } = useColorScheme();

  const [userId, setUserId] = useState("userA");
  const [sessionId, setSessionId] = useState<string | null>(null);
  const [sessions, setSessions] = useState<SessionSummaryVo[]>([]);
  const [detail, setDetail] = useState<SessionDetailVo | null>(null);
  const [traces, setTraces] = useState<AgentTrace[]>([]);
  const [activeTraceId, setActiveTraceId] = useState<string | null>(null);
  const [tools, setTools] = useState<ToolDefinitionVo[]>([]);
  const [config, setConfig] = useState<RuntimeConfigVo | null>(null);
  const [health, setHealth] = useState<HealthInfo | null>(null);
  const [connectionError, setConnectionError] = useState(false);

  const [activeTab, setActiveTab] = useState<InspectorTabId>("trace");
  const [sending, setSending] = useState(false);
  const [pendingMessage, setPendingMessage] = useState<string | null>(null);

  const [isMobile, setIsMobile] = useState<boolean>(() =>
    typeof window !== "undefined" ? window.innerWidth <= 960 : false
  );
  const [mobileDrawer, setMobileDrawer] = useState<"sessions" | "inspector" | null>(
    null
  );

  const [createOpen, setCreateOpen] = useState(false);
  const [renameTarget, setRenameTarget] = useState<SessionSummaryVo | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<SessionSummaryVo | null>(null);
  const [settingsOpen, setSettingsOpen] = useState(false);

  const [toasts, setToasts] = useState<ToastMessage[]>([]);
  const toastSeqRef = useRef(0);
  const selectionVersionRef = useRef(0);

  const showToast = useCallback((text: string, isError = false) => {
    const id = ++toastSeqRef.current;
    setToasts((prev) => [...prev, { id, text, isError }]);
    setTimeout(() => {
      setToasts((prev) => prev.filter((item) => item.id !== id));
    }, 3200);
  }, []);

  useEffect(() => {
    const mq = window.matchMedia("(max-width: 960px)");
    const sync = () => {
      setIsMobile(mq.matches);
      if (!mq.matches) {
        setMobileDrawer(null);
      }
    };
    sync();
    mq.addEventListener("change", sync);
    return () => mq.removeEventListener("change", sync);
  }, []);

  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !document.querySelector("dialog[open]")) {
        setMobileDrawer(null);
      }
    };
    document.addEventListener("keydown", onKeyDown);
    return () => document.removeEventListener("keydown", onKeyDown);
  }, []);

  const refreshRuntimeMetadata = useCallback(async () => {
    const [healthRes, configRes, toolsRes] = await Promise.all([
      agentApi.getHealth(),
      agentApi.getConfig(),
      agentApi.listTools()
    ]);
    setHealth(healthRes);
    setConfig(configRes);
    setTools(toolsRes);
    setConnectionError(false);
  }, []);

  const loadSessionDetailAndTraces = useCallback(
    async (
      targetUserId: string,
      targetSessionId: string,
      preferredTraceId?: string | null
    ) => {
      const version = ++selectionVersionRef.current;
      const [detailRes, tracesRes] = await Promise.all([
        agentApi.getSessionDetail(targetUserId, targetSessionId),
        agentApi.listSessionTraces(targetUserId, targetSessionId)
      ]);
      if (selectionVersionRef.current !== version) return;
      setSessionId(targetSessionId);
      setDetail(detailRes);
      setTraces(tracesRes);
      const nextTraceId =
        preferredTraceId &&
        tracesRes.some((t) => t.traceId === preferredTraceId)
          ? preferredTraceId
          : tracesRes.length > 0
            ? tracesRes[tracesRes.length - 1].traceId
            : null;
      setActiveTraceId(nextTraceId);
      setMobileDrawer(null);
    },
    []
  );

  const ensureDefaultSessions = useCallback(
    async (targetUserId: string): Promise<SessionSummaryVo[]> => {
      let list = await agentApi.listSessions(targetUserId);
      if (list.length === 0 && targetUserId === "userA") {
        await agentApi.createSession(
          targetUserId,
          "window-1",
          "窗口1: 查天气记待办"
        );
        await agentApi.createSession(
          targetUserId,
          "window-2",
          "窗口2: 写周报记待办"
        );
        list = await agentApi.listSessions(targetUserId);
      } else if (list.length === 0) {
        await agentApi.createSession(
          targetUserId,
          null,
          `${targetUserId} 的工作窗口`
        );
        list = await agentApi.listSessions(targetUserId);
      }
      return list;
    },
    []
  );

  const switchUser = useCallback(
    async (
      nextUserId: string,
      preferredSessionId?: string | null,
      preferredTraceId?: string | null
    ) => {
      const uid = nextUserId.trim() || "userA";
      setUserId(uid);
      const list = await ensureDefaultSessions(uid);
      setSessions(list);
      const targetSessionId =
        preferredSessionId &&
        list.some((s) => s.sessionId === preferredSessionId)
          ? preferredSessionId
          : list[0]?.sessionId ?? null;
      if (targetSessionId) {
        await loadSessionDetailAndTraces(uid, targetSessionId, preferredTraceId);
      } else {
        setSessionId(null);
        setDetail(null);
        setTraces([]);
        setActiveTraceId(null);
      }
    },
    [ensureDefaultSessions, loadSessionDetailAndTraces]
  );

  useEffect(() => {
    let active = true;
    (async () => {
      try {
        await refreshRuntimeMetadata();
        if (!active) return;
        await switchUser("userA", "window-1");
      } catch (err) {
        if (!active) return;
        setConnectionError(true);
        showToast(
          `初始化失败: ${err instanceof Error ? err.message : String(err)}`,
          true
        );
      }
    })();
    return () => {
      active = false;
    };
  }, [refreshRuntimeMetadata, switchUser, showToast]);

  const handleSelectSession = useCallback(
    async (targetSessionId: string) => {
      try {
        await loadSessionDetailAndTraces(userId, targetSessionId);
      } catch (err) {
        showToast(err instanceof Error ? err.message : String(err), true);
      }
    },
    [userId, loadSessionDetailAndTraces, showToast]
  );

  const handleSwitchUser = useCallback(
    async (nextUserId: string) => {
      try {
        await switchUser(nextUserId);
      } catch (err) {
        showToast(err instanceof Error ? err.message : String(err), true);
      }
    },
    [switchUser, showToast]
  );

  const handleSendMessage = useCallback(
    async (message: string): Promise<boolean> => {
      if (!sessionId || sending) return false;
      setSending(true);
      setPendingMessage(message);
      try {
        const resp = await agentApi.chat(userId, sessionId, message);
        const list = await agentApi.listSessions(userId);
        setSessions(list);
        await loadSessionDetailAndTraces(
          userId,
          resp.sessionId,
          resp.traceId
        );
        return true;
      } catch (err) {
        showToast(
          `执行失败: ${err instanceof Error ? err.message : String(err)}`,
          true
        );
        return false;
      } finally {
        setSending(false);
        setPendingMessage(null);
      }
    },
    [userId, sessionId, sending, loadSessionDetailAndTraces, showToast]
  );

  const handleSelectTrace = useCallback(
    async (traceId: string) => {
      setActiveTraceId(traceId);
      if (!traceId) return;
      try {
        const freshTrace = await agentApi.getTrace(traceId);
        setTraces((prev) =>
          prev.map((item) => (item.traceId === traceId ? freshTrace : item))
        );
      } catch {
        // Keep cached trace if fetch fails transiently
      }
    },
    []
  );

  const handleJumpToTrace = useCallback(
    (traceId: string) => {
      void handleSelectTrace(traceId);
      setActiveTab("trace");
      if (isMobile) {
        setMobileDrawer("inspector");
      }
    },
    [handleSelectTrace, isMobile]
  );

  const handleCreateSession = useCallback(
    async (customSessionId: string | null, title: string) => {
      try {
        const created = await agentApi.createSession(
          userId,
          customSessionId,
          title
        );
        setCreateOpen(false);
        await switchUser(userId, created.sessionId);
        showToast(`已创建窗口「${created.title}」`);
      } catch (err) {
        showToast(err instanceof Error ? err.message : String(err), true);
      }
    },
    [userId, switchUser, showToast]
  );

  const handleRenameSession = useCallback(
    async (targetSessionId: string, title: string) => {
      try {
        await agentApi.renameSession(userId, targetSessionId, title);
        setRenameTarget(null);
        await switchUser(userId, sessionId, activeTraceId);
        showToast("窗口标题已更新");
      } catch (err) {
        showToast(err instanceof Error ? err.message : String(err), true);
      }
    },
    [userId, sessionId, activeTraceId, switchUser, showToast]
  );

  const handleDeleteSession = useCallback(
    async (targetSessionId: string) => {
      try {
        await agentApi.deleteSession(userId, targetSessionId);
        setDeleteTarget(null);
        await switchUser(
          userId,
          targetSessionId === sessionId ? null : sessionId
        );
        showToast("窗口已删除");
      } catch (err) {
        showToast(err instanceof Error ? err.message : String(err), true);
      }
    },
    [userId, sessionId, switchUser, showToast]
  );

  const handleCompressNow = useCallback(async () => {
    if (!sessionId) return;
    try {
      const updated = await agentApi.compressSession(userId, sessionId);
      setDetail(updated);
      const list = await agentApi.listSessions(userId);
      setSessions(list);
      showToast("已完成上下文滚动压缩");
    } catch (err) {
      showToast(err instanceof Error ? err.message : String(err), true);
    }
  }, [userId, sessionId, showToast]);

  const handleToggleTodo = useCallback(
    async (todoId: string) => {
      if (!sessionId) return;
      try {
        await agentApi.toggleTodo(userId, sessionId, todoId);
        await loadSessionDetailAndTraces(userId, sessionId, activeTraceId);
      } catch (err) {
        showToast(err instanceof Error ? err.message : String(err), true);
      }
    },
    [userId, sessionId, activeTraceId, loadSessionDetailAndTraces, showToast]
  );

  const handleDeleteTodo = useCallback(
    async (todoId: string) => {
      if (!sessionId) return;
      try {
        await agentApi.deleteTodo(userId, sessionId, todoId);
        await loadSessionDetailAndTraces(userId, sessionId, activeTraceId);
        showToast(`已删除待办 ${todoId}`);
      } catch (err) {
        showToast(err instanceof Error ? err.message : String(err), true);
      }
    },
    [userId, sessionId, activeTraceId, loadSessionDetailAndTraces, showToast]
  );

  const handleOpenSettings = useCallback(async () => {
    try {
      const cfg = await agentApi.getConfig();
      setConfig(cfg);
      setSettingsOpen(true);
    } catch (err) {
      showToast(err instanceof Error ? err.message : String(err), true);
    }
  }, [showToast]);

  const handleSaveRuntimeConfig = useCallback(
    async (req: RuntimeConfigUpdateRequest) => {
      try {
        const updated = await agentApi.updateRuntimeConfig(req);
        setConfig(updated);
        try {
          const healthRes = await agentApi.getHealth();
          setHealth(healthRes);
        } catch {
          // Ignore optional health refresh error
        }
        setSettingsOpen(false);
        showToast("运行时设置已更新");
      } catch (err) {
        showToast(err instanceof Error ? err.message : String(err), true);
      }
    },
    [showToast]
  );

  const activeTrace =
    traces.find((t) => t.traceId === activeTraceId) ??
    (traces.length > 0 ? traces[traces.length - 1] : null);

  return (
    <div className="app-shell">
      <Header
        health={health}
        config={config}
        connectionError={connectionError}
        sessionsDrawerOpen={mobileDrawer === "sessions"}
        inspectorDrawerOpen={mobileDrawer === "inspector"}
        onOpenSessionsDrawer={() =>
          setMobileDrawer((prev) => (prev === "sessions" ? null : "sessions"))
        }
        onOpenInspectorDrawer={() =>
          setMobileDrawer((prev) => (prev === "inspector" ? null : "inspector"))
        }
        onOpenSettings={handleOpenSettings}
      />

      {mobileDrawer ? (
        <div
          className="drawer-backdrop"
          onClick={() => setMobileDrawer(null)}
          aria-hidden="true"
        />
      ) : null}

      <div className="workbench">
        <SessionSidebar
          userId={userId}
          activeSessionId={sessionId}
          sessions={sessions}
          isMobile={isMobile}
          drawerOpen={mobileDrawer === "sessions"}
          onCloseDrawer={() => setMobileDrawer(null)}
          onSwitchUser={handleSwitchUser}
          onSelectSession={handleSelectSession}
          onOpenCreate={() => setCreateOpen(true)}
          onOpenRename={(s) => setRenameTarget(s)}
          onOpenDelete={(s) => setDeleteTarget(s)}
        />

        <ChatWorkspace
          userId={userId}
          sessionId={sessionId}
          detail={detail}
          traces={traces}
          sending={sending}
          pendingMessage={pendingMessage}
          onSendMessage={handleSendMessage}
          onJumpToTrace={handleJumpToTrace}
        />

        <InspectorPane
          activeTab={activeTab}
          onSelectTab={setActiveTab}
          detail={detail}
          traces={traces}
          activeTrace={activeTrace}
          activeTraceId={activeTraceId}
          onSelectTrace={(id) => void handleSelectTrace(id)}
          config={config}
          tools={tools}
          isMobile={isMobile}
          drawerOpen={mobileDrawer === "inspector"}
          onCloseDrawer={() => setMobileDrawer(null)}
          onCompressNow={() => void handleCompressNow()}
          onToggleTodo={(todoId) => void handleToggleTodo(todoId)}
          onDeleteTodo={(todoId) => void handleDeleteTodo(todoId)}
        />
      </div>

      <CreateSessionDialog
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        onSubmit={handleCreateSession}
      />

      <RenameSessionDialog
        session={renameTarget}
        onClose={() => setRenameTarget(null)}
        onSubmit={handleRenameSession}
      />

      <DeleteSessionDialog
        session={deleteTarget}
        onClose={() => setDeleteTarget(null)}
        onConfirm={handleDeleteSession}
      />

      <SettingsDialog
        open={settingsOpen}
        config={config}
        colorScheme={scheme}
        systemPrefersDark={systemPrefersDark}
        onChangeColorScheme={setScheme}
        onClose={() => setSettingsOpen(false)}
        onSaveRuntimeConfig={handleSaveRuntimeConfig}
      />

      <ToastRegion toasts={toasts} />
    </div>
  );
};

export default App;
