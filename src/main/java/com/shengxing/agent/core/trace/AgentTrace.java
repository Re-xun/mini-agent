package com.shengxing.agent.core.trace;

import com.shengxing.agent.api.model.enums.TerminationReason;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * Full execution trace of a single Agent turn.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentTrace implements Serializable {
    private static final long serialVersionUID = 1L;

    private String traceId;
    private String userId;
    private String sessionId;
    private String userInput;
    private String finalAnswer;
    private TerminationReason terminationReason;
    private String errorMessage;
    private long startTimeMs;
    private long endTimeMs;
    private long totalDurationMs;
    private int llmCallCount;
    private int toolCallCount;
    private ContextStats contextStats;

    @Builder.Default
    private List<TraceStep> steps = new ArrayList<>();

    public void addStep(TraceStep step) {
        if (this.steps == null) {
            this.steps = new ArrayList<>();
        }
        this.steps.add(step);
    }
}
