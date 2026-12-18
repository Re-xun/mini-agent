export type TerminationReason =
  | "FINAL_ANSWER"
  | "MAX_ITERATIONS_REACHED"
  | "REPEATED_TOOL_FAILURE"
  | "PARSE_RETRY_EXHAUSTED"
  | "LLM_ERROR";

export type MemoryType =
  | "WORKING_FACT"
  | "USER_PREFERENCE"
  | "TOOL_STATE"
  | "EPISODIC_SUMMARY";

export interface ResStatus {
  code: number;
  msg: string;
}

export interface ResVo<T> {
  status: ResStatus;
  result: T;
}

export interface HealthInfo {
  status: string;
  llmMode: string;
  registeredToolCount: number;
}

export interface RuntimeConfigVo {
  provider: string;
  activeMode: string;
  baseUrl: string;
  model: string;
  apiKeyConfigured: boolean;
  maxIterations: number;
  maxRecentTurns: number;
  maxContextChars: number;
  compressionMode: string;
  registeredToolCount: number;
}

export interface RuntimeConfigUpdateRequest {
  provider: string;
  baseUrl: string;
  model: string;
  apiKey: string | null;
  clearApiKey: boolean;
  maxIterations: number;
  maxRecentTurns: number;
}

export interface ParameterProperty {
  type: string;
  description?: string;
  enumValues?: string[];
  defaultValue?: string;
}

export interface ToolParameterSchema {
  type: string;
  properties: Record<string, ParameterProperty>;
  required?: string[];
}

export interface ToolDefinitionVo {
  name: string;
  description: string;
  parametersSchema: ToolParameterSchema;
}

export interface SessionSummaryVo {
  sessionId: string;
  userId: string;
  title: string;
  turnCount: number;
  compressedUpToTurnIndex: number;
  memoryCount: number;
  createdAt: number;
  updatedAt: number;
}

export interface ToolExecutionDigest {
  toolName: string;
  argumentsSummary: string;
  resultSummary: string;
  success: boolean;
}

export interface ConversationTurn {
  turnIndex: number;
  userInput: string;
  toolDigests: ToolExecutionDigest[];
  assistantAnswer: string;
  traceId: string;
  timestampMs: number;
}

export interface MemoryEntry {
  id: string;
  sessionId: string;
  type: MemoryType;
  key: string;
  content: string;
  keywords: string[];
  importance: number;
  createdAt: number;
  lastAccessedAt: number;
  accessCount: number;
}

export interface TodoItem {
  id: string;
  userId: string;
  sessionId: string;
  title: string;
  priority: string;
  completed: boolean;
  createdAt: number;
  updatedAt: number;
}

export interface SessionDetailVo {
  sessionId: string;
  userId: string;
  title: string;
  turnCount: number;
  compressedUpToTurnIndex: number;
  compressedSummary: string | null;
  turns: ConversationTurn[];
  memories: MemoryEntry[];
  todos: TodoItem[];
  createdAt: number;
  updatedAt: number;
}

export interface ContextStats {
  historyTurnsIncluded: number;
  totalSessionTurns: number;
  compressedSummaryUsed: boolean;
  compressionTriggered: boolean;
  recalledMemoryCount: number;
  recalledMemoryKeys: string[] | null;
  estimatedPromptChars: number;
  estimatedPromptTokens: number;
}

export interface TraceStep {
  stepIndex: number;
  phase: string;
  thought: string | null;
  decisionType: string | null;
  toolCallId: string | null;
  toolName: string | null;
  toolArguments: Record<string, unknown> | null;
  toolResult: string | null;
  toolSuccess: boolean | null;
  errorMessage: string | null;
  durationMs: number;
  timestampMs: number;
}

export interface AgentTrace {
  traceId: string;
  userId: string;
  sessionId: string;
  userInput: string;
  finalAnswer: string;
  terminationReason: TerminationReason;
  errorMessage: string | null;
  startTimeMs: number;
  endTimeMs: number;
  totalDurationMs: number;
  llmCallCount: number;
  toolCallCount: number;
  contextStats: ContextStats | null;
  steps: TraceStep[];
}

export interface AgentChatResponse {
  sessionId: string;
  userId: string;
  traceId: string;
  answer: string;
  terminationReason: TerminationReason;
  stepsUsed: number;
  toolCallCount: number;
  contextStats: ContextStats | null;
  trace: AgentTrace | null;
}

export type InspectorTabId = "trace" | "context" | "memory" | "todos" | "tools";

export type ColorSchemePreference = "light dark" | "light" | "dark";

export interface ToastMessage {
  id: number;
  text: string;
  isError: boolean;
}
