# Shengxing Agent Runtime（从零自研 Java Agent 运行时）

一个完全从零编写、**零 Agent 框架依赖**（不依赖 LangGraph / LangChain4j / Spring AI / OpenHands / OpenClaw / PI）的 Java / Spring Boot Agent Runtime。系统采用清晰自研的 `api -> core -> service -> web` 四层架构，实现了完整的四步 Agent 循环、工具注册与 JSON Schema 校验、多格式输出解析、多窗口独立 Session 管理、Context 有效管理与滚动压缩、Memory 召回与沉淀、异常熔断与全链路 Trace。

---

## 1. 核心特性与架构规范

### 1.1 零框架自研核心
- **Core Runtime**：[AgentRuntime.java](src/main/java/com/shengxing/agent/core/runtime/AgentRuntime.java) 自主实现四步循环、`maxIterations` 保护、连续相同工具失败熔断、解析异常自愈重试。
- **Raw HTTP LLM 接入**：[OpenAiCompatibleLlmClient.java](src/main/java/com/shengxing/agent/core/llm/OpenAiCompatibleLlmClient.java) 直接基于 OkHttp 调用 `/chat/completions`（兼容 OpenAI / DeepSeek / 通义千问 / Moonshot / vLLM），**代码中绝不硬编码任何 API Key**。
- **零密钥开箱演示模式**：未设置 `LLM_API_KEY` 时，[LlmClientRouter.java](src/main/java/com/shengxing/agent/core/llm/LlmClientRouter.java) 自动切换至内置的 [MockRuleLlmClient.java](src/main/java/com/shengxing/agent/core/llm/MockRuleLlmClient.java)，支持查天气记待办、写周报记待办、纯对话追问、带工具追问与数学计算。

### 1.2 原生工程分层与基础架构设计
- **包分层**：遵循 `api` -> `core` -> `service` -> `web` 四层职责边界。
- **统一响应与异常**：采用自研的 `ResVo<T>` / `Status` / `AgentStatusEnum` + `AgentException` + [GlobalExceptionHandler.java](src/main/java/com/shengxing/agent/web/global/GlobalExceptionHandler.java) 统一异常处理体系。
- **链路追踪**：基于自研的 `MdcUtil` 工具（[MdcUtil.java](src/main/java/com/shengxing/agent/core/mdc/MdcUtil.java)），为每次对话生成 `traceId` 并注入 SLF4J MDC（`[traceId][userId][sessionId]`）。
- **门面与配置分离**：通过 [AgentFacade.java](src/main/java/com/shengxing/agent/service/AgentFacade.java) 聚合运行时能力；配置拆分 `application.yml` 与 `application-ai.yml`。

---

## 2. 快速运行方式

### 2.1 环境要求
- JDK 17+（已在 JDK 21.0.7 验证）
- Maven 3.8+
- Node.js 18+ 与 npm（可选，仅启动/构建独立 `frontend/` 前端工程时需要）

### 2.2 运行全量测试（无需任何 API Key）
```bash
mvn clean test
```

### 2.3 启动服务

**方式 A：零密钥演示模式（默认 `LLM_PROVIDER=auto` 且无 Key 时自动使用 Mock）**
```bash
mvn spring-boot:run
```

**方式 B：接入真实 OpenAI 兼容大模型（通过环境变量注入，严禁写入代码）**
```powershell
$env:LLM_PROVIDER="openai"
$env:LLM_BASE_URL="https://api.deepseek.com/v1"
$env:LLM_MODEL="deepseek-chat"
$env:LLM_API_KEY="your-real-api-key"
mvn spring-boot:run
```

启动后访问内置 Web 工作台：`http://localhost:8088/`

Web 工作台支持：
- **多用户与多窗口隔离管理**：左侧栏一键切换 `userA` / `userB`、新建/重命名/删除独立会话窗口；
- **对话交互与示例预设**：中间对话区支持 `Enter` 发送、内置多步工具链/追问场景预设与每轮 Trace 快捷跳转；
- **五合一运行时检查器**：右侧面板提供 `Trace 链路`（支持按历史轮次切换）、`Context`（字符预算条与「立即压缩」）、`Memory`（高亮本轮召回条目）、`Todos`（可交互勾选/删除且按窗口隔离）与 `Tools`（参数 Schema 查看）；
- **主题与运行时设置**：原生 `<dialog>` 设置弹窗支持「跟随系统 / 浅色 / 深色」三态切换及内存级临时 LLM 参数热更新（绝不落盘或回显密钥）。

