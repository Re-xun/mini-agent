package com.miniagent.agent.core.llm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Normalized response returned by LlmClient implementations.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LlmResponse {
    private String rawContent;
    private String reasoningContent;
    private List<ToolCallRequest> nativeToolCalls;
    private String finishReason;
    private TokenUsage usage;
    private String provider;
}
