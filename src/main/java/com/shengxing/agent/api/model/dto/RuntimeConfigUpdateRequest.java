package com.shengxing.agent.api.model.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request payload for updating in-memory runtime LLM & loop settings via the Web console.
 * API keys are kept strictly in memory and never persisted or echoed back.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RuntimeConfigUpdateRequest {
    private String provider;
    private String baseUrl;
    private String model;
    private String apiKey;
    private Boolean clearApiKey;
    private Integer maxIterations;
    private Integer maxRecentTurns;
}
