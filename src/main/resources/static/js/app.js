import { agentApi } from "/js/api.js";

const state = {
    userId: "userA",
    sessionId: null,
    sessions: [],
    detail: null,
    traces: [],
    activeTraceId: null,
    tools: [],
    config: null,
    sending: false,
    pendingRenameSessionId: null,
    pendingDeleteSessionId: null
};

const els = {
    runtimeStatusText: document.getElementById("runtimeStatusText"),
    userSwitchForm: document.getElementById("userSwitchForm"),
    userIdInput: document.getElementById("userIdInput"),
    presetButtons: Array.from(document.querySelectorAll(".preset-link")),
    sessionList: document.getElementById("sessionList"),
    newSessionBtn: document.getElementById("newSessionBtn"),
    activeWindowTitle: document.getElementById("activeWindowTitle"),
    activeSessionMeta: document.getElementById("activeSessionMeta"),
    scenarioSelect: document.getElementById("scenarioSelect"),
    chatStream: document.getElementById("chatStream"),
    chatForm: document.getElementById("chatForm"),
    messageInput: document.getElementById("messageInput"),
    sendBtn: document.getElementById("sendBtn"),
    tabs: Array.from(document.querySelectorAll('[role="tab"]')),
    panels: Array.from(document.querySelectorAll('[role="tabpanel"]')),
    traceHistorySelect: document.getElementById("traceHistorySelect"),
    traceContent: document.getElementById("traceContent"),
    contextContent: document.getElementById("contextContent"),
    compressNowBtn: document.getElementById("compressNowBtn"),
    memoryContent: document.getElementById("memoryContent"),
    todosContent: document.getElementById("todosContent"),
    toolsContent: document.getElementById("toolsContent"),
    createSessionDialog: document.getElementById("createSessionDialog"),
    createSessionForm: document.getElementById("createSessionForm"),
    newSessionTitleInput: document.getElementById("newSessionTitleInput"),
    newSessionIdInput: document.getElementById("newSessionIdInput"),
    renameSessionDialog: document.getElementById("renameSessionDialog"),
    renameSessionForm: document.getElementById("renameSessionForm"),
    renameTitleInput: document.getElementById("renameTitleInput"),
    deleteSessionDialog: document.getElementById("deleteSessionDialog"),
    deleteSessionForm: document.getElementById("deleteSessionForm"),
    deleteDialogDesc: document.getElementById("deleteDialogDesc"),
    settingsDialog: document.getElementById("settingsDialog"),
    settingsForm: document.getElementById("settingsForm"),
    openSettingsBtn: document.getElementById("openSettingsBtn"),
    providerSelect: document.getElementById("providerSelect"),
    baseUrlInput: document.getElementById("baseUrlInput"),
    modelInput: document.getElementById("modelInput"),
    apiKeyInput: document.getElementById("apiKeyInput"),
    clearApiKeyCheckbox: document.getElementById("clearApiKeyCheckbox"),
    maxIterationsInput: document.getElementById("maxIterationsInput"),
    maxRecentTurnsInput: document.getElementById("maxRecentTurnsInput"),
    sessionsPane: document.getElementById("sessionsPane"),
    inspectorPane: document.getElementById("inspectorPane"),
    drawerBackdrop: document.getElementById("drawerBackdrop"),
    openSessionsDrawerBtn: document.getElementById("openSessionsDrawerBtn"),
    openInspectorDrawerBtn: document.getElementById("openInspectorDrawerBtn"),
    toastRegion: document.getElementById("toastRegion")
};

/* ---------- Theme Management (modern-web-guidance dark-mode-toggle) ---------- */
function applyColorScheme(scheme) {
    const meta = document.querySelector('meta[name="color-scheme"]');
    if (!meta) return;
    meta.content = scheme === "light" || scheme === "dark" ? scheme : "light dark";
    document.querySelectorAll('input[name="colorScheme"]').forEach(radio => {
        radio.checked = radio.value === meta.content;
    });
}

function initThemeSync() {
    let current = "light dark";
    try {
        const stored = localStorage.getItem("color-scheme");
        if (stored === "light" || stored === "dark") {
            current = stored;
        }
    } catch (e) {
        // Ignore
    }
    applyColorScheme(current);

    window.addEventListener("storage", event => {
        if (event.key === "color-scheme") {
            applyColorScheme(event.newValue || "light dark");
        }
    });
}

