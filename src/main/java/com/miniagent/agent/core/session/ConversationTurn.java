package com.miniagent.agent.core.session;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * One completed user/assistant turn stored inside AgentSession.
 * Deliberately excludes raw intermediate LLM thoughts so stale reasoning does not pollute later prompts.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationTurn implements Serializable {
    private static final long serialVersionUID = 1L;

    private int turnIndex;
    private String userInput;
    @Builder.Default
    private List<ToolExecutionDigest> toolDigests = new ArrayList<>();
    private String assistantAnswer;
    private String traceId;
    private long timestampMs;
}
