package com.shengxing.agent.core.context;

import com.shengxing.agent.core.llm.LlmMessage;
import com.shengxing.agent.core.trace.ContextStats;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Output of ContextManager prompt assembly, including telemetry for Trace.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ContextAssemblyResult {
    private List<LlmMessage> messages;
    private ContextStats stats;
}
