import React, { useEffect, useRef, useState } from "react";
import type {
  ColorSchemePreference,
  RuntimeConfigUpdateRequest,
  RuntimeConfigVo,
  SessionSummaryVo
} from "../types/agent";

function useNativeModal(
  open: boolean,
  onClose: () => void
): React.RefObject<HTMLDialogElement | null> {
  const dialogRef = useRef<HTMLDialogElement | null>(null);

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;

    if (open && !dialog.open) {
      dialog.showModal();
    } else if (!open && dialog.open) {
      dialog.close();
    }
  }, [open]);

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;

    const handleClose = () => {
      dialog.returnValue = "";
      onClose();
    };
    dialog.addEventListener("close", handleClose);

    if (!("closedBy" in HTMLDialogElement.prototype)) {
      const isOutside = (e: PointerEvent) => {
        const r = dialog.getBoundingClientRect();
        return (
          e.clientX < r.left ||
          e.clientX > r.right ||
          e.clientY < r.top ||
          e.clientY > r.bottom
        );
      };
      let pressedOutside = false;
      const handlePointerDown = (e: PointerEvent) => {
        pressedOutside = isOutside(e);
      };
      const handlePointerUp = (e: PointerEvent) => {
        if (pressedOutside && isOutside(e)) {
          dialog.close();
        }
      };
      dialog.addEventListener("pointerdown", handlePointerDown);
      dialog.addEventListener("pointerup", handlePointerUp);
      return () => {
        dialog.removeEventListener("close", handleClose);
        dialog.removeEventListener("pointerdown", handlePointerDown);
        dialog.removeEventListener("pointerup", handlePointerUp);
      };
    }

    return () => {
      dialog.removeEventListener("close", handleClose);
    };
  }, [onClose]);

  return dialogRef;
}

/* ---------- Create Session Dialog ---------- */
interface CreateSessionDialogProps {
  open: boolean;
  onClose: () => void;
  onSubmit: (sessionId: string | null, title: string) => Promise<void>;
}

export const CreateSessionDialog: React.FC<CreateSessionDialogProps> = ({
  open,
  onClose,
  onSubmit
}) => {
  const dialogRef = useNativeModal(open, onClose);
  const [title, setTitle] = useState("");
  const [customSessionId, setCustomSessionId] = useState("");
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (open) {
      setTitle("");
      setCustomSessionId("");
    }
  }, [open]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const cleanTitle = title.trim();
    if (!cleanTitle || submitting) return;
    setSubmitting(true);
    try {
      await onSubmit(customSessionId.trim() || null, cleanTitle);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <dialog
      ref={dialogRef}
      id="createSessionDialog"
      aria-labelledby="createDialogTitle"
      {...({ closedby: "any" } as Record<string, unknown>)}
    >
      <form method="dialog" className="dialog-form" onSubmit={handleSubmit}>
        <h1 id="createDialogTitle">新建独立对话窗口</h1>
        <div className="field">
          <label htmlFor="newSessionTitleInput">窗口标题</label>
          <input
            type="text"
            id="newSessionTitleInput"
            placeholder="例如：出差行程规划"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            required
            autoFocus
          />
        </div>
        <div className="field">
          <label htmlFor="newSessionIdInput">自定义窗口 ID（可选）</label>
          <input
            type="text"
            id="newSessionIdInput"
            placeholder="留空将自动生成 win-xxxx"
            value={customSessionId}
            onChange={(e) => setCustomSessionId(e.target.value)}
          />
        </div>
        <div className="dialog-actions">
          <button
            type="button"
            className="btn-secondary"
            onClick={() => dialogRef.current?.close("cancel")}
          >
            取消
          </button>
          <button type="submit" className="btn-primary" disabled={submitting}>
            创建窗口
          </button>
        </div>
      </form>
    </dialog>
  );
};

/* ---------- Rename Session Dialog ---------- */
interface RenameSessionDialogProps {
  session: SessionSummaryVo | null;
  onClose: () => void;
  onSubmit: (sessionId: string, title: string) => Promise<void>;
}