/* ---------- Native Dialog Light-Dismiss & Lifecycle ---------- */
function initDialogs() {
    const allDialogs = Array.from(document.querySelectorAll("dialog"));
    allDialogs.forEach(dialog => {
        dialog.addEventListener("close", () => {
            dialog.returnValue = "";
        });
        dialog.querySelectorAll("[data-dialog-cancel]").forEach(btn => {
            btn.addEventListener("click", () => dialog.close("cancel"));
        });
    });

    if (!("closedBy" in HTMLDialogElement.prototype)) {
        const isOutside = (e, dialog) => {
            const r = dialog.getBoundingClientRect();
            return e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom;
        };
        document.querySelectorAll('dialog[closedby="any"]').forEach(dialog => {
            let pressedOutside = false;
            dialog.addEventListener("pointerdown", e => {
                pressedOutside = isOutside(e, dialog);
            });
            dialog.addEventListener("pointerup", e => {
                if (pressedOutside && isOutside(e, dialog)) {
                    dialog.close();
                }
            });
        });
    }
}

/* ---------- Accessible Tablist ---------- */
function activateTab(tabButton, focusTab = false) {
    const targetPanelId = tabButton.id.replace("tab-", "panel-");
    els.tabs.forEach(t => {
        const selected = t === tabButton;
        t.setAttribute("aria-selected", String(selected));
    });
    els.panels.forEach(panel => {
        if (panel.id === targetPanelId) {
            panel.removeAttribute("hidden");
            panel.setAttribute("tabindex", "0");
        } else {
            panel.setAttribute("hidden", "until-found");
            panel.removeAttribute("tabindex");
        }
    });
    if (focusTab) {
        tabButton.focus();
    }
}

function initTabs() {
    els.tabs.forEach((tab, index) => {
        tab.addEventListener("click", () => activateTab(tab));
        tab.addEventListener("keydown", e => {
            let nextIndex = null;
            if (e.key === "ArrowRight") nextIndex = (index + 1) % els.tabs.length;
            else if (e.key === "ArrowLeft") nextIndex = (index - 1 + els.tabs.length) % els.tabs.length;
            else if (e.key === "Home") nextIndex = 0;
            else if (e.key === "End") nextIndex = els.tabs.length - 1;
            if (nextIndex !== null) {
                e.preventDefault();
                activateTab(els.tabs[nextIndex], true);
            }
        });
    });

    els.panels.forEach(panel => {
        panel.addEventListener("beforematch", () => {
            const tab = document.getElementById(panel.id.replace("panel-", "tab-"));
            if (tab) activateTab(tab);
        });
    });
}

/* ---------- Mobile Drawers ---------- */
function closeDrawers() {
    els.sessionsPane.classList.remove("drawer-open");
    els.inspectorPane.classList.remove("drawer-open");
    els.drawerBackdrop.hidden = true;
}

function openDrawer(pane) {
    closeDrawers();
    pane.classList.add("drawer-open");
    els.drawerBackdrop.hidden = false;
}

/* ---------- Toast ---------- */
function showToast(message, isError = false) {
    const toast = document.createElement("div");
    toast.className = isError ? "toast error" : "toast";
    toast.textContent = message;
    els.toastRegion.appendChild(toast);
    setTimeout(() => {
        toast.remove();
    }, 3200);
}

/* ---------- Safe DOM Helpers ---------- */
function el(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = text;
    return node;
}

function clearNode(node) {
    while (node.firstChild) {
        node.removeChild(node.firstChild);
    }
}

