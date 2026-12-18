package com.shengxing.agent.api.model.enums;

/**
 * Reason why an Agent loop terminated.
 */
public enum TerminationReason {
    FINAL_ANSWER,
    MAX_ITERATIONS_REACHED,
    REPEATED_TOOL_FAILURE,
    PARSE_RETRY_EXHAUSTED,
    LLM_ERROR
}
