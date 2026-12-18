package com.shengxing.agent.service.tool;

import com.shengxing.agent.core.tool.AgentTool;
import com.shengxing.agent.core.tool.ParameterProperty;
import com.shengxing.agent.core.tool.ToolDefinition;
import com.shengxing.agent.core.tool.ToolExecutionContext;
import com.shengxing.agent.core.tool.ToolParameterSchema;
import com.shengxing.agent.core.tool.ToolResult;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Session-isolated Todo tool backed by TodoStore (keyed strictly by userId + sessionId).
 */
@Component
public class TodoTool implements AgentTool {

    private static final ToolDefinition DEFINITION = ToolDefinition.builder()
            .name("todo")
            .description("管理当前会话窗口专属的待办事项（不同窗口/session 互不干扰），支持 add / list / complete / delete。")
            .parameters(ToolParameterSchema.builder()
                    .type("object")
                    .properties(new LinkedHashMap<>(Map.of(
                            "action", ParameterProperty.builder()
                                    .type("string")
                                    .description("操作类型：add | list | complete | delete")
                                    .enumValues(List.of("add", "list", "complete", "delete"))
                                    .build(),
                            "title", ParameterProperty.builder()
                                    .type("string")
                                    .description("待办标题（action=add 时必填）")
                                    .build(),
                            "todoId", ParameterProperty.builder()
                                    .type("string")
                                    .description("待办ID，如 T1（action=complete 或 delete 时必填）")
                                    .build(),
                            "priority", ParameterProperty.builder()
                                    .type("string")
                                    .description("优先级：high | medium | low")
                                    .enumValues(List.of("high", "medium", "low"))
                                    .defaultValue("medium")
                                    .build()
                    )))
                    .required(List.of("action"))
                    .build())
            .build();

    private final TodoStore todoStore;

    public TodoTool(TodoStore todoStore) {
        this.todoStore = todoStore;
    }

    @Override
    public ToolDefinition definition() {
        return DEFINITION;
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments, ToolExecutionContext context) {
        String userId = context != null && context.getUserId() != null ? context.getUserId() : "default";
        String sessionId = context != null && context.getSessionId() != null ? context.getSessionId() : "default";
        String action = String.valueOf(arguments.get("action")).trim().toLowerCase();

        switch (action) {
            case "add": {
                Object titleObj = arguments.get("title");
                String title = titleObj != null ? String.valueOf(titleObj).trim() : "";
                if (title.isEmpty()) {
                    return ToolResult.error("todo", "MISSING_TITLE", "action=add 时必须提供 title");
                }
                String priority = arguments.get("priority") != null ? String.valueOf(arguments.get("priority")) : "medium";
                TodoItem added = todoStore.add(userId, sessionId, title, priority);
                String out = String.format("已在会话 [%s] 新增待办 %s: %s（优先级: %s）",
                        sessionId, added.getId(), added.getTitle(), added.getPriority());
                return ToolResult.ok("todo", out, "新增待办 " + added.getId() + ": " + added.getTitle());
            }
            case "list": {
                List<TodoItem> items = todoStore.list(userId, sessionId);
                if (items.isEmpty()) {
                    return ToolResult.ok("todo", "当前会话 [" + sessionId + "] 暂无待办事项。", "当前会话暂无待办");
                }
                StringBuilder sb = new StringBuilder("当前会话 [" + sessionId + "] 待办列表（共 " + items.size() + " 项）：\n");
                for (TodoItem item : items) {
                    sb.append(String.format("- [%s] %s (%s, %s)\n",
                            item.getId(), item.getTitle(), item.getPriority(), item.isCompleted() ? "已完成" : "未完成"));
                }
                return ToolResult.ok("todo", sb.toString().trim(), "共 " + items.size() + " 条待办");
            }
            case "complete": {
                Object idObj = arguments.get("todoId");
                String todoId = idObj != null ? String.valueOf(idObj).trim() : "";
                if (todoId.isEmpty()) {
                    return ToolResult.error("todo", "MISSING_TODO_ID", "action=complete 时必须提供 todoId");
                }
                TodoItem completed = todoStore.complete(userId, sessionId, todoId);
                if (completed == null) {
                    return ToolResult.error("todo", "TODO_NOT_FOUND", "当前会话中未找到待办 " + todoId);
                }
                String out = "已将待办 " + completed.getId() + " (" + completed.getTitle() + ") 标记为已完成。";
                return ToolResult.ok("todo", out, "完成待办 " + completed.getId());
            }
            case "delete": {
                Object idObj = arguments.get("todoId");
                String todoId = idObj != null ? String.valueOf(idObj).trim() : "";
                if (todoId.isEmpty()) {
                    return ToolResult.error("todo", "MISSING_TODO_ID", "action=delete 时必须提供 todoId");
                }
                boolean removed = todoStore.delete(userId, sessionId, todoId);
                if (!removed) {
                    return ToolResult.error("todo", "TODO_NOT_FOUND", "当前会话中未找到待办 " + todoId);
                }
                return ToolResult.ok("todo", "已删除待办 " + todoId, "删除待办 " + todoId);
            }
            default:
                return ToolResult.error("todo", "UNSUPPORTED_ACTION", "不支持的 todo action: " + action);
        }
    }
}