function renderInlineSegments(parent, text) {
    const parts = String(text).split(/(`[^`]+`)/g);
    parts.forEach(part => {
        if (part.startsWith("`") && part.endsWith("`") && part.length > 2) {
            const code = document.createElement("code");
            code.textContent = part.slice(1, -1);
            parent.appendChild(code);
        } else if (part) {
            parent.appendChild(document.createTextNode(part));
        }
    });
}

function renderFormattedText(container, text) {
    const lines = String(text || "").split(/\r?\n/);
    let currentList = null;

    lines.forEach(rawLine => {
        const line = rawLine.trimEnd();
        const bulletMatch = line.match(/^[-*]\s+(.*)$/);
        if (bulletMatch) {
            if (!currentList) {
                currentList = document.createElement("ul");
                container.appendChild(currentList);
            }
            const li = document.createElement("li");
            renderInlineSegments(li, bulletMatch[1]);
            currentList.appendChild(li);
            return;
        }
        currentList = null;
        if (!line.trim()) {
            return;
        }
        const p = document.createElement("p");
        renderInlineSegments(p, line);
        container.appendChild(p);
    });
}

/* ---------- Data Loading & Rendering ---------- */
async function refreshStatusAndConfig() {
    const [config, tools] = await Promise.all([agentApi.getConfig(), agentApi.listTools()]);
    state.config = config;
    state.tools = tools;
    els.runtimeStatusText.textContent = `${config.activeMode} · ${config.registeredToolCount} 个工具就绪`;
    renderToolsPanel();
}

async function ensureDefaultSessionsForUser(userId) {
    let sessions = await agentApi.listSessions(userId);
    if (sessions.length === 0 && userId === "userA") {
        await agentApi.createSession(userId, "window-1", "窗口1: 查天气记待办");
        await agentApi.createSession(userId, "window-2", "窗口2: 写周报记待办");
        sessions = await agentApi.listSessions(userId);
    } else if (sessions.length === 0) {
        await agentApi.createSession(userId, null, `${userId} 的工作窗口`);
        sessions = await agentApi.listSessions(userId);
    }
    return sessions;
}

async function switchUser(newUserId, preferredSessionId = null) {
    const uid = (newUserId || "").trim() || "userA";
    state.userId = uid;
    els.userIdInput.value = uid;
    els.presetButtons.forEach(btn => {
        btn.classList.toggle("active", btn.dataset.user === uid);
    });

    state.sessions = await ensureDefaultSessionsForUser(uid);
    renderSessionList();

    const target = preferredSessionId && state.sessions.some(s => s.sessionId === preferredSessionId)
        ? preferredSessionId
        : state.sessions[0]?.sessionId;
    if (target) {
        await selectSession(target);
    }
}

async function selectSession(sessionId) {
    state.sessionId = sessionId;
    renderSessionList();

    const [detail, traces] = await Promise.all([
        agentApi.getSessionDetail(state.userId, sessionId),
        agentApi.listSessionTraces(state.userId, sessionId)
    ]);
    state.detail = detail;
    state.traces = traces;
    state.activeTraceId = traces.length > 0 ? traces[traces.length - 1].traceId : null;

    els.activeWindowTitle.textContent = detail.title;
    els.activeSessionMeta.textContent = `${detail.userId} / ${detail.sessionId} · ${detail.turnCount} 轮`;

    renderChatStream();
    renderTraceSelector();
    renderTracePanel();
    renderContextPanel();
    renderMemoryPanel();
    renderTodosPanel();
    closeDrawers();
}

function renderSessionList() {
    clearNode(els.sessionList);
    state.sessions.forEach(session => {
        const li = el("li", session.sessionId === state.sessionId ? "session-item active" : "session-item");

        const selectBtn = el("button", "session-select-btn");
        selectBtn.type = "button";
        selectBtn.addEventListener("click", () => selectSession(session.sessionId));

        const titleSpan = el("span", "session-title", session.title);
        const metaSpan = el("span", "session-meta", `${session.sessionId} · ${session.turnCount} 轮 · ${session.memoryCount} 记忆`);
        selectBtn.append(titleSpan, metaSpan);

        const actions = el("div", "session-row-actions");
        const renameBtn = el("button", "action-icon-btn", "改名");
        renameBtn.type = "button";
        renameBtn.title = "重命名窗口";
        renameBtn.addEventListener("click", e => {
            e.stopPropagation();
            state.pendingRenameSessionId = session.sessionId;
            els.renameTitleInput.value = session.title;
            els.renameSessionDialog.showModal();
        });

        const deleteBtn = el("button", "action-icon-btn danger", "删除");
        deleteBtn.type = "button";
        deleteBtn.title = "删除窗口";
        deleteBtn.addEventListener("click", e => {
            e.stopPropagation();
            state.pendingDeleteSessionId = session.sessionId;
            els.deleteDialogDesc.textContent = `确认删除窗口「${session.title}」(${session.sessionId})？该窗口的对话、待办、记忆和 Trace 将被清空。`;
            els.deleteSessionDialog.showModal();
        });

        actions.append(renameBtn, deleteBtn);
        li.append(selectBtn, actions);
        els.sessionList.appendChild(li);
    });
}

function renderChatStream() {
    clearNode(els.chatStream);
    const turns = state.detail?.turns || [];
    if (turns.length === 0) {
        const empty = el("div", "empty-state");
        empty.append(
            el("h3", null, "独立窗口已就绪"),
            el("p", null, "当前窗口拥有完全隔离的对话历史、待办列表与记忆空间。你可以直接提问，或从上方下拉框选择示例场景。")
        );
        els.chatStream.appendChild(empty);
        return;
    }

    const traceById = new Map(state.traces.map(t => [t.traceId, t]));

    turns.forEach(turn => {
        const block = el("div", "turn-block");

        const userBubble = el("div", "bubble user");
        userBubble.textContent = turn.userInput;
        block.appendChild(userBubble);

        const assistantBubble = el("div", "bubble assistant");
        renderFormattedText(assistantBubble, turn.assistantAnswer);

        const trace = traceById.get(turn.traceId);
        const strip = el("div", "turn-trace-strip");
        const toolCount = turn.toolDigests ? turn.toolDigests.length : 0;
        const duration = trace ? `${trace.totalDurationMs}ms` : "";
        const stepsCount = trace ? trace.llmCallCount : 1;
        const infoText = `第 ${turn.turnIndex} 轮 · ${stepsCount} 次决策 · ${toolCount} 次工具调用${duration ? " · " + duration : ""}`;
        strip.appendChild(el("span", null, infoText));

        if (turn.traceId) {
            const jumpBtn = el("button", "trace-jump-btn", "查看 Trace");
            jumpBtn.type = "button";
            jumpBtn.addEventListener("click", () => {
                state.activeTraceId = turn.traceId;
                els.traceHistorySelect.value = turn.traceId;
                renderTracePanel();
                renderContextPanel();
                renderMemoryPanel();
                activateTab(document.getElementById("tab-trace"));
                if (window.innerWidth <= 960) {
                    openDrawer(els.inspectorPane);
                }
            });
            strip.appendChild(jumpBtn);
        }

        assistantBubble.appendChild(strip);
        block.appendChild(assistantBubble);
        els.chatStream.appendChild(block);
    });

    els.chatStream.scrollTop = els.chatStream.scrollHeight;
}

function getActiveTrace() {
    if (!state.traces.length) return null;
    return state.traces.find(t => t.traceId === state.activeTraceId) || state.traces[state.traces.length - 1];
}

function renderTraceSelector() {
    clearNode(els.traceHistorySelect);
    if (state.traces.length === 0) {
        const opt = document.createElement("option");
        opt.value = "";
        opt.textContent = "暂无执行记录";
        els.traceHistorySelect.appendChild(opt);
        return;
    }
    state.traces.forEach((trace, idx) => {
        const opt = document.createElement("option");
        opt.value = trace.traceId;
        const inputSnippet = (trace.userInput || "").slice(0, 18);
        opt.textContent = `#${idx + 1} ${inputSnippet} (${trace.totalDurationMs}ms)`;
        els.traceHistorySelect.appendChild(opt);
    });
    if (state.activeTraceId) {
        els.traceHistorySelect.value = state.activeTraceId;
    }
}

