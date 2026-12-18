package com.miniagent.agent.api.model.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request payload for running one user turn through the Agent Runtime.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentChatRequest {
    private String userId;
    private String sessionId;
    private String message;
}
