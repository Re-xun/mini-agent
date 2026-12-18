package com.miniagent.agent.core.context;

import com.miniagent.agent.core.config.AgentProperties;
import com.miniagent.agent.core.llm.LlmClient;
import com.miniagent.agent.core.llm.LlmMessage;
import com.miniagent.agent.core.llm.LlmRequest;
import com.miniagent.agent.core.llm.LlmResponse;
import com.miniagent.agent.core.session.AgentSession;
import com.miniagent.agent.core.session.ConversationTurn;
import com.miniagent.agent.core.session.ToolExecutionDigest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Rolling context compressor that condenses older conversation turns into a bounded summary
 * while keeping the most recent turns verbatim.
 */
@Slf4j
@Component
public class ContextCompressor {

    private final AgentProperties properties;

    public ContextCompressor(AgentProperties properties) {
        this.properties = properties;
    }

    public boolean compressIfNeeded(AgentSession session, LlmClient optionalLlmClient) {
        return compress(session, optionalLlmClient, false);
    }

    public boolean forceCompress(AgentSession session, LlmClient optionalLlmClient) {
        return compress(session, optionalLlmClient, true);
    }

    private boolean compress(AgentSession session, LlmClient optionalLlmClient, boolean force) {
        if (session == null || session.getTurns() == null) {
            return false;
        }
        AgentProperties.Context conf = properties.getContext();
        int totalTurns = session.getTurns().size();
        int compressedUpTo = Math.max(0, Math.min(session.getCompressedUpToTurnIndex(), totalTurns));
        int uncompressedCount = totalTurns - compressedUpTo;
        int keepRecent = Math.max(1, conf.getKeepRecentTurnsAfterCompression());
        if (force && uncompressedCount <= keepRecent && uncompressedCount > 1) {
            keepRecent = 1;
        }

        if (uncompressedCount <= keepRecent) {
            return false;
        }

        int estimatedChars = estimateSessionHistoryChars(session, compressedUpTo);
        int triggerChars = (int) Math.floor(conf.getMaxContextChars() * conf.getCompressionTriggerRatio());

        boolean exceedsTurnThreshold = uncompressedCount > conf.getMaxRecentTurns();
        boolean exceedsCharThreshold = estimatedChars > triggerChars;
        if (!force && !exceedsTurnThreshold && !exceedsCharThreshold) {
            return false;
        }

        int cutoff = totalTurns - keepRecent;
        if (cutoff <= compressedUpTo) {
            return false;
        }

        List<ConversationTurn> turnsToCompress = session.getTurns().subList(compressedUpTo, cutoff);
        String newSummary = summarizeTurns(session.getCompressedSummary(), turnsToCompress, optionalLlmClient, conf);
        session.setCompressedSummary(newSummary);
        session.setCompressedUpToTurnIndex(cutoff);

        log.info("Compressed session {} turns [{}, {}) -> summaryChars={}, remainingRecent={}",
                session.getSessionId(), compressedUpTo, cutoff, newSummary.length(), keepRecent);
        return true;
    }

    private int estimateSessionHistoryChars(AgentSession session, int fromIndex) {
        int chars = session.getCompressedSummary() != null ? session.getCompressedSummary().length() : 0;
        List<ConversationTurn> turns = session.getTurns();
        for (int i = fromIndex; i < turns.size(); i++) {
            ConversationTurn t = turns.get(i);
            if (t.getUserInput() != null) {
                chars += t.getUserInput().length();
            }
            if (t.getAssistantAnswer() != null) {
                chars += t.getAssistantAnswer().length();
            }
            if (t.getToolDigests() != null) {
                for (ToolExecutionDigest d : t.getToolDigests()) {
                    chars += (d.getResultSummary() != null ? d.getResultSummary().length() : 0) + 24;
                }
            }
        }
        return chars;
    }

