package com.shengxing.agent.core.llm;

import com.shengxing.agent.core.tool.ToolDefinition;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Request model passed to LlmClient.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LlmRequest {
    private List<LlmMessage> messages;
    private List<ToolDefinition> tools;
    @Builder.Default
    private double temperature = 0.2;
    @Builder.Default
    private Integer maxTokens = 1500;
}