function renderTracePanel() {
    clearNode(els.traceContent);
    const trace = getActiveTrace();
    if (!trace) {
        els.traceContent.appendChild(el("p", "muted-copy", "发送消息后，此处将展示每轮 LLM 决策思考、工具参数校验、执行结果与耗时明细。"));
        return;
    }

    const summary = el("div", "inspector-section");
    const grid = el("div", "kv-grid");
    const rows = [
        ["Trace ID", trace.traceId],
        ["终止原因", trace.terminationReason],
        ["LLM / 工具次数", `${trace.llmCallCount} / ${trace.toolCallCount}`],
        ["总耗时", `${trace.totalDurationMs} ms`]
    ];
    rows.forEach(([k, v]) => {
        grid.append(el("span", "kv-label", k), el("span", "kv-value", v));
    });
    summary.appendChild(grid);
    els.traceContent.appendChild(summary);

    (trace.steps || []).forEach(step => {
        const hasError = step.toolSuccess === false || Boolean(step.errorMessage);
        const card = el("div", hasError ? "trace-step is-error" : "trace-step");

        const head = el("div", "trace-step-head");
        const title = step.toolName ? `Step ${step.stepIndex} · ${step.phase} (${step.toolName})` : `Step ${step.stepIndex} · ${step.phase}`;
        head.append(el("span", null, title), el("span", null, `${step.durationMs || 0}ms`));
        card.appendChild(head);

        if (step.thought) {
            card.appendChild(el("p", "muted-copy", `思考: ${step.thought}`));
        }
        if (step.toolArguments) {
            card.appendChild(el("pre", "code-block", `Args: ${JSON.stringify(step.toolArguments, null, 2)}`));
        }
        if (step.toolResult) {
            card.appendChild(el("pre", "code-block", `Result: ${step.toolResult}`));
        }
        if (step.errorMessage) {
            card.appendChild(el("pre", "code-block", `Error: ${step.errorMessage}`));
        }
        els.traceContent.appendChild(card);
    });
}

