package com.shengxing.agent.core.tool;

import java.util.Map;

/**
 * Contract for all Agent tools registered into ToolRegistry.
 */
public interface AgentTool {

    ToolDefinition definition();

    ToolResult execute(Map<String, Object> arguments, ToolExecutionContext context);
}
