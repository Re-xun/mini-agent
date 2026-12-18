# AI Prompt 与问题解决记录

本文档记录在开发自研 Agent Runtime（`shengxing-agent`）过程中使用的核心 AI Prompt 设计思路，以及编码、测试与联调中遇到的实际工程问题与解决方案。

---

## 一、核心 AI Prompt 设计记录

### 1. 系统 Prompt（Static System Prompt）
用于约束 Agent 的决策边界、工具调用纪律与降级协议，放置在 `ContextManager` 生成消息列表的 `messages[0]`（保持固定前缀以提升 KV Cache 命中率）：

```text
你是一个自主决策、严谨可靠的 AI Agent 助手。
工作原则：
1. 当已有上下文/记忆足以直接回答时，直接回复最终答案；
2. 当需要实时计算、查询天气、检索知识、阅读文档或操作当前会话待办时，优先调用合适的工具；
3. 严禁编造未实际执行过的工具结果，严格遵守每个工具的参数 Schema；
4. 每个会话窗口的待办和记忆相互独立，只基于当前会话信息作答。

当前可用工具清单（若模型不支持原生 tool_calls，可使用 JSON {"thought":"...","action":"tool_name","action_input":{...}}）：
- calculator: ... | parameters={...}
- ...
```

**设计要点**：
- 明确区分「直接回复」与「调用工具」的触发边界，避免简单追问时乱调工具；
- 提供 JSON 协议降级示例，使不支持原生 Function Calling 的开源/本地模型也能被 `LlmOutputParser` 稳定解析。

### 2. 上下文压缩 Prompt（LLM 摘要模式可选）
在 `ContextCompressor` 启用 `compressionMode=llm` 时使用（默认 `extractive` 模式，且 `llm` 模式异常时自动降级到 `extractive`）：

```text
请将以下历史对话压缩为简洁的中文要点摘要，保留关键实体、用户目标、工具执行结果与待办状态，总字数不超过 {maxSummaryChars} 字。
已有摘要：{previousSummary}
新增待压缩对话：{turns}
```

### 3. 解析纠错与最大步数收敛 Prompt（Runtime Self-Recovery）
- **格式纠错（Parse Recovery）**：
  > 你的上一条输出格式无法解析（原因：{parseError}）。请严格使用工具调用或直接输出清晰文本回答。
- **步数上限收敛（Max Iterations Wrap-up）**：
  > 已达到最大推理步数限制，请不要再调用工具，直接基于已有观察结果给出最终回复。

### 4. 开发辅助 Prompt（架构设计与测试构建）
在辅助生成与重构阶段使用的核心工程约束 Prompt 包括：
1. **零框架约束**：严格禁止引入 LangGraph / LangChain4j / Spring AI / OpenHands / OpenClaw / PI，所有 Loop、Parser、Registry、Memory、Compression 均以纯 Java 代码实现；
2. **参考 PaiCoding 分层**：参照 `paicoding` 的 `api/core/service/web` 分层、`ResVo`/`Status`/`StatusEnum` 响应结构、`MdcUtil` 全链路 `traceId` 以及 `OkHttp` 原生 HTTP 集成；
3. **测试隔离要求**：构造可编程 `ScriptedLlmClient` 记录每次发往大模型的完整 `LlmRequest`，以白盒断言验证 `thought` 剔除、Memory 放置顺序、滚动压缩触发与双窗口并发隔离。

---

## 二、问题解决记录

### 问题 1：JDK 21 + Spring Boot 3.4.3 下 Lombok 与 OkHttp 依赖配置问题
- **现象**：环境 JDK 为 `21.0.7`。首次执行 `mvn compile` 时，Maven 报错 `'dependencies.dependency.version' for com.squareup.okhttp3:okhttp:jar is missing`；同时 JDK 21 下若未显式声明 `maven-compiler-plugin` 的 `annotationProcessorPaths`，Lombok 注解处理器可能跳过生成 getter/builder。
- **解决**：
  1. 在 `pom.xml` 中显式声明 `<okhttp.version>4.12.0</okhttp.version>` 与 `<lombok.version>1.18.36</lombok.version>`；
  2. 在 `maven-compiler-plugin` 中配置 `<annotationProcessorPaths>` 指定 Lombok，确保 JDK 21 稳定编译；
  3. 在 `maven-surefire-plugin` 中配置 `<argLine>-Dfile.encoding=UTF-8</argLine>`，避免 Windows 中文终端下单元测试断言出现字符编码异常。

