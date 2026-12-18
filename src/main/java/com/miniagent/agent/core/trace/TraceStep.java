package com.miniagent.agent.core.trace;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.Map;

/**
 * Single observable execution step inside an Agent turn trace.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TraceStep implements Serializable {
    private static final long serialVersionUID = 1L;

    private int stepIndex;
    /**
     * LLM_DECISION | TOOL_EXECUTION | PARSE_RECOVERY | LOOP_GUARD
     */
    private String phase;
    private String thought;
    private String decisionType;
    private String toolCallId;
    private String toolName;
    private Map<String, Object> toolArguments;
    private String toolResult;
    private Boolean toolSuccess;
    private String errorMessage;
    private long durationMs;
    private long timestampMs;
}