### 2.4 独立前端工作台（`frontend/`）
项目以 Java Agent Runtime 后端为核心，除内置于 `src/main/resources/static/` 的单 Jar 静态兜底工作台外，另在 `frontend/` 下提供轻量、前后端分离的 React + Vite + TypeScript 工作台工程（`vite.config.ts` 已将 `/api` 反向代理至 `http://localhost:8088`）。

在确保后端已启动（默认 `8088` 端口）后，运行独立前端开发服务器：
```bash
cd frontend
npm install
npm run dev
```
启动后访问 `http://localhost:5173/`。

执行 TypeScript 类型检查与 Vite 生产构建：
```bash
cd frontend
npm run build
```

### 2.5 核心 REST API 示例
- 健康检查：`GET /api/agent/health`
- 运行时配置查询/更新：`GET /api/agent/config` · `POST /api/agent/config/runtime`
- 工具列表（含 Schema）：`GET /api/agent/tools`
- 创建独立窗口：`POST /api/agent/sessions` `{"userId":"userA","sessionId":"window-1","title":"查天气记待办"}`
- 发起对话：`POST /api/agent/chat` `{"userId":"userA","sessionId":"window-1","message":"查一下北京明天天气，并帮我记一个带伞待办"}`
- 查看会话详情（含历史、压缩摘要、Memory、窗口待办）：`GET /api/agent/sessions/window-1?userId=userA`
- 手动触发压缩 / 待办状态切换：`POST /api/agent/sessions/window-1/compress?userId=userA` · `POST /api/agent/sessions/window-1/todos/T1/toggle?userId=userA`
- 查看执行 Trace：`GET /api/agent/traces/{traceId}`

---

## 3. 系统设计与核心机制

### 3.1 四步核心 Agent Loop

```mermaid
flowchart TD
    S1["Step 1: 接收用户输入 (userId, sessionId, message)<br/>加会话锁 -> 滚动压缩检查 -> Pre-Turn 记忆召回"] --> S2
    S2["Step 2: ContextManager 组装 Messages<br/>调用 LLM 并由 LlmOutputParser 解析<br/>(提取 Thought / ToolCalls / FinalAnswer)"]
    S2 -->|PARSE_ERROR 且未超重试上限| PR["注入格式纠错提示到 Scratchpad"] --> S2
    S2 -->|FINAL_ANSWER| FIN["Step 4: 结束循环"]
    S2 -->|TOOL_CALL| S3
    S3["Step 3: ToolRegistry 校验 Schema 并执行工具<br/>结果截断 + 写入 Scratchpad + 记录 TraceStep"]
    S3 --> G{"Step 4: 触发熔断或达到 maxIterations?"}
    G -->|否: 继续推理| S2
    G -->|连续相同失败达阈值| FIN
    G -->|达到 maxIterations| SYN["禁工具执行 1 次兜底汇总调用"] --> FIN
    FIN --> POST["保存 ConversationTurn -> Post-Turn 记忆提取<br/>-> Post-Turn 压缩检查 -> 持久化 Trace & 释放锁"]
```

### 3.2 工具体系与注册机制
所有工具实现 [AgentTool.java](src/main/java/com/shengxing/agent/core/tool/AgentTool.java) 并通过 [ToolRegistry.java](src/main/java/com/shengxing/agent/core/tool/ToolRegistry.java) 自动注册，执行前由 [ToolArgumentValidator.java](src/main/java/com/shengxing/agent/core/tool/ToolArgumentValidator.java) 校验必填参数、类型与枚举约束：

| 工具名称 | 功能说明 | 状态隔离/实现方式 |
| :--- | :--- | :--- |
| `calculator` | 递归下降数学表达式计算（`+ - * / % ^`、`sqrt/abs/round/min/max/pow`） | 无外部脚本引擎依赖，除零与语法安全报错 |
| `search` | Mock 知识库检索（支持中英文关键词与二元字符切片匹配） | 内置技术/办公语料，支持单测注入自定义语料 |
| `weather` | Mock 城市天气预报与穿衣/带伞建议（支持今天/明天/后天） | 覆盖常见城市，返回结构化温度/降水/建议 |
| `todo` | 会话级待办管理（`add` / `list` / `complete` / `delete`） | 由 [TodoStore.java](src/main/java/com/shengxing/agent/service/tool/TodoStore.java) 按 `userId:sessionId` 严格隔离 |
| `read_docs` | Mock 内置规范文档读取（`list` / `read`） | 含 `weekly-report-guide`、`system-architecture` 等 |

