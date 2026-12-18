package com.miniagent.agent.core.runtime;

import com.miniagent.agent.api.exception.AgentException;
import com.miniagent.agent.api.model.enums.AgentStatusEnum;
import com.miniagent.agent.api.model.enums.TerminationReason;
import com.miniagent.agent.api.model.vo.AgentChatResponse;
import com.miniagent.agent.core.config.AgentProperties;
import com.miniagent.agent.core.context.ContextAssemblyResult;
import com.miniagent.agent.core.context.ContextCompressor;
import com.miniagent.agent.core.context.ContextManager;
import com.miniagent.agent.core.llm.LlmClient;
import com.miniagent.agent.core.llm.LlmClientRouter;
import com.miniagent.agent.core.llm.LlmMessage;
import com.miniagent.agent.core.llm.LlmRequest;
import com.miniagent.agent.core.llm.LlmResponse;
import com.miniagent.agent.core.llm.ToolCallRequest;
import com.miniagent.agent.core.mdc.MdcUtil;
import com.miniagent.agent.core.memory.MemoryManager;
import com.miniagent.agent.core.memory.MemoryRecallResult;
import com.miniagent.agent.core.parser.LlmOutputParser;
import com.miniagent.agent.core.parser.ParsedLlmDecision;
import com.miniagent.agent.core.session.AgentSession;
import com.miniagent.agent.core.session.ConversationTurn;
import com.miniagent.agent.core.session.SessionStore;
import com.miniagent.agent.core.session.ToolExecutionDigest;
import com.miniagent.agent.core.tool.ToolDefinition;
import com.miniagent.agent.core.tool.ToolExecutionContext;
import com.miniagent.agent.core.tool.ToolRegistry;
import com.miniagent.agent.core.tool.ToolResult;
import com.miniagent.agent.core.trace.AgentTrace;
import com.miniagent.agent.core.trace.ContextStats;
import com.miniagent.agent.core.trace.TraceStep;
import com.miniagent.agent.core.trace.TraceStore;
import com.miniagent.agent.core.util.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;

/**
 * From-scratch Core Agent Runtime implementing the 4-step Agent Loop:
 * Step 1: Receive user input, lock isolated session, compress history if needed, recall session memory.
 * Step 2: Assemble context, invoke LLM, parse thought / tool_calls / final_answer.
 * Step 3: Validate & execute tools via ToolRegistry, collect observations & trace steps.
 * Step 4: Decide whether to continue loop (with max-iterations & repeated-failure guards) or return final answer.
 */
@Slf4j
@Component
public class AgentRuntime {

    private final AgentProperties properties;
    private final SessionStore sessionStore;
    private final ToolRegistry toolRegistry;
    private final LlmClientRouter llmClientRouter;
    private final LlmOutputParser outputParser;
    private final ContextManager contextManager;
    private final ContextCompressor contextCompressor;
    private final MemoryManager memoryManager;
    private final TraceStore traceStore;

    @Autowired
    public AgentRuntime(AgentProperties properties,
                        SessionStore sessionStore,
                        ToolRegistry toolRegistry,
                        LlmClientRouter llmClientRouter,
                        LlmOutputParser outputParser,
                        ContextManager contextManager,
                        ContextCompressor contextCompressor,
                        MemoryManager memoryManager,
                        TraceStore traceStore) {
        this.properties = properties;
        this.sessionStore = sessionStore;
        this.toolRegistry = toolRegistry;
        this.llmClientRouter = llmClientRouter;
        this.outputParser = outputParser;
        this.contextManager = contextManager;
        this.contextCompressor = contextCompressor;
        this.memoryManager = memoryManager;
        this.traceStore = traceStore;
    }

