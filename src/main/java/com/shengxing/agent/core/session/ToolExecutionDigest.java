package com.shengxing.agent.core.session;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * Compact digest of a single tool invocation persisted in turn history.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolExecutionDigest implements Serializable {
    private static final long serialVersionUID = 1L;

    private String toolName;
    private String argumentsSummary;
    private String resultSummary;
    private boolean success;
}