### 3.3 多格式输出解析
[LlmOutputParser.java](src/main/java/com/shengxing/agent/core/parser/LlmOutputParser.java) 按优先级提取思考过程（`thought`）、工具调用（`toolCalls`）与最终答案（`finalAnswer`）：
1. 原生 `tool_calls` + `reasoning_content`；
2. Markdown 代码块或裸 JSON（`tool_calls` / `action` + `action_input` / `final_answer`）；
3. ReAct 文本协议（`Thought:` / `Action:` / `Action Input:` / `Final Answer:`）；
4. 纯文本（自动抽取并剥离 `<thought>...</thought>` 标签）。

### 3.4 多窗口 Session 管理与并发隔离
- [InMemorySessionStore.java](src/main/java/com/shengxing/agent/core/session/InMemorySessionStore.java) 使用复合主键 `userId + ":" + sessionId` 隔离窗口 1（如「查天气记待办」）与窗口 2（如「写周报记待办」）。
- 每个窗口持有独立的 `ReentrantLock`，同一用户同时在两个窗口并发对话互不阻塞，且跨用户访问已有 `sessionId` 会触发 `SESSION_ACCESS_DENIED (200403001)`。
- 有状态工具 `todo` 与 `TraceStore` 同样使用 `(userId, sessionId)` 双键分区，确保待办、上下文、记忆、Trace 全链路隔离。

---

## 4. Context 有效管理与 Memory 召回/放置深度说明

### 4.1 哪些信息塞入 Context？如何取舍？
[ContextManager.java](src/main/java/com/shengxing/agent/core/context/ContextManager.java) 对不同生命周期的信息做了严格分层取舍：

| 信息类型 | 是否塞入 Context | 取舍原因 |
| :--- | :--- | :--- |
| **静态系统指令 + 工具 Schema** | **始终塞入（头部固定）** | 保持 Prompt 前缀高度稳定，利于大模型 API 的 **KV Cache** 命中。 |
| **历史压缩摘要** | **条件塞入** | 当对话较长触发压缩后，以简洁摘要替代大量早期原文，避免超窗。 |
| **Pre-Turn 召回的 Memory** | **按相关性 Top-K 塞入** | 即使早期原文已被压缩或滑出窗口，关键事实（天气结论、待办、偏好）仍可精准回归工作记忆。 |
| **最近 N 轮完整对话** | **完整塞入** | 保留近期指代消解语境，支撑「刚才那个温度」「再算一下」等追问。 |
| **历史轮次的工具执行摘要** | **精简摘要塞入** | 仅保留 `[工具调用摘要: tool->resultSummary]`，避免把长达上千字符的原始文档/工具 JSON 反复带入后续轮次。 |
| **历史轮次的 Agent 思考过程 (`thought`)** | **不塞入历史** | 历史中间推理易形成错误锚定且浪费 Token；`thought` 仅保存在当前轮 `Scratchpad` 和 `AgentTrace` 中供审计。 |
| **当前轮 Scratchpad（ToolCall & Observation）** | **当前轮内完整塞入** | 在当前 Turn 的 Step 2~4 循环中必须让 LLM 看到完整工具返回值以决定下一步动作。 |

### 4.2 基础 Context 压缩机制
由 [ContextCompressor.java](src/main/java/com/shengxing/agent/core/context/ContextCompressor.java) 实现滚动压缩：
- **触发条件**：未压缩轮次 `> maxRecentTurns`（默认 6）**或** 估算字符数超过 `maxContextChars * compressionTriggerRatio`（默认 `6000 * 0.8 = 4800`）。
- **压缩策略**：保留最近 `keepRecentTurnsAfterCompression`（默认 3）轮原样不动，将更早轮次折叠进 `session.compressedSummary`，并与旧摘要滚动合并；超出 `maxSummaryChars`（默认 1200）时保留最新历史片段，防止摘要自身无限膨胀。支持 `extractive`（默认，零耗时确定性摘要）与 `llm` 摘要模式（失败自动回退 `extractive`）。

### 4.3 Memory 的召回时机与放置方式（核心设计）

