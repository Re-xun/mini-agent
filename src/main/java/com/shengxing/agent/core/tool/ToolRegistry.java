package com.shengxing.agent.core.tool;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe tool registry with schema validation and guarded execution.
 */
@Slf4j
@Component
public class ToolRegistry {

    private final Map<String, AgentTool> tools = new ConcurrentHashMap<>();

    public ToolRegistry() {
    }

    @Autowired(required = false)
    public ToolRegistry(List<AgentTool> autoTools) {
        if (autoTools != null) {
            for (AgentTool tool : autoTools) {
                register(tool);
            }
        }
    }

    public void register(AgentTool tool) {
        if (tool == null || tool.definition() == null || tool.definition().getName() == null) {
            throw new IllegalArgumentException("Tool and its definition/name must not be null");
        }
        String name = tool.definition().getName().trim();
        tools.put(name, tool);
        log.info("Registered agent tool: {}", name);
    }

    public boolean unregister(String toolName) {
        if (toolName == null) {
            return false;
        }
        return tools.remove(toolName.trim()) != null;
    }

    public Optional<AgentTool> get(String toolName) {
        if (toolName == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(tools.get(toolName.trim()));
    }

    public List<ToolDefinition> listDefinitions() {
        List<String> names = new ArrayList<>(tools.keySet());
        Collections.sort(names);
        List<ToolDefinition> defs = new ArrayList<>(names.size());
        for (String name : names) {
            defs.add(tools.get(name).definition());
        }
        return defs;
    }

    public ToolResult validateAndExecute(String toolName, Map<String, Object> arguments, ToolExecutionContext context) {
        long start = System.currentTimeMillis();
        Optional<AgentTool> toolOpt = get(toolName);
        if (toolOpt.isEmpty()) {
            ToolResult err = ToolResult.error(toolName, "TOOL_NOT_FOUND",
                    "工具 '" + toolName + "' 未注册，可用工具: " + tools.keySet());
            err.setDurationMs(System.currentTimeMillis() - start);
            return err;
        }

        AgentTool tool = toolOpt.get();
        Map<String, Object> safeArgs = arguments == null ? Collections.emptyMap() : arguments;
        List<String> validationErrors = ToolArgumentValidator.validate(tool.definition(), safeArgs);
        if (!validationErrors.isEmpty()) {
            ToolResult err = ToolResult.error(toolName, "TOOL_ARGUMENT_INVALID", String.join("; ", validationErrors));
            err.setDurationMs(System.currentTimeMillis() - start);
            return err;
        }

        try {
            ToolResult result = tool.execute(safeArgs, context);
            if (result == null) {
                result = ToolResult.error(toolName, "TOOL_EMPTY_RESULT", "工具返回空结果");
            }
            result.setDurationMs(System.currentTimeMillis() - start);
            return result;
        } catch (Exception ex) {
            log.warn("Tool '{}' execution threw exception: {}", toolName, ex.getMessage(), ex);
            ToolResult err = ToolResult.error(toolName, "TOOL_EXECUTION_ERROR",
                    ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName());
            err.setDurationMs(System.currentTimeMillis() - start);
            return err;
        }
    }
}
