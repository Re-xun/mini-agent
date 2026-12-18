package com.shengxing.agent.api.model.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * Public view of runtime configuration. Never exposes raw API keys.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RuntimeConfigVo implements Serializable {
    private static final long serialVersionUID = 1L;

    private String provider;
    private String activeMode;
    private String baseUrl;
    private String model;
    private boolean apiKeyConfigured;
    private int maxIterations;
    private int maxRecentTurns;
    private int maxContextChars;
    private String compressionMode;
    private int registeredToolCount;
}
