package com.miniagent.agent.core.context;

import com.miniagent.agent.core.config.AgentProperties;
import com.miniagent.agent.core.llm.LlmMessage;
import com.miniagent.agent.core.memory.MemoryEntry;
import com.miniagent.agent.core.memory.MemoryRecallResult;
import com.miniagent.agent.core.session.AgentSession;
import com.miniagent.agent.core.session.ConversationTurn;
import com.miniagent.agent.core.session.ToolExecutionDigest;
import com.miniagent.agent.core.tool.ToolDefinition;
import com.miniagent.agent.core.trace.ContextStats;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Assembles the LLM message sequence with clean separation between:
 * 1) Static system prompt (KV-cache friendly)
 * 2) Dynamic compressed summary + pre-turn recalled memories
 * 3) Recent uncompressed conversation turns (with compact tool digests, no stale thoughts)
 * 4) Current user input
 * 5) Current-turn working scratchpad (assistant tool_calls & tool results)
 */
@Component
public class ContextManager {

    private final AgentProperties properties;

    public ContextManager(AgentProperties properties) {
        this.properties = properties;
    }

    public ContextAssemblyResult buildContext(AgentSession session,
                                              String currentUserInput,
                                              MemoryRecallResult recalledMemory,
                                              List<LlmMessage> scratchpad,
                                              List<ToolDefinition> tools,
                                              boolean compressionTriggered) {
        List<LlmMessage> fixedHead = new ArrayList<>();
        fixedHead.add(LlmMessage.system(buildStaticSystemPrompt(tools)));

        boolean hasSummary = session.getCompressedSummary() != null && !session.getCompressedSummary().isBlank();
        boolean hasMemory = recalledMemory != null && recalledMemory.getFormattedBlock() != null
                && !recalledMemory.getFormattedBlock().isBlank();

        if (hasSummary || hasMemory) {
            fixedHead.add(LlmMessage.system(buildDynamicContextBlock(
                    hasSummary ? session.getCompressedSummary() : null,
                    hasMemory ? recalledMemory.getFormattedBlock() : null
            )));
        }

        List<LlmMessage> fixedTail = new ArrayList<>();
        fixedTail.add(LlmMessage.user(currentUserInput));
        if (scratchpad != null && !scratchpad.isEmpty()) {
            fixedTail.addAll(scratchpad);
        }

        // Gather uncompressed history turns
        List<ConversationTurn> allTurns = session.getTurns() != null ? session.getTurns() : List.of();
        int fromIdx = Math.max(0, Math.min(session.getCompressedUpToTurnIndex(), allTurns.size()));
        List<ConversationTurn> candidateTurns = allTurns.subList(fromIdx, allTurns.size());

        // Enforce character budget by trimming oldest candidate turns if necessary
        int budget = Math.max(1000, properties.getContext().getMaxContextChars());
        int baseChars = TokenEstimator.estimateChars(fixedHead) + TokenEstimator.estimateChars(fixedTail);
        List<LlmMessage> historyMessages = new ArrayList<>();
        int includedTurns = 0;

        List<List<LlmMessage>> turnMessagePairs = new ArrayList<>(candidateTurns.size());
        for (ConversationTurn turn : candidateTurns) {
            turnMessagePairs.add(toHistoryPair(turn));
        }

        // Include from newest backward within remaining char budget, then preserve chronological order
        int remainingBudget = Math.max(0, budget - baseChars);
        int startOffset = turnMessagePairs.size();
        int accumulated = 0;
        for (int i = turnMessagePairs.size() - 1; i >= 0; i--) {
            int pairChars = TokenEstimator.estimateChars(turnMessagePairs.get(i));
            if (accumulated + pairChars <= remainingBudget) {
                accumulated += pairChars;
                startOffset = i;
            } else {
                break;
            }
        }
        for (int i = startOffset; i < turnMessagePairs.size(); i++) {
            historyMessages.addAll(turnMessagePairs.get(i));
            includedTurns++;
        }

        List<LlmMessage> finalMessages = new ArrayList<>(fixedHead.size() + historyMessages.size() + fixedTail.size());
        finalMessages.addAll(fixedHead);
        finalMessages.addAll(historyMessages);
        finalMessages.addAll(fixedTail);

        List<String> memoryKeys = (recalledMemory != null && recalledMemory.getRecalledEntries() != null)
                ? recalledMemory.getRecalledEntries().stream().map(MemoryEntry::getKey).collect(Collectors.toList())
                : List.of();

        ContextStats stats = ContextStats.builder()
                .historyTurnsIncluded(includedTurns)
                .totalSessionTurns(allTurns.size())
                .compressedSummaryUsed(hasSummary)
                .compressionTriggered(compressionTriggered)
                .recalledMemoryCount(memoryKeys.size())
                .recalledMemoryKeys(memoryKeys)
                .estimatedPromptChars(TokenEstimator.estimateChars(finalMessages))
                .estimatedPromptTokens(TokenEstimator.estimateTokens(finalMessages))
                .build();

        return ContextAssemblyResult.builder()
                .messages(finalMessages)
                .stats(stats)
                .build();
    }

    private String buildStaticSystemPrompt(List<ToolDefinition> tools) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是一个自主决策、严谨可靠的 AI Agent 助手。\n")
                .append("工作原则：\n")
                .append("1. 当已有上下文/记忆足以直接回答时，直接回复最终答案；\n")
                .append("2. 当需要实时计算、查询天气、检索知识、阅读文档或操作当前会话待办时，优先调用合适的工具；\n")
                .append("3. 严禁编造未实际执行过的工具结果，严格遵守每个工具的参数 Schema；\n")
                .append("4. 每个会话窗口的待办和记忆相互独立，只基于当前会话信息作答。\n");
        if (tools != null && !tools.isEmpty()) {
            sb.append("\n当前可用工具清单（若模型不支持原生 tool_calls，可使用 JSON {\"thought\":\"...\",\"action\":\"tool_name\",\"action_input\":{...}}）：\n");
            for (ToolDefinition def : tools) {
                sb.append(def.toPromptSignature()).append("\n");
            }
        }
        return sb.toString().trim();
    }

    private String buildDynamicContextBlock(String summary, String memoryBlock) {
        StringBuilder sb = new StringBuilder();
        if (summary != null) {
            sb.append("[历史对话摘要]\n").append(summary.trim());
        }
        if (memoryBlock != null) {
            if (sb.length() > 0) {
                sb.append("\n\n");
            }
            sb.append("[召回的会话记忆]\n").append(memoryBlock.trim());
        }
        return sb.toString();
    }

    private List<LlmMessage> toHistoryPair(ConversationTurn turn) {
        List<LlmMessage> pair = new ArrayList<>(2);
        pair.add(LlmMessage.user(turn.getUserInput()));
        StringBuilder answer = new StringBuilder();
        if (turn.getToolDigests() != null && !turn.getToolDigests().isEmpty()) {
            answer.append("[工具调用摘要: ");
            for (int i = 0; i < turn.getToolDigests().size(); i++) {
                ToolExecutionDigest d = turn.getToolDigests().get(i);
                if (i > 0) {
                    answer.append(" | ");
                }
                answer.append(d.getToolName()).append("->").append(d.getResultSummary());
            }
            answer.append("]\n");
        }
        answer.append(turn.getAssistantAnswer() != null ? turn.getAssistantAnswer() : "");
        pair.add(LlmMessage.assistant(answer.toString().trim()));
        return pair;
    }
}
