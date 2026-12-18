package com.shengxing.agent.core.trace;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * Telemetry of context assembly, compression, and memory recall for a single turn.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContextStats implements Serializable {
    private static final long serialVersionUID = 1L;

    private int historyTurnsIncluded;
    private int totalSessionTurns;
    private boolean compressedSummaryUsed;
    private boolean compressionTriggered;
    private int recalledMemoryCount;
    private List<String> recalledMemoryKeys;
    private int estimatedPromptChars;
    private int estimatedPromptTokens;
}
