package com.miniagent.agent.core.session;

import com.miniagent.agent.core.memory.MemoryEntry;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * Isolated session state for a single (userId, sessionId) conversation window.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentSession implements Serializable {
    private static final long serialVersionUID = 1L;

    private String sessionId;
    private String userId;
    private String title;
    private long createdAt;
    private long updatedAt;

    @Builder.Default
    private List<ConversationTurn> turns = new ArrayList<>();

    private String compressedSummary;
    private int compressedUpToTurnIndex;

    @Builder.Default
    private List<MemoryEntry> memories = new ArrayList<>();

    @Builder.Default
    private List<String> traceIds = new ArrayList<>();
}
