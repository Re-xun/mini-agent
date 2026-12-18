package com.shengxing.agent.core.llm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.Map;

/**
 * Structured tool invocation requested by an LLM.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolCallRequest implements Serializable {
    private static final long serialVersionUID = 1L;

    private String id;
    private String name;
    private String argumentsJson;
    private Map<String, Object> arguments;
}