    private String summarizeTurns(String previousSummary,
                                  List<ConversationTurn> turnsToCompress,
                                  LlmClient optionalLlmClient,
                                  AgentProperties.Context conf) {
        if ("llm".equalsIgnoreCase(conf.getCompressionMode()) && optionalLlmClient != null) {
            try {
                String llmSummary = summarizeWithLlm(previousSummary, turnsToCompress, optionalLlmClient, conf.getMaxSummaryChars());
                if (llmSummary != null && !llmSummary.isBlank()) {
                    return capSummary(llmSummary, conf.getMaxSummaryChars());
                }
            } catch (Exception e) {
                log.warn("LLM compression failed, falling back to extractive compression: {}", e.getMessage());
            }
        }
        String extractive = buildExtractiveSummary(previousSummary, turnsToCompress);
        return capSummary(extractive, conf.getMaxSummaryChars());
    }

    private String summarizeWithLlm(String previousSummary,
                                    List<ConversationTurn> turns,
                                    LlmClient llmClient,
                                    int maxSummaryChars) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("请将以下历史对话压缩为简洁的中文要点摘要，保留关键实体、用户目标、工具执行结果与待办状态，")
                .append("总字数不超过 ").append(maxSummaryChars).append(" 字。\n");
        if (previousSummary != null && !previousSummary.isBlank()) {
            prompt.append("已有摘要：\n").append(previousSummary).append("\n\n");
        }
        prompt.append("新增待压缩对话：\n");
        for (ConversationTurn t : turns) {
            prompt.append(formatTurnDigestLine(t)).append("\n");
        }

        LlmResponse resp = llmClient.chat(LlmRequest.builder()
                .messages(List.of(
                        LlmMessage.system("你是对话摘要压缩助手，只输出精炼的摘要文本。"),
                        LlmMessage.user(prompt.toString())
                ))
                .tools(List.of())
                .temperature(0.1)
                .maxTokens(500)
                .build());
        return resp != null ? resp.getRawContent() : null;
    }

    private String buildExtractiveSummary(String previousSummary, List<ConversationTurn> turns) {
        StringBuilder sb = new StringBuilder();
        if (previousSummary != null && !previousSummary.isBlank()) {
            sb.append(previousSummary.trim());
        }
        for (ConversationTurn t : turns) {
            if (sb.length() > 0) {
                sb.append("\n");
            }
            sb.append(formatTurnDigestLine(t));
        }
        return sb.toString();
    }

    private String formatTurnDigestLine(ConversationTurn t) {
        StringBuilder line = new StringBuilder();
        line.append("- 第").append(t.getTurnIndex()).append("轮 问: ").append(clip(t.getUserInput(), 60));
        if (t.getToolDigests() != null && !t.getToolDigests().isEmpty()) {
            line.append(" | 工具: ");
            for (int i = 0; i < t.getToolDigests().size(); i++) {
                ToolExecutionDigest d = t.getToolDigests().get(i);
                if (i > 0) {
                    line.append("; ");
                }
                line.append(d.getToolName()).append("->").append(clip(d.getResultSummary(), 50));
            }
        }
        line.append(" | 答: ").append(clip(t.getAssistantAnswer(), 70));
        return line.toString();
    }

    static String capSummary(String summary, int maxChars) {
        if (summary == null) {
            return "";
        }
        String trimmed = summary.trim();
        if (trimmed.length() <= maxChars) {
            return trimmed;
        }
        // Keep the newest lines so recent summarized facts are preserved
        String prefix = "[更早历史已省略]\n";
        int tailBudget = Math.max(40, maxChars - prefix.length());
        return prefix + trimmed.substring(trimmed.length() - tailBudget);
    }

    private static String clip(String text, int maxLen) {
        if (text == null) {
            return "";
        }
        String flat = text.replace("\r\n", " ").replace("\n", " ").trim();
        return flat.length() <= maxLen ? flat : flat.substring(0, maxLen) + "...";
    }
}