    /**
     * Convenience constructor for pure unit tests with a direct LlmClient double.
     */
    public AgentRuntime(AgentProperties properties,
                        SessionStore sessionStore,
                        ToolRegistry toolRegistry,
                        LlmClient directLlmClient,
                        LlmOutputParser outputParser,
                        ContextManager contextManager,
                        ContextCompressor contextCompressor,
                        MemoryManager memoryManager,
                        TraceStore traceStore) {
        this(
                properties,
                sessionStore,
                toolRegistry,
                new LlmClientRouter(properties, null, null) {
                    @Override
                    public LlmClient activeClient() {
                        return directLlmClient;
                    }
                },
                outputParser,
                contextManager,
                contextCompressor,
                memoryManager,
                traceStore
        );
    }

    public AgentChatResponse runTurn(String userId, String sessionId, String userInput) {
        if (userId == null || userId.isBlank()) {
            throw new AgentException(AgentStatusEnum.ILLEGAL_ARGUMENTS, "userId 不能为空");
        }
        if (sessionId == null || sessionId.isBlank()) {
            throw new AgentException(AgentStatusEnum.ILLEGAL_ARGUMENTS, "sessionId 不能为空");
        }
        if (userInput == null || userInput.isBlank()) {
            throw new AgentException(AgentStatusEnum.ILLEGAL_ARGUMENTS, "message 不能为空");
        }

        String normalizedUserId = userId.trim();
        String normalizedSessionId = sessionId.trim();
        String normalizedInput = userInput.trim();
        String traceId = MdcUtil.initTurnContext(normalizedUserId, normalizedSessionId);

        long startMs = System.currentTimeMillis();
        AgentTrace trace = AgentTrace.builder()
                .traceId(traceId)
                .userId(normalizedUserId)
                .sessionId(normalizedSessionId)
                .userInput(normalizedInput)
                .startTimeMs(startMs)
                .build();

        ReentrantLock sessionLock = sessionStore.lockFor(normalizedUserId, normalizedSessionId);
        sessionLock.lock();
        try {
            // Ownership check: prevent cross-user hijacking if sessionId already belongs to someone else
            if (sessionStore.find(normalizedUserId, normalizedSessionId).isEmpty()
                    && sessionStore.existsForAnyUser(normalizedSessionId)) {
                throw new AgentException(AgentStatusEnum.SESSION_ACCESS_DENIED, normalizedSessionId);
            }

            // Step 1: Load/create isolated session, run pre-turn compression & memory recall
            AgentSession session = sessionStore.createOrGet(normalizedUserId, normalizedSessionId, null);
            LlmClient activeLlm = llmClientRouter.activeClient();
            boolean preCompressed = contextCompressor.compressIfNeeded(session, activeLlm);
            MemoryRecallResult recalledMemory = memoryManager.recallForTurn(session, normalizedInput);

            List<ToolDefinition> availableTools = toolRegistry.listDefinitions();
            List<LlmMessage> scratchpad = new ArrayList<>();
            List<ToolExecutionDigest> turnDigests = new ArrayList<>();

            int maxIterations = Math.max(1, properties.getLoop().getMaxIterations());
            int maxParseRetries = Math.max(0, properties.getLoop().getMaxParseRetries());
            int maxConsecutiveToolErrors = Math.max(1, properties.getLoop().getMaxConsecutiveToolErrors());

            int parseRetries = 0;
            int consecutiveSameFailure = 0;
            String lastFailureSignature = null;
            String lastFailureMsg = null;

            String finalAnswer = null;
            TerminationReason terminationReason = TerminationReason.FINAL_ANSWER;
            ContextStats latestContextStats = null;
            int stepsUsed = 0;

            for (int step = 1; step <= maxIterations; step++) {
                stepsUsed = step;

                // Step 2: Build context, call LLM, parse decision
                ContextAssemblyResult assembly = contextManager.buildContext(
                        session, normalizedInput, recalledMemory, scratchpad, availableTools, preCompressed);
                if (latestContextStats == null) {
                    latestContextStats = assembly.getStats();
                }

                long llmStart = System.currentTimeMillis();
                LlmResponse llmResponse;
                try {
                    llmResponse = activeLlm.chat(LlmRequest.builder()
                            .messages(assembly.getMessages())
                            .tools(availableTools)
                            .temperature(properties.getLlm().getTemperature())
                            .maxTokens(properties.getLlm().getMaxTokens())
                            .build());
                    trace.setLlmCallCount(trace.getLlmCallCount() + 1);
                } catch (AgentException ae) {
                    trace.setTerminationReason(TerminationReason.LLM_ERROR);
                    trace.setErrorMessage(ae.getMessage());
                    finalizeTraceTimestamps(trace);
                    traceStore.save(trace);
                    throw ae;
                } catch (Exception ex) {
                    trace.setTerminationReason(TerminationReason.LLM_ERROR);
                    trace.setErrorMessage(ex.getMessage());
                    finalizeTraceTimestamps(trace);
                    traceStore.save(trace);
                    throw new AgentException(AgentStatusEnum.LLM_CALL_ERROR, ex, ex.getMessage());
                }
                long llmDuration = System.currentTimeMillis() - llmStart;

                ParsedLlmDecision decision = outputParser.parse(llmResponse);
                log.debug("Step {} parsed decision={} thought={}", step, decision.getDecisionType(), decision.getThought());

                if (decision.getDecisionType() == ParsedLlmDecision.DecisionType.PARSE_ERROR) {
                    parseRetries++;
                    trace.addStep(TraceStep.builder()
                            .stepIndex(step)
                            .phase("PARSE_RECOVERY")
                            .thought(decision.getThought())
                            .decisionType(decision.getDecisionType().name())
                            .errorMessage(decision.getParseError())
                            .durationMs(llmDuration)
                            .timestampMs(System.currentTimeMillis())
                            .build());

                    if (parseRetries <= maxParseRetries) {
                        scratchpad.add(LlmMessage.assistant(llmResponse != null && llmResponse.getRawContent() != null
                                ? llmResponse.getRawContent() : ""));
                        scratchpad.add(LlmMessage.user(
                                "你的上一条输出格式无法解析（原因：" + decision.getParseError()
                                        + "）。请严格使用工具调用或直接输出清晰文本回答。"));
                        continue;
                    }
                    terminationReason = TerminationReason.PARSE_RETRY_EXHAUSTED;
                    finalAnswer = "抱歉，模型输出解析连续失败（" + decision.getParseError() + "），请稍后重试。";
                    break;
                }

                if (decision.getDecisionType() == ParsedLlmDecision.DecisionType.FINAL_ANSWER) {
                    trace.addStep(TraceStep.builder()
                            .stepIndex(step)
                            .phase("LLM_DECISION")
                            .thought(decision.getThought())
                            .decisionType(decision.getDecisionType().name())
                            .durationMs(llmDuration)
                            .timestampMs(System.currentTimeMillis())
                            .build());
                    finalAnswer = decision.getFinalAnswer();
                    terminationReason = TerminationReason.FINAL_ANSWER;
                    break;
                }

                // Step 3: Execute requested tool calls
                List<ToolCallRequest> toolCalls = decision.getToolCalls();
                trace.addStep(TraceStep.builder()
                        .stepIndex(step)
                        .phase("LLM_DECISION")
                        .thought(decision.getThought())
                        .decisionType(decision.getDecisionType().name())
                        .toolName(toolCalls.size() == 1 ? toolCalls.get(0).getName() : "batch:" + toolCalls.size())
                        .durationMs(llmDuration)
                        .timestampMs(System.currentTimeMillis())
                        .build());

                scratchpad.add(LlmMessage.assistantToolCalls(decision.getThought(), toolCalls));

                ToolExecutionContext toolCtx = ToolExecutionContext.builder()
                        .userId(normalizedUserId)
                        .sessionId(normalizedSessionId)
                        .traceId(traceId)
                        .stepIndex(step)
                        .build();

                for (ToolCallRequest call : toolCalls) {
                    ToolResult toolResult = toolRegistry.validateAndExecute(call.getName(), call.getArguments(), toolCtx);
                    trace.setToolCallCount(trace.getToolCallCount() + 1);

                    String clippedOutput = clipToolOutput(toolResult.getOutput());
                    scratchpad.add(LlmMessage.toolResult(call.getId(), call.getName(), clippedOutput));

                    trace.addStep(TraceStep.builder()
                            .stepIndex(step)
                            .phase("TOOL_EXECUTION")
                            .toolCallId(call.getId())
                            .toolName(call.getName())
                            .toolArguments(call.getArguments())
                            .toolResult(clippedOutput)
                            .toolSuccess(toolResult.isSuccess())
                            .errorMessage(toolResult.getErrorMessage())
                            .durationMs(toolResult.getDurationMs())
                            .timestampMs(System.currentTimeMillis())
                            .build());

                    turnDigests.add(ToolExecutionDigest.builder()
                            .toolName(call.getName())
                            .argumentsSummary(JsonUtil.toStr(call.getArguments()))
                            .resultSummary(toolResult.getSummary() != null ? toolResult.getSummary() : clippedOutput)
                            .success(toolResult.isSuccess())
                            .build());

                    if (!toolResult.isSuccess()) {
                        String sig = call.getName() + ":" + JsonUtil.toStr(call.getArguments());
                        if (Objects.equals(sig, lastFailureSignature)) {
                            consecutiveSameFailure++;
                        } else {
                            lastFailureSignature = sig;
                            consecutiveSameFailure = 1;
                        }
                        lastFailureMsg = toolResult.getErrorMessage();
                    } else {
                        lastFailureSignature = null;
                        consecutiveSameFailure = 0;
                    }
                }

                // Step 4: Evaluate termination guards or continue loop
                if (consecutiveSameFailure >= maxConsecutiveToolErrors) {
                    terminationReason = TerminationReason.REPEATED_TOOL_FAILURE;
                    finalAnswer = "工具重复执行失败达到保护阈值，已安全终止本次任务：" + lastFailureMsg;
                    trace.addStep(TraceStep.builder()
                            .stepIndex(step)
                            .phase("LOOP_GUARD")
                            .errorMessage(finalAnswer)
                            .timestampMs(System.currentTimeMillis())
                            .build());
                    break;
                }

                if (step == maxIterations) {
                    terminationReason = TerminationReason.MAX_ITERATIONS_REACHED;
                    finalAnswer = synthesizeOnMaxIterations(
                            session, normalizedInput, recalledMemory, scratchpad, preCompressed, activeLlm, trace, turnDigests);
                    trace.addStep(TraceStep.builder()
                            .stepIndex(step)
                            .phase("LOOP_GUARD")
                            .errorMessage("达到最大循环轮次 maxIterations=" + maxIterations + "，已收敛输出。")
                            .timestampMs(System.currentTimeMillis())
                            .build());
                    break;
                }
            }

            if (finalAnswer == null) {
                finalAnswer = "本次任务已结束，但未生成明确回复。";
            }

            // Persist completed turn into session & update post-turn memory
            int nextTurnIdx = session.getTurns().size() + 1;
            ConversationTurn completedTurn = ConversationTurn.builder()
                    .turnIndex(nextTurnIdx)
                    .userInput(normalizedInput)
                    .toolDigests(turnDigests)
                    .assistantAnswer(finalAnswer)
                    .traceId(traceId)
                    .timestampMs(System.currentTimeMillis())
                    .build();
            session.getTurns().add(completedTurn);
            session.getTraceIds().add(traceId);
            session.setUpdatedAt(System.currentTimeMillis());

            if (nextTurnIdx == 1 && session.getTitle() != null && session.getTitle().startsWith("新对话窗口")) {
                session.setTitle(normalizedInput.length() > 20 ? normalizedInput.substring(0, 20) + "..." : normalizedInput);
            }

            memoryManager.extractAndStorePostTurn(session, completedTurn);
            boolean postCompressed = contextCompressor.compressIfNeeded(session, activeLlm);
            if (latestContextStats != null && postCompressed) {
                latestContextStats.setCompressionTriggered(true);
            }
            sessionStore.save(session);

            trace.setFinalAnswer(finalAnswer);
            trace.setTerminationReason(terminationReason);
            trace.setContextStats(latestContextStats);
            finalizeTraceTimestamps(trace);
            traceStore.save(trace);

            return AgentChatResponse.builder()
                    .sessionId(normalizedSessionId)
                    .userId(normalizedUserId)
                    .traceId(traceId)
                    .answer(finalAnswer)
                    .terminationReason(terminationReason)
                    .stepsUsed(stepsUsed)
                    .toolCallCount(trace.getToolCallCount())
                    .contextStats(latestContextStats)
                    .trace(trace)
                    .build();
        } finally {
            sessionLock.unlock();
            MdcUtil.clear();
        }
    }

