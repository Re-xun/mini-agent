package com.miniagent.agent;

import com.miniagent.agent.api.exception.AgentException;
import com.miniagent.agent.api.model.enums.AgentStatusEnum;
import com.miniagent.agent.api.model.enums.TerminationReason;
import com.miniagent.agent.api.model.vo.AgentChatResponse;
import com.miniagent.agent.core.config.AgentProperties;
import com.miniagent.agent.core.context.ContextCompressor;
import com.miniagent.agent.core.context.ContextManager;
import com.miniagent.agent.core.memory.MemoryManager;
import com.miniagent.agent.core.parser.LlmOutputParser;
import com.miniagent.agent.core.runtime.AgentRuntime;
import com.miniagent.agent.core.session.InMemorySessionStore;
import com.miniagent.agent.core.tool.AgentTool;
import com.miniagent.agent.core.tool.ParameterProperty;
import com.miniagent.agent.core.tool.ToolDefinition;
import com.miniagent.agent.core.tool.ToolExecutionContext;
import com.miniagent.agent.core.tool.ToolParameterSchema;
import com.miniagent.agent.core.tool.ToolRegistry;
import com.miniagent.agent.core.tool.ToolResult;
import com.miniagent.agent.core.trace.TraceStep;
import com.miniagent.agent.core.trace.TraceStore;
import com.miniagent.agent.service.tool.CalculatorTool;
import com.miniagent.agent.service.tool.ReadDocsTool;
import com.miniagent.agent.service.tool.SearchTool;
import com.miniagent.agent.service.tool.TodoStore;
import com.miniagent.agent.service.tool.TodoTool;
import com.miniagent.agent.service.tool.WeatherTool;
import com.miniagent.agent.testsupport.ScriptedLlmClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AgentRuntimeLoopTest {

    private AgentProperties properties;
    private InMemorySessionStore sessionStore;
    private ToolRegistry toolRegistry;
    private TraceStore traceStore;
    private ScriptedLlmClient scriptedLlm;
    private AgentRuntime runtime;

    @BeforeEach
    void setUp() {
        properties = new AgentProperties();
        sessionStore = new InMemorySessionStore();
        TodoStore todoStore = new TodoStore();
        toolRegistry = new ToolRegistry(List.of(
                new CalculatorTool(),
                new SearchTool(),
                new WeatherTool(),
                new TodoTool(todoStore),
                new ReadDocsTool()
        ));
        traceStore = new TraceStore();
        scriptedLlm = new ScriptedLlmClient();
        runtime = new AgentRuntime(
                properties,
                sessionStore,
                toolRegistry,
                scriptedLlm,
                new LlmOutputParser(),
                new ContextManager(properties),
                new ContextCompressor(properties),
                new MemoryManager(properties),
                traceStore
        );
    }

    @Test
    void shouldHandleDirectReplyWithoutCallingTools() {
        scriptedLlm.enqueueDirectAnswer("问候无需工具", "你好！我是你的助手。");

        AgentChatResponse resp = runtime.runTurn("userA", "win-direct", "你好");

        assertThat(resp.getTerminationReason()).isEqualTo(TerminationReason.FINAL_ANSWER);
        assertThat(resp.getStepsUsed()).isEqualTo(1);
        assertThat(resp.getToolCallCount()).isZero();
        assertThat(resp.getAnswer()).isEqualTo("你好！我是你的助手。");
        assertThat(traceStore.findByTraceId(resp.getTraceId())).isPresent();
    }

    @Test
    void shouldExecuteMultiStepToolChainAndRecordCompleteTrace() {
        scriptedLlm.enqueueNativeToolCall("先查北京明天天气", "weather", Map.of("city", "北京", "day", "tomorrow"));
        scriptedLlm.enqueueNativeToolCall("有雨需要记一个待办", "todo", Map.of("action", "add", "title", "明天带伞"));
        scriptedLlm.enqueueDirectAnswer("工具都完成，汇总给用户", "北京明天有阵雨，已帮你记录待办：明天带伞。");

        AgentChatResponse resp = runtime.runTurn("userA", "win-chain", "查北京明天天气并记带伞待办");

        assertThat(resp.getTerminationReason()).isEqualTo(TerminationReason.FINAL_ANSWER);
        assertThat(resp.getStepsUsed()).isEqualTo(3);
        assertThat(resp.getToolCallCount()).isEqualTo(2);
        assertThat(resp.getAnswer()).contains("阵雨").contains("明天带伞");
        assertThat(resp.getTrace().getSteps()).extracting(TraceStep::getPhase)
                .containsExactly("LLM_DECISION", "TOOL_EXECUTION", "LLM_DECISION", "TOOL_EXECUTION", "LLM_DECISION");
    }

    @Test
    void shouldSupportReactFallbackFormatInsideLoop() {
        scriptedLlm.enqueueRawContent("""
                Thought: 需要做一次数学计算
                Action: calculator
                Action Input: {"expression": "18 * 5 + 10"}
                """);
        scriptedLlm.enqueueRawContent("""
                Thought: 计算已完成
                Final Answer: 结果是 100。
                """);

        AgentChatResponse resp = runtime.runTurn("userA", "win-react", "算 18*5+10");
        assertThat(resp.getTerminationReason()).isEqualTo(TerminationReason.FINAL_ANSWER);
        assertThat(resp.getToolCallCount()).isEqualTo(1);
        assertThat(resp.getAnswer()).isEqualTo("结果是 100。");
    }

    @Test
    void shouldStopAtMaxIterationsAndSynthesizeFinalAnswer() {
        properties.getLoop().setMaxIterations(2);
        scriptedLlm.enqueueNativeToolCall("step 1", "calculator", Map.of("expression", "1 + 1"));
        scriptedLlm.enqueueNativeToolCall("step 2", "calculator", Map.of("expression", "2 + 2"));
        // Wrap-up synthesis call after hitting maxIterations=2 (tools disabled)
        scriptedLlm.enqueueDirectAnswer("到达步数上限，汇总", "已计算 1+1=2 和 2+2=4。");

        AgentChatResponse resp = runtime.runTurn("userA", "win-max", "连续计算");

        assertThat(resp.getTerminationReason()).isEqualTo(TerminationReason.MAX_ITERATIONS_REACHED);
        assertThat(resp.getStepsUsed()).isEqualTo(2);
        assertThat(resp.getToolCallCount()).isEqualTo(2);
        assertThat(resp.getAnswer()).contains("1+1=2").contains("2+2=4");
        assertThat(resp.getTrace().getSteps()).anyMatch(s -> "LOOP_GUARD".equals(s.getPhase()));
    }

    @Test
    void shouldSelfRecoverFromUnknownToolInvalidArgsAndToolException() {
        toolRegistry.register(new AgentTool() {
            @Override
            public ToolDefinition definition() {
                return ToolDefinition.builder()
                        .name("flaky_tool")
                        .description("测试异常恢复的模拟工具")
                        .parameters(ToolParameterSchema.builder()
                                .properties(Map.of("mode", ParameterProperty.builder().type("string").build()))
                                .required(List.of("mode"))
                                .build())
                        .build();
            }

            @Override
            public ToolResult execute(Map<String, Object> arguments, ToolExecutionContext context) {
                throw new IllegalStateException("下游超时");
            }
        });

        scriptedLlm.enqueueNativeToolCall("调用不存在的工具", "ghost_tool", Map.of());
        scriptedLlm.enqueueNativeToolCall("漏传必填参数", "flaky_tool", Map.of());
        scriptedLlm.enqueueNativeToolCall("传参正确但工具抛异常", "flaky_tool", Map.of("mode", "run"));
        scriptedLlm.enqueueDirectAnswer("改用内置计算器兜底", "虽然辅助工具异常，但我已完成替代处理。");

        AgentChatResponse resp = runtime.runTurn("userA", "win-recover", "容错测试");

        assertThat(resp.getTerminationReason()).isEqualTo(TerminationReason.FINAL_ANSWER);
        assertThat(resp.getToolCallCount()).isEqualTo(3);
        assertThat(resp.getAnswer()).contains("替代处理");
        assertThat(resp.getTrace().getSteps().stream()
                .filter(s -> "TOOL_EXECUTION".equals(s.getPhase()) && Boolean.FALSE.equals(s.getToolSuccess()))
                .count()).isEqualTo(3);
    }

    @Test
    void shouldRecoverFromMalformedOutputWithinParseRetryLimit() {
        properties.getLoop().setMaxParseRetries(2);
        scriptedLlm.enqueueRawContent("""
                Thought: 我想调工具
                Action: calculator
                Action Input: {invalid-json
                """);
        scriptedLlm.enqueueDirectAnswer("修正格式", "已修正：最终答复。");

        AgentChatResponse resp = runtime.runTurn("userA", "win-parse-ok", "测试解析恢复");
        assertThat(resp.getTerminationReason()).isEqualTo(TerminationReason.FINAL_ANSWER);
        assertThat(resp.getAnswer()).isEqualTo("已修正：最终答复。");
        assertThat(resp.getTrace().getSteps()).anyMatch(s -> "PARSE_RECOVERY".equals(s.getPhase()));
    }

    @Test
    void shouldTripCircuitBreakerOnRepeatedIdenticalToolFailure() {
        properties.getLoop().setMaxConsecutiveToolErrors(3);
        properties.getLoop().setMaxIterations(8);
        scriptedLlm.enqueueNativeToolCall("try 1", "calculator", Map.of("expression", "1 / 0"));
        scriptedLlm.enqueueNativeToolCall("try 2", "calculator", Map.of("expression", "1 / 0"));
        scriptedLlm.enqueueNativeToolCall("try 3", "calculator", Map.of("expression", "1 / 0"));

        AgentChatResponse resp = runtime.runTurn("userA", "win-breaker", "除以零");

        assertThat(resp.getTerminationReason()).isEqualTo(TerminationReason.REPEATED_TOOL_FAILURE);
        assertThat(resp.getStepsUsed()).isEqualTo(3);
        assertThat(resp.getAnswer()).contains("保护阈值");
    }

    @Test
    void shouldWrapLlmExceptionAndRecordTrace() {
        scriptedLlm.enqueueThrow(new AgentException(AgentStatusEnum.LLM_CALL_ERROR, "连接超时"));

        assertThatThrownBy(() -> runtime.runTurn("userA", "win-llm-err", "你好"))
                .isInstanceOf(AgentException.class)
                .hasMessageContaining("连接超时");

        assertThat(traceStore.listBySession("userA", "win-llm-err")).hasSize(1);
        assertThat(traceStore.listBySession("userA", "win-llm-err").get(0).getTerminationReason())
                .isEqualTo(TerminationReason.LLM_ERROR);
    }
}
