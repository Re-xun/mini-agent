package com.miniagent.agent.core.llm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * Neutral message representation sent to any LlmClient implementation.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LlmMessage implements Serializable {
    private static final long serialVersionUID = 1L;

    /**
     * system | user | assistant | tool
     */
    private String role;
    private String content;
    private List<ToolCallRequest> toolCalls;
    private String toolCallId;
    private String name;

    public static LlmMessage system(String content) {
        return LlmMessage.builder().role("system").content(content).build();
    }

    public static LlmMessage user(String content) {
        return LlmMessage.builder().role("user").content(content).build();
    }

    public static LlmMessage assistant(String content) {
        return LlmMessage.builder().role("assistant").content(content).build();
    }

    public static LlmMessage assistantToolCalls(String content, List<ToolCallRequest> toolCalls) {
        return LlmMessage.builder().role("assistant").content(content).toolCalls(toolCalls).build();
    }

    public static LlmMessage toolResult(String toolCallId, String toolName, String content) {
        return LlmMessage.builder()
                .role("tool")
                .toolCallId(toolCallId)
                .name(toolName)
                .content(content)
                .build();
    }
}