    private String synthesizeOnMaxIterations(AgentSession session,
                                             String userInput,
                                             MemoryRecallResult recalledMemory,
                                             List<LlmMessage> scratchpad,
                                             boolean preCompressed,
                                             LlmClient activeLlm,
                                             AgentTrace trace,
                                             List<ToolExecutionDigest> digests) {
        try {
            List<LlmMessage> wrapUpScratchpad = new ArrayList<>(scratchpad);
            wrapUpScratchpad.add(LlmMessage.user("已达到最大推理步数限制，请不要再调用工具，直接基于已有观察结果给出最终回复。"));
            ContextAssemblyResult finalCtx = contextManager.buildContext(
                    session, userInput, recalledMemory, wrapUpScratchpad, Collections.emptyList(), preCompressed);
            LlmResponse resp = activeLlm.chat(LlmRequest.builder()
                    .messages(finalCtx.getMessages())
                    .tools(Collections.emptyList())
                    .temperature(properties.getLlm().getTemperature())
                    .maxTokens(properties.getLlm().getMaxTokens())
                    .build());
            trace.setLlmCallCount(trace.getLlmCallCount() + 1);
            ParsedLlmDecision parsed = outputParser.parse(resp);
            if (parsed.getDecisionType() == ParsedLlmDecision.DecisionType.FINAL_ANSWER
                    && parsed.getFinalAnswer() != null && !parsed.getFinalAnswer().isBlank()) {
                return parsed.getFinalAnswer();
            }
        } catch (Exception e) {
            log.warn("Wrap-up synthesis after maxIterations failed: {}", e.getMessage());
        }

        if (digests.isEmpty()) {
            return "已达到最大循环轮次限制（" + properties.getLoop().getMaxIterations() + "），任务提前结束。";
        }
        StringBuilder sb = new StringBuilder("已达到最大循环轮次限制，当前已完成以下工具调用：\n");
        for (ToolExecutionDigest d : digests) {
            sb.append("- ").append(d.getToolName()).append(": ").append(d.getResultSummary()).append("\n");
        }
        return sb.toString().trim();
    }

    private String clipToolOutput(String output) {
        if (output == null) {
            return "";
        }
        int max = Math.max(200, properties.getLoop().getMaxToolOutputChars());
        if (output.length() <= max) {
            return output;
        }
        return output.substring(0, max) + "\n...[工具输出已截断，原始长度=" + output.length() + "]";
    }

    private static void finalizeTraceTimestamps(AgentTrace trace) {
        long end = System.currentTimeMillis();
        trace.setEndTimeMs(end);
        trace.setTotalDurationMs(Math.max(0L, end - trace.getStartTimeMs()));
    }
}
