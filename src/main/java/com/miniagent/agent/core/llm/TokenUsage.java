package com.miniagent.agent.core.llm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * Token accounting reported by LLM providers (optional in mock mode).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TokenUsage implements Serializable {
    private static final long serialVersionUID = 1L;

    private int promptTokens;
    private int completionTokens;
    private int totalTokens;
}
