package com.miniagent.agent.api.model.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * Summary metadata of an isolated window session.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SessionSummaryVo implements Serializable {
    private static final long serialVersionUID = 1L;

    private String sessionId;
    private String userId;
    private String title;
    private int turnCount;
    private int compressedUpToTurnIndex;
    private int memoryCount;
    private long createdAt;
    private long updatedAt;
}