export const RenameSessionDialog: React.FC<RenameSessionDialogProps> = ({
  session,
  onClose,
  onSubmit
}) => {
  const dialogRef = useNativeModal(Boolean(session), onClose);
  const [title, setTitle] = useState("");
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (session) {
      setTitle(session.title);
    }
  }, [session]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const cleanTitle = title.trim();
    if (!session || !cleanTitle || submitting) return;
    setSubmitting(true);
    try {
      await onSubmit(session.sessionId, cleanTitle);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <dialog
      ref={dialogRef}
      id="renameSessionDialog"
      aria-labelledby="renameDialogTitle"
      {...({ closedby: "any" } as Record<string, unknown>)}
    >
      <form method="dialog" className="dialog-form" onSubmit={handleSubmit}>
        <h1 id="renameDialogTitle">重命名窗口</h1>
        <div className="field">
          <label htmlFor="renameTitleInput">新窗口标题</label>
          <input
            type="text"
            id="renameTitleInput"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            required
            autoFocus
          />
        </div>
        <div className="dialog-actions">
          <button
            type="button"
            className="btn-secondary"
            onClick={() => dialogRef.current?.close("cancel")}
          >
            取消
          </button>
          <button type="submit" className="btn-primary" disabled={submitting}>
            保存
          </button>
        </div>
      </form>
    </dialog>
  );
};

/* ---------- Delete Session Dialog ---------- */
interface DeleteSessionDialogProps {
  session: SessionSummaryVo | null;
  onClose: () => void;
  onConfirm: (sessionId: string) => Promise<void>;
}

export const DeleteSessionDialog: React.FC<DeleteSessionDialogProps> = ({
  session,
  onClose,
  onConfirm
}) => {
  const dialogRef = useNativeModal(Boolean(session), onClose);
  const [submitting, setSubmitting] = useState(false);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!session || submitting) return;
    setSubmitting(true);
    try {
      await onConfirm(session.sessionId);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <dialog
      ref={dialogRef}
      id="deleteSessionDialog"
      aria-labelledby="deleteDialogTitle"
      {...({ closedby: "any" } as Record<string, unknown>)}
    >
      <form method="dialog" className="dialog-form" onSubmit={handleSubmit}>
        <h1 id="deleteDialogTitle">删除对话窗口？</h1>
        <p className="dialog-desc">
          {session
            ? `确认删除窗口「${session.title}」(${session.sessionId})？该窗口的对话历史、待办事项、记忆和 Trace 记录将被清空，其他窗口不受影响。`
            : "将清空该窗口的对话历史、待办事项、记忆和 Trace 记录，其他窗口不受影响。"}
        </p>
        <div className="dialog-actions">
          <button
            type="button"
            className="btn-secondary"
            autoFocus
            onClick={() => dialogRef.current?.close("cancel")}
          >
            保留窗口
          </button>
          <button type="submit" className="btn-danger" disabled={submitting}>
            确认删除
          </button>
        </div>
      </form>
    </dialog>
  );
};

/* ---------- Settings Dialog ---------- */
interface SettingsDialogProps {
  open: boolean;
  config: RuntimeConfigVo | null;
  colorScheme: ColorSchemePreference;
  systemPrefersDark: boolean;
  onChangeColorScheme: (scheme: ColorSchemePreference) => void;
  onClose: () => void;
  onSaveRuntimeConfig: (req: RuntimeConfigUpdateRequest) => Promise<void>;
}