### 问题 2：历史轮次的 `thought` 与工具大文本污染后续上下文
- **现象**：如果在多轮对话中把每一轮 LLM 的中间 `thought` 和工具原始大段输出原封不动塞进历史消息，不仅 Token 膨胀极快，而且过期思考过程会诱导模型在追问时重复上一轮判断。
- **解决**：
  - 将单轮内部推理链路（`assistant tool_calls` + `tool observations` + `thought`）限制在当轮 `scratchpad` 与 `AgentTrace` 中；
  - 持久化到 `AgentSession.turns` 的 `ConversationTurn` 仅保留 `userInput`、紧凑的 `toolDigests`（1 行工具摘要）与 `assistantAnswer`，实现「轮内完整、跨轮精简」。

### 问题 3：多窗口 Session 隔离被有状态工具（Todo）旁路击穿
- **现象**：仅隔离 `AgentSession` 对话列表是不够的——如果用户 A 在窗口 1（查天气记待办）和窗口 2（写周报记待办）共用同一个全局待办存储，窗口 2 调用 `todo(list)` 会看到窗口 1 的「带伞」待办，导致状态串线。
- **解决**：
  - `AgentRuntime` 在执行工具时构造包含 `(userId, sessionId, traceId, stepIndex)` 的 `ToolExecutionContext`；
  - `TodoStore` 与 `InMemorySessionStore`、`TraceStore` 统一使用 `userId + ":" + sessionId` 复合键分区；
  - 补充了跨用户越权校验（`SESSION_ACCESS_DENIED`）及双窗口并发单元测试验证。

### 问题 4：早期对话被压缩后，追问核心实体时信息丢失
- **现象**：对话超过 `maxRecentTurns` 后，旧轮次会被压缩成短摘要，部分精确细节（如某城市温度、待办 ID、用户声明的偏好）在多轮后容易被覆盖或弱化。
- **解决**：
  - 引入独立于压缩摘要的会话级 `MemoryManager`：在 Turn 结束后自动提取工具关键状态和用户显式偏好并按语义 Key 去重 Upsert；
  - 在下一轮 Turn 开始前（Pre-Turn）基于中文 Bigram + 重要度 + 时效性打分召回 Top-K 记忆，统一放置在静态系统 Prompt 之后的动态系统上下文块中，实现「近期原文 + 滚动摘要 + 结构化记忆召回」三层互补。

### 问题 5：模型输出格式抖动或重复工具失败导致死循环
- **现象**：真实模型偶发返回非标准 JSON、调用不存在的工具、漏传必填参数或连续对同一参数报错。
- **解决**：
  - 在 `AgentRuntime` 中实现三道防线：
    1. `ToolRegistry` 捕获未注册工具、参数校验错误与运行时异常并转为结构化 `TOOL_ERROR` Observation 喂回模型自愈；
    2. `PARSE_ERROR` 触发最多 `maxParseRetries` 次纠错提示；
    3. 相同 `(toolName, arguments)` 连续失败达到 `maxConsecutiveToolErrors` 时触发 `REPEATED_TOOL_FAILURE` 熔断；达到 `maxIterations` 时禁用工具执行一次兜底总结并安全退出。

### 问题 6：API Key 泄漏风险防范
- **措施**：
  - `application-ai.yml` 仅保留占位环境变量 `${LLM_API_KEY:}`；
  - `OpenAiCompatibleLlmClient` 仅在构造 HTTP Header 时读取密钥，日志与 `AgentTrace` 中绝不打印 `Authorization` 或 `apiKey`；
  - `.gitignore` 忽略 `.env`、`.env.local` 与 `application-local.yml`，并附 `.env.example` 示例文件。
