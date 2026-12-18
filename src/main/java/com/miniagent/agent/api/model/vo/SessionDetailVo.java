package com.miniagent.agent.api.model.vo;

import com.miniagent.agent.core.memory.MemoryEntry;
import com.miniagent.agent.core.session.ConversationTurn;
import com.miniagent.agent.service.tool.TodoItem;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * Detailed inspection view of an isolated session window.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SessionDetailVo implements Serializable {
    private static final long serialVersionUID = 1L;

    private String sessionId;
    private String userId;
    private String title;
    private int turnCount;
    private int compressedUpToTurnIndex;
    private String compressedSummary;
    private List<ConversationTurn> turns;
    private List<MemoryEntry> memories;
    private List<TodoItem> todos;
    private long createdAt;
    private long updatedAt;
}
