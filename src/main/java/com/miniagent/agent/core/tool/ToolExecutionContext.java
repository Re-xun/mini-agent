package com.miniagent.agent.core.tool;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Execution metadata passed to a tool so stateful tools can isolate data per user & session.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolExecutionContext {
    private String userId;
    private String sessionId;
    private String traceId;
    private int stepIndex;
}