function renderContextPanel() {
    clearNode(els.contextContent);
    const detail = state.detail;
    if (!detail) return;

    const trace = getActiveTrace();
    const stats = trace?.contextStats;
    const maxChars = state.config?.maxContextChars || 6000;
    const usedChars = stats?.estimatedPromptChars || 0;
    const pct = Math.min(100, Math.round((usedChars / maxChars) * 100));

    const budgetSec = el("div", "inspector-section");
    budgetSec.appendChild(el("h3", "inspector-heading", "上下文字符预算"));
    const track = el("div", "progress-track");
    const fill = el("div", "progress-fill");
    fill.style.width = `${pct}%`;
    track.appendChild(fill);
    budgetSec.appendChild(track);

    const grid = el("div", "kv-grid");
    [
        ["总轮次 / 注入历史轮次", `${detail.turnCount} / ${stats ? stats.historyTurnsIncluded : detail.turnCount}`],
        ["已压缩至轮次", String(detail.compressedUpToTurnIndex || 0)],
        ["估算 Prompt 字符 / Tokens", stats ? `${stats.estimatedPromptChars} / ~${stats.estimatedPromptTokens}` : "0 / 0"],
        ["触发过压缩", stats?.compressionTriggered ? "是" : "否"]
    ].forEach(([k, v]) => {
        grid.append(el("span", "kv-label", k), el("span", "kv-value", v));
    });
    budgetSec.appendChild(grid);
    els.contextContent.appendChild(budgetSec);

    const summarySec = el("div", "inspector-section");
    summarySec.appendChild(el("h3", "inspector-heading", "滚动压缩摘要"));
    if (detail.compressedSummary) {
        summarySec.appendChild(el("pre", "code-block", detail.compressedSummary));
    } else {
        summarySec.appendChild(el("p", "muted-copy", "当前尚未触发滚动压缩；当对话超过阈值或点击「立即压缩」时，早期对话会折叠至此。"));
    }
    els.contextContent.appendChild(summarySec);
}

function renderMemoryPanel() {
    clearNode(els.memoryContent);
    const memories = state.detail?.memories || [];
    const trace = getActiveTrace();
    const recalledSet = new Set(trace?.contextStats?.recalledMemoryKeys || []);

    if (memories.length === 0) {
        els.memoryContent.appendChild(el("p", "muted-copy", "当前窗口暂无记忆条目。执行工具或表达个人偏好后，系统将在 Turn 结束后自动提取并去重存储。"));
        return;
    }

    memories.forEach(mem => {
        const isRecalled = recalledSet.has(mem.key);
        const row = el("div", isRecalled ? "memory-row recalled" : "memory-row");
        const badgeText = isRecalled ? "本轮已召回 · " : "";
        row.appendChild(el("div", "memory-meta", `${badgeText}${mem.type} | ${mem.key} · 重要度 ${mem.importance} · 命中 ${mem.accessCount} 次`));
        row.appendChild(el("div", null, mem.content));
        els.memoryContent.appendChild(row);
    });
}

