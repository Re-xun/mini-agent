package com.miniagent.agent.core.parser;

import com.miniagent.agent.core.llm.ToolCallRequest;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collections;
import java.util.List;

/**
 * Structured decision parsed from raw LLM response.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ParsedLlmDecision {

    public enum DecisionType {
        TOOL_CALL,
        FINAL_ANSWER,
        PARSE_ERROR
    }

    private DecisionType decisionType;
    private String thought;
    @Builder.Default
    private List<ToolCallRequest> toolCalls = Collections.emptyList();
    private String finalAnswer;
    private String parseError;

    public static ParsedLlmDecision toolCall(String thought, List<ToolCallRequest> toolCalls) {
        return ParsedLlmDecision.builder()
                .decisionType(DecisionType.TOOL_CALL)
                .thought(thought)
                .toolCalls(toolCalls)
                .build();
    }

    public static ParsedLlmDecision finalAnswer(String thought, String finalAnswer) {
        return ParsedLlmDecision.builder()
                .decisionType(DecisionType.FINAL_ANSWER)
                .thought(thought)
                .finalAnswer(finalAnswer)
                .build();
    }

    public static ParsedLlmDecision parseError(String thought, String error) {
        return ParsedLlmDecision.builder()
                .decisionType(DecisionType.PARSE_ERROR)
                .thought(thought)
                .parseError(error)
                .build();
    }
}