1. **召回时机（Pre-Turn Recall）**：
   - 在 **Step 1（收到用户输入之后、Step 2 组装 Prompt 之前）**，由 `AgentRuntime` 调用 `MemoryManager.recallForTurn(session, userInput)`。
   - **为什么不在每步 Loop 内重复召回？** 在同一轮 Turn 的工具循环中，用户意图未变，保持轮内 Prompt 前缀不变既能避免中间上下文抖动，又能保证工具循环期间系统块稳定（KV Cache 友好）。
   - **召回打分策略**：结合词项/中文二元切片（Bigram）重合度、语义 Key 直接命中加权、重要度（`importance`）、时效衰减（`lastAccessedAt`）与偏好类型加权进行排序，按 `maxRecallItems`（默认 5）和 `maxMemoryChars`（默认 1000）双重预算截断，并更新命中记忆的访问计数。

2. **沉淀时机（Post-Turn Extraction & Upsert）**：
   - 在 **当前 Turn 完成并生成最终回答后**，调用 `MemoryManager.extractAndStorePostTurn(session, completedTurn)`。
   - 从成功的工具执行摘要提取结构化状态（如 `weather:北京`、`todo:T1`、`calc:latest`、`doc:weekly-report-guide`），并识别用户显式偏好/事实（如「记住」「偏好」「以后都」），按 `(MemoryType, key)` 原位 **Upsert 去重覆盖**，避免同一实体记忆重复堆积；超出单会话上限时淘汰低重要度且最久未访问条目。

3. **在 Context 中的放置方式**：
   按照以下严格顺序拼装 `List<LlmMessage>`：
   ```text
   [0] system (Static):   角色定义 + 工作原则 + 工具清单 Schema       <-- 永远不变，命中 KV Cache
   [1] system (Dynamic):  [历史对话摘要] + [召回的会话记忆]            <-- 仅在非空时注入，集中管理动态状态
   [2..k] user/assistant: 最近未压缩的历史轮次 (含紧凑工具摘要，无旧 thought) <-- 从新到旧按剩余字符预算填充
   [k+1] user:            当前用户输入
   [k+2..] assistant/tool: 当前轮次的 Scratchpad (tool_calls & observations)
   ```
   - **为什么放在静态系统指令之后、历史对话之前？**
     1. 不破坏 `[0]` 静态系统指令的前缀稳定性；
     2. 处于模型注意力高权重的头部区域，避免在多轮长对话末尾「Lost in the Middle」被忽略；
     3. 紧随其后的最近几轮对话和当前用户输入，形成「全局背景 -> 近期对话 -> 当前问题」的自然推理流。

---

## 5. 测试用例清单

所有测试位于 [src/test/java/com/shengxing/agent](src/test/java/com/shengxing/agent)，覆盖以下核心场景：
1. [ToolRegistryAndBuiltinToolsTest.java](src/test/java/com/shengxing/agent/ToolRegistryAndBuiltinToolsTest.java)：5 个工具注册、OpenAI JSON Schema 导出、参数类型/枚举/必填校验、除零容错、`todo` 按窗口隔离。
2. [LlmOutputParserTest.java](src/test/java/com/shengxing/agent/LlmOutputParserTest.java)：原生 `tool_calls`、`reasoning_content`、代码块 JSON、ReAct 协议、`<thought>` 标签剥离、异常格式识别。
3. [AgentRuntimeLoopTest.java](src/test/java/com/shengxing/agent/AgentRuntimeLoopTest.java)：直接回复、多步工具链、ReAct 兜底循环、最大轮次限制与汇总、未知工具/参数错误/工具抛异常自愈、解析重试恢复、连续失败熔断、LLM 异常包装与 Trace 完整性。
4. [SessionAndFollowUpTest.java](src/test/java/com/shengxing/agent/SessionAndFollowUpTest.java)：用户 A 窗口 1（查天气记待办）与窗口 2（写周报记待办）完全隔离、纯对话追问、带工具追问、双窗口并发执行、跨用户越权拒绝。
5. [ContextCompressionAndMemoryTest.java](src/test/java/com/shengxing/agent/ContextCompressionAndMemoryTest.java)：工具摘要保留与过期 `thought` 剔除、滚动压缩触发与字数上限、Pre-Turn Memory 召回时机与 Prompt 放置位置、Post-Turn 提取与去重 Upsert。
6. [AgentRestApiIntegrationTest.java](src/test/java/com/shengxing/agent/AgentRestApiIntegrationTest.java)：Spring Boot + MockMvc 端到端验证 `/health`、`/tools`、`/sessions`、`/chat`、`/traces` 及统一错误响应码。

---

## 6. 更多文档
- AI Prompt 与工程问题解决记录：[docs/AI_PROMPT_AND_SOLUTIONS.md](docs/AI_PROMPT_AND_SOLUTIONS.md)
