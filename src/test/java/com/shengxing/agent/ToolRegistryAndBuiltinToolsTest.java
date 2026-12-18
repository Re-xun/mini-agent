package com.shengxing.agent;

import com.shengxing.agent.core.tool.AgentTool;
import com.shengxing.agent.core.tool.ToolDefinition;
import com.shengxing.agent.core.tool.ToolExecutionContext;
import com.shengxing.agent.core.tool.ToolRegistry;
import com.shengxing.agent.core.tool.ToolResult;
import com.shengxing.agent.service.tool.CalculatorTool;
import com.shengxing.agent.service.tool.ReadDocsTool;
import com.shengxing.agent.service.tool.SearchTool;
import com.shengxing.agent.service.tool.TodoStore;
import com.shengxing.agent.service.tool.TodoTool;
import com.shengxing.agent.service.tool.WeatherTool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ToolRegistryAndBuiltinToolsTest {

    private TodoStore todoStore;
    private ToolRegistry registry;
    private ToolExecutionContext win1Ctx;
    private ToolExecutionContext win2Ctx;

    @BeforeEach
    void setUp() {
        todoStore = new TodoStore();
        List<AgentTool> tools = List.of(
                new CalculatorTool(),
                new SearchTool(),
                new WeatherTool(),
                new TodoTool(todoStore),
                new ReadDocsTool()
        );
        registry = new ToolRegistry(tools);
        win1Ctx = ToolExecutionContext.builder().userId("userA").sessionId("window-1").traceId("tr-1").stepIndex(1).build();
        win2Ctx = ToolExecutionContext.builder().userId("userA").sessionId("window-2").traceId("tr-2").stepIndex(1).build();
    }

    @Test
    void shouldRegisterAllFiveToolsWithValidOpenAiSchema() {
        List<ToolDefinition> defs = registry.listDefinitions();
        assertThat(defs).extracting(ToolDefinition::getName)
                .containsExactly("calculator", "read_docs", "search", "todo", "weather");

        for (ToolDefinition def : defs) {
            Map<String, Object> spec = def.toOpenAiToolSpec();
            assertThat(spec).containsEntry("type", "function");
            @SuppressWarnings("unchecked")
            Map<String, Object> fn = (Map<String, Object>) spec.get("function");
            assertThat(fn.get("name")).isEqualTo(def.getName());
            assertThat(fn.get("description")).asString().isNotBlank();
            assertThat(fn.get("parameters")).isNotNull();
        }
    }

    @Test
    void shouldRejectMissingRequiredAndInvalidEnumArguments() {
        ToolResult missingExpr = registry.validateAndExecute("calculator", Map.of(), win1Ctx);
        assertThat(missingExpr.isSuccess()).isFalse();
        assertThat(missingExpr.getErrorCode()).isEqualTo("TOOL_ARGUMENT_INVALID");
        assertThat(missingExpr.getErrorMessage()).contains("expression");

        ToolResult badEnum = registry.validateAndExecute("weather",
                Map.of("city", "北京", "day", "next_year"), win1Ctx);
        assertThat(badEnum.isSuccess()).isFalse();
        assertThat(badEnum.getErrorCode()).isEqualTo("TOOL_ARGUMENT_INVALID");

        ToolResult unknownTool = registry.validateAndExecute("non_existent", Map.of(), win1Ctx);
        assertThat(unknownTool.isSuccess()).isFalse();
        assertThat(unknownTool.getErrorCode()).isEqualTo("TOOL_NOT_FOUND");
    }

    @Test
    void shouldEvaluateCalculatorAndHandleDivisionByZeroSafely() {
        ToolResult ok = registry.validateAndExecute("calculator",
                Map.of("expression", "(125 + 75) * 3 / 4 + sqrt(16)"), win1Ctx);
        assertThat(ok.isSuccess()).isTrue();
        assertThat(ok.getOutput()).contains("154");

        ToolResult divZero = registry.validateAndExecute("calculator",
                Map.of("expression", "10 / (5 - 5)"), win1Ctx);
        assertThat(divZero.isSuccess()).isFalse();
        assertThat(divZero.getErrorCode()).isEqualTo("SYNTAX_ERROR");
    }

    @Test
    void shouldSearchKnowledgeBaseAndReadDocsAndLookupWeather() {
        ToolResult searchRes = registry.validateAndExecute("search", Map.of("query", "PaiCoding 架构", "topK", 2), win1Ctx);
        assertThat(searchRes.isSuccess()).isTrue();
        assertThat(searchRes.getOutput()).contains("PaiCoding");

        ToolResult docRes = registry.validateAndExecute("read_docs", Map.of("action", "read", "docId", "weekly-report-guide"), win2Ctx);
        assertThat(docRes.isSuccess()).isTrue();
        assertThat(docRes.getOutput()).contains("研发周报编写规范");

        ToolResult weatherRes = registry.validateAndExecute("weather", Map.of("city", "北京", "day", "tomorrow"), win1Ctx);
        assertThat(weatherRes.isSuccess()).isTrue();
        assertThat(weatherRes.getOutput()).contains("北京").contains("明天").contains("阵雨");
    }

    @Test
    void shouldIsolateTodoToolStateBetweenUserWindows() {
        ToolResult add1 = registry.validateAndExecute("todo",
                Map.of("action", "add", "title", "北京出差带伞", "priority", "high"), win1Ctx);
        assertThat(add1.isSuccess()).isTrue();

        ToolResult add2 = registry.validateAndExecute("todo",
                Map.of("action", "add", "title", "周五提交周报", "priority", "medium"), win2Ctx);
        assertThat(add2.isSuccess()).isTrue();

        ToolResult list1 = registry.validateAndExecute("todo", Map.of("action", "list"), win1Ctx);
        ToolResult list2 = registry.validateAndExecute("todo", Map.of("action", "list"), win2Ctx);

        assertThat(list1.getOutput()).contains("北京出差带伞").doesNotContain("周五提交周报");
        assertThat(list2.getOutput()).contains("周五提交周报").doesNotContain("北京出差带伞");

        ToolResult done1 = registry.validateAndExecute("todo", Map.of("action", "complete", "todoId", "T1"), win1Ctx);
        assertThat(done1.isSuccess()).isTrue();
        assertThat(todoStore.list("userA", "window-1").get(0).isCompleted()).isTrue();
        assertThat(todoStore.list("userA", "window-2").get(0).isCompleted()).isFalse();
    }
}