export const SettingsDialog: React.FC<SettingsDialogProps> = ({
  open,
  config,
  colorScheme,
  systemPrefersDark,
  onChangeColorScheme,
  onClose,
  onSaveRuntimeConfig
}) => {
  const dialogRef = useNativeModal(open, onClose);
  const [provider, setProvider] = useState("auto");
  const [baseUrl, setBaseUrl] = useState("");
  const [model, setModel] = useState("");
  const [apiKey, setApiKey] = useState("");
  const [clearApiKey, setClearApiKey] = useState(false);
  const [maxIterations, setMaxIterations] = useState(8);
  const [maxRecentTurns, setMaxRecentTurns] = useState(6);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (open && config) {
      setProvider(config.provider || "auto");
      setBaseUrl(config.baseUrl || "");
      setModel(config.model || "");
      setApiKey("");
      setClearApiKey(false);
      setMaxIterations(config.maxIterations || 8);
      setMaxRecentTurns(config.maxRecentTurns || 6);
    }
  }, [open, config]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (submitting) return;
    setSubmitting(true);
    try {
      await onSaveRuntimeConfig({
        provider,
        baseUrl: baseUrl.trim(),
        model: model.trim(),
        apiKey: apiKey.trim() || null,
        clearApiKey,
        maxIterations: Number(maxIterations),
        maxRecentTurns: Number(maxRecentTurns)
      });
      setApiKey("");
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <dialog
      ref={dialogRef}
      id="settingsDialog"
      aria-labelledby="settingsDialogTitle"
      {...({ closedby: "any" } as Record<string, unknown>)}
    >
      <form method="dialog" className="dialog-form" onSubmit={handleSubmit}>
        <h1 id="settingsDialogTitle">工作台与运行时设置</h1>

        <fieldset className="field">
          <legend>外观主题</legend>
          <div
            className="segmented-control"
            role="radiogroup"
            aria-label="外观主题选择"
          >
            <label className="segment-option">
              <input
                type="radio"
                name="colorScheme"
                value="light dark"
                checked={colorScheme === "light dark"}
                onChange={() => onChangeColorScheme("light dark")}
              />
              <span>跟随系统</span>
            </label>
            <label className="segment-option">
              <input
                type="radio"
                name="colorScheme"
                value="light"
                checked={colorScheme === "light"}
                onChange={() => onChangeColorScheme("light")}
              />
              <span>浅色</span>
            </label>
            <label className="segment-option">
              <input
                type="radio"
                name="colorScheme"
                value="dark"
                checked={colorScheme === "dark"}
                onChange={() => onChangeColorScheme("dark")}
              />
              <span>深色</span>
            </label>
          </div>
          {colorScheme === "light dark" ? (
            <span className="field-hint">
              当前系统外观：{systemPrefersDark ? "深色" : "浅色"}
            </span>
          ) : null}
        </fieldset>

        <div className="field">
          <label htmlFor="providerSelect">LLM 提供方模式</label>
          <select
            id="providerSelect"
            value={provider}
            onChange={(e) => setProvider(e.target.value)}
          >
            <option value="auto">
              auto（有 Key 走真实模型，无 Key 走本地 Mock）
            </option>
            <option value="mock">mock（始终使用内置规则演示引擎）</option>
            <option value="openai">
              openai（强制使用 OpenAI 兼容接口）
            </option>
          </select>
        </div>

        <div className="field">
          <label htmlFor="baseUrlInput">API Base URL</label>
          <input
            type="url"
            id="baseUrlInput"
            placeholder="https://api.openai.com/v1"
            value={baseUrl}
            onChange={(e) => setBaseUrl(e.target.value)}
          />
        </div>

        <div className="field">
          <label htmlFor="modelInput">模型名称</label>
          <input
            type="text"
            id="modelInput"
            placeholder="gpt-4o-mini"
            value={model}
            onChange={(e) => setModel(e.target.value)}
          />
        </div>

        <div className="field">
          <label htmlFor="apiKeyInput">
            临时 API Key（仅存当前进程内存，不落盘不回显）
          </label>
          <input
            type="password"
            id="apiKeyInput"
            placeholder={
              config?.apiKeyConfigured
                ? "已配置 Key（留空保持不变）"
                : "未配置 Key（可选填写）"
            }
            value={apiKey}
            onChange={(e) => setApiKey(e.target.value)}
            autoComplete="off"
          />
          <label className="checkbox-inline">
            <input
              type="checkbox"
              checked={clearApiKey}
              onChange={(e) => setClearApiKey(e.target.checked)}
            />
            <span>清空当前内存中的 API Key 并切回零密钥状态</span>
          </label>
        </div>

        <div className="field-row">
          <div className="field">
            <label htmlFor="maxIterationsInput">最大 Loop 轮次</label>
            <input
              type="number"
              id="maxIterationsInput"
              min={1}
              max={20}
              value={maxIterations}
              onChange={(e) => setMaxIterations(Number(e.target.value))}
            />
          </div>
          <div className="field">
            <label htmlFor="maxRecentTurnsInput">压缩前保留轮次</label>
            <input
              type="number"
              id="maxRecentTurnsInput"
              min={1}
              max={50}
              value={maxRecentTurns}
              onChange={(e) => setMaxRecentTurns(Number(e.target.value))}
            />
          </div>
        </div>

        <div className="dialog-actions">
          <button
            type="button"
            className="btn-secondary"
            onClick={() => dialogRef.current?.close("cancel")}
          >
            关闭
          </button>
          <button type="submit" className="btn-primary" disabled={submitting}>
            应用设置
          </button>
        </div>
      </form>
    </dialog>
  );
};
