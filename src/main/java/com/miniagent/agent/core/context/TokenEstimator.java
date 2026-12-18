package com.miniagent.agent.core.context;

import com.miniagent.agent.core.llm.LlmMessage;

import java.util.List;

/**
 * Lightweight character and approximate token estimator (no external tokenizer dependency).
 */
public final class TokenEstimator {

    private TokenEstimator() {
    }

    public static int estimateChars(List<LlmMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (LlmMessage msg : messages) {
            if (msg.getContent() != null) {
                total += msg.getContent().length();
            }
            if (msg.getToolCalls() != null) {
                total += msg.getToolCalls().toString().length();
            }
            total += 16; // role & structural overhead
        }
        return total;
    }

    public static int estimateTokens(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int cjk = 0;
        int other = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x4E00 && c <= 0x9FFF) {
                cjk++;
            } else {
                other++;
            }
        }
        // Heuristic: ~1 token per 1.5 CJK chars, ~1 token per 4 ASCII chars
        return Math.max(1, (int) Math.ceil(cjk / 1.5 + other / 4.0));
    }

    public static int estimateTokens(List<LlmMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return 0;
        }
        int tokens = 0;
        for (LlmMessage msg : messages) {
            tokens += 4; // message framing overhead
            tokens += estimateTokens(msg.getContent());
            if (msg.getToolCalls() != null) {
                tokens += estimateTokens(msg.getToolCalls().toString());
            }
        }
        return tokens;
    }
}
