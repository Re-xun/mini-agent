package com.miniagent.agent.core.tool;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * Standardized outcome returned by every tool execution.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolResult implements Serializable {
    private static final long serialVersionUID = 1L;

    private boolean success;
    private String toolName;
    private String output;
    private String summary;
    private String errorCode;
    private String errorMessage;
    private long durationMs;

    public static ToolResult ok(String toolName, String output, String summary) {
        return ToolResult.builder()
                .success(true)
                .toolName(toolName)
                .output(output)
                .summary(summary != null ? summary : output)
                .build();
    }

    public static ToolResult error(String toolName, String errorCode, String errorMessage) {
        return ToolResult.builder()
                .success(false)
                .toolName(toolName)
                .errorCode(errorCode)
                .errorMessage(errorMessage)
                .output("TOOL_ERROR [" + errorCode + "]: " + errorMessage)
                .summary("失败: " + errorMessage)
                .build();
    }
}
