package com.miniagent.agent.api.model.vo;

import com.miniagent.agent.api.model.enums.TerminationReason;
import com.miniagent.agent.core.trace.AgentTrace;
import com.miniagent.agent.core.trace.ContextStats;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * Response payload returned for a completed Agent turn.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentChatResponse implements Serializable {
    private static final long serialVersionUID = 1L;

    private String sessionId;
    private String userId;
    private String traceId;
    private String answer;
    private TerminationReason terminationReason;
    private int stepsUsed;
    private int toolCallCount;
    private ContextStats contextStats;
    private AgentTrace trace;
}