function renderTodosPanel() {
    clearNode(els.todosContent);
    const todos = state.detail?.todos || [];
    if (todos.length === 0) {
        els.todosContent.appendChild(el("p", "muted-copy", "当前窗口暂无待办事项。各窗口待办按 userId + sessionId 严格隔离。"));
        return;
    }

    todos.forEach(item => {
        const row = el("div", "todo-row");

        const label = el("label", "todo-check");
        const checkbox = document.createElement("input");
        checkbox.type = "checkbox";
        checkbox.checked = Boolean(item.completed);
        checkbox.addEventListener("change", async () => {
            try {
                await agentApi.toggleTodo(state.userId, state.sessionId, item.id);
                await selectSession(state.sessionId);
            } catch (err) {
                checkbox.checked = !checkbox.checked;
                showToast(err.message, true);
            }
        });

        const titleSpan = el("span", item.completed ? "todo-title completed" : "todo-title", `[${item.id}] ${item.title} (${item.priority})`);
        label.append(checkbox, titleSpan);

        const delBtn = el("button", "action-icon-btn danger", "删除");
        delBtn.type = "button";
        delBtn.addEventListener("click", async () => {
            try {
                await agentApi.deleteTodo(state.userId, state.sessionId, item.id);
                await selectSession(state.sessionId);
                showToast(`已删除待办 ${item.id}`);
            } catch (err) {
                showToast(err.message, true);
            }
        });

        row.append(label, delBtn);
        els.todosContent.appendChild(row);
    });
}

function renderToolsPanel() {
    clearNode(els.toolsContent);
    if (!state.tools.length) {
        els.toolsContent.appendChild(el("p", "muted-copy", "暂无已注册工具。"));
        return;
    }
    state.tools.forEach(tool => {
        const item = el("div", "tool-item");
        item.appendChild(el("div", "tool-name", tool.name));
        item.appendChild(el("p", "muted-copy", tool.description));
        if (tool.parametersSchema) {
            item.appendChild(el("pre", "code-block", JSON.stringify(tool.parametersSchema, null, 2)));
        }
        els.toolsContent.appendChild(item);
    });
}

/* ---------- User Actions ---------- */
async function sendChatMessage(messageText) {
    const msg = (messageText || "").trim();
    if (!msg || state.sending || !state.sessionId) return;

    state.sending = true;
    els.sendBtn.disabled = true;
    els.sendBtn.textContent = "思考中...";

    try {
        const resp = await agentApi.chat(state.userId, state.sessionId, msg);
        els.messageInput.value = "";
        els.messageInput.style.height = "auto";
        await switchUser(state.userId, resp.sessionId);
        state.activeTraceId = resp.traceId;
        els.traceHistorySelect.value = resp.traceId;
        renderTracePanel();
        renderContextPanel();
        renderMemoryPanel();
    } catch (err) {
        showToast("执行失败: " + err.message, true);
    } finally {
        state.sending = false;
        els.sendBtn.disabled = false;
        els.sendBtn.textContent = "发送";
        els.messageInput.focus();
    }
}

