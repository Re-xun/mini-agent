package com.shengxing.agent.core.memory;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.List;

/**
 * Result of pre-turn memory recall ready for ContextManager injection.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MemoryRecallResult {
    @Builder.Default
    private List<MemoryEntry> recalledEntries = Collections.emptyList();
    private String formattedBlock;
    private int totalCandidateCount;
}