function bindEvents() {
    els.userSwitchForm.addEventListener("submit", async e => {
        e.preventDefault();
        try {
            await switchUser(els.userIdInput.value);
        } catch (err) {
            showToast(err.message, true);
        }
    });

    els.presetButtons.forEach(btn => {
        btn.addEventListener("click", async () => {
            try {
                await switchUser(btn.dataset.user);
            } catch (err) {
                showToast(err.message, true);
            }
        });
    });

    els.scenarioSelect.addEventListener("change", () => {
        const val = els.scenarioSelect.value;
        if (!val) return;
        els.messageInput.value = val;
        els.scenarioSelect.value = "";
        els.messageInput.focus();
    });

    els.messageInput.addEventListener("input", () => {
        els.messageInput.style.height = "auto";
        els.messageInput.style.height = Math.min(els.messageInput.scrollHeight, 150) + "px";
    });

    els.messageInput.addEventListener("keydown", e => {
        if (e.key === "Enter" && !e.shiftKey && !e.isComposing) {
            e.preventDefault();
            sendChatMessage(els.messageInput.value);
        }
    });

    els.chatForm.addEventListener("submit", e => {
        e.preventDefault();
        sendChatMessage(els.messageInput.value);
    });

    els.traceHistorySelect.addEventListener("change", () => {
        state.activeTraceId = els.traceHistorySelect.value;
        renderTracePanel();
        renderContextPanel();
        renderMemoryPanel();
    });

    els.compressNowBtn.addEventListener("click", async () => {
        if (!state.sessionId) return;
        try {
            const updated = await agentApi.compressSession(state.userId, state.sessionId);
            state.detail = updated;
            renderContextPanel();
            showToast("已完成上下文滚动压缩");
        } catch (err) {
            showToast(err.message, true);
        }
    });

    els.newSessionBtn.addEventListener("click", () => {
        els.newSessionTitleInput.value = "";
        els.newSessionIdInput.value = "";
        els.createSessionDialog.showModal();
    });

    els.createSessionForm.addEventListener("submit", async e => {
        e.preventDefault();
        const title = els.newSessionTitleInput.value.trim();
        const sessionId = els.newSessionIdInput.value.trim() || null;
        if (!title) return;
        try {
            const created = await agentApi.createSession(state.userId, sessionId, title);
            els.createSessionDialog.close();
            await switchUser(state.userId, created.sessionId);
            showToast(`已创建窗口「${created.title}」`);
        } catch (err) {
            showToast(err.message, true);
        }
    });

    els.renameSessionForm.addEventListener("submit", async e => {
        e.preventDefault();
        const title = els.renameTitleInput.value.trim();
        if (!title || !state.pendingRenameSessionId) return;
        try {
            await agentApi.renameSession(state.userId, state.pendingRenameSessionId, title);
            els.renameSessionDialog.close();
            await switchUser(state.userId, state.sessionId);
            showToast("窗口标题已更新");
        } catch (err) {
            showToast(err.message, true);
        }
    });

    els.deleteSessionForm.addEventListener("submit", async e => {
        e.preventDefault();
        if (!state.pendingDeleteSessionId) return;
        const deletingId = state.pendingDeleteSessionId;
        try {
            await agentApi.deleteSession(state.userId, deletingId);
            els.deleteSessionDialog.close();
            await switchUser(state.userId, deletingId === state.sessionId ? null : state.sessionId);
            showToast("窗口已删除");
        } catch (err) {
            showToast(err.message, true);
        }
    });

    els.openSettingsBtn.addEventListener("click", async () => {
        try {
            const cfg = await agentApi.getConfig();
            state.config = cfg;
            els.providerSelect.value = cfg.provider || "auto";
            els.baseUrlInput.value = cfg.baseUrl || "";
            els.modelInput.value = cfg.model || "";
            els.apiKeyInput.value = "";
            els.apiKeyInput.placeholder = cfg.apiKeyConfigured ? "已配置 Key（留空保持不变）" : "未配置 Key（可选填写）";
            els.clearApiKeyCheckbox.checked = false;
            els.maxIterationsInput.value = cfg.maxIterations || 8;
            els.maxRecentTurnsInput.value = cfg.maxRecentTurns || 6;
            els.settingsDialog.showModal();
        } catch (err) {
            showToast(err.message, true);
        }
    });

    document.querySelectorAll('input[name="colorScheme"]').forEach(radio => {
        radio.addEventListener("change", () => {
            const val = radio.value;
            try {
                if (val === "light dark") localStorage.removeItem("color-scheme");
                else localStorage.setItem("color-scheme", val);
            } catch (e) {
                // Ignore
            }
            applyColorScheme(val);
        });
    });

    els.settingsForm.addEventListener("submit", async e => {
        e.preventDefault();
        try {
            const updated = await agentApi.updateRuntimeConfig({
                provider: els.providerSelect.value,
                baseUrl: els.baseUrlInput.value.trim(),
                model: els.modelInput.value.trim(),
                apiKey: els.apiKeyInput.value.trim() || null,
                clearApiKey: els.clearApiKeyCheckbox.checked,
                maxIterations: Number(els.maxIterationsInput.value),
                maxRecentTurns: Number(els.maxRecentTurnsInput.value)
            });
            state.config = updated;
            els.runtimeStatusText.textContent = `${updated.activeMode} · ${updated.registeredToolCount} 个工具就绪`;
            els.settingsDialog.close();
            showToast("运行时设置已更新");
        } catch (err) {
            showToast(err.message, true);
        }
    });

    els.openSessionsDrawerBtn.addEventListener("click", () => openDrawer(els.sessionsPane));
    els.openInspectorDrawerBtn.addEventListener("click", () => openDrawer(els.inspectorPane));
    els.drawerBackdrop.addEventListener("click", closeDrawers);
    document.addEventListener("keydown", e => {
        if (e.key === "Escape") closeDrawers();
    });
}

async function bootstrap() {
    initThemeSync();
    initDialogs();
    initTabs();
    bindEvents();

    try {
        await refreshStatusAndConfig();
        await switchUser("userA", "window-1");
    } catch (err) {
        els.runtimeStatusText.textContent = "后端连接异常";
        showToast("初始化失败: " + err.message, true);
    }
}

bootstrap();
