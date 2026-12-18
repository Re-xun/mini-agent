package com.miniagent.agent;

import com.miniagent.agent.core.llm.LlmResponse;
import com.miniagent.agent.core.llm.ToolCallRequest;
import com.miniagent.agent.core.parser.LlmOutputParser;
import com.miniagent.agent.core.parser.ParsedLlmDecision;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LlmOutputParserTest {

    private final LlmOutputParser parser = new LlmOutputParser();

    @Test
    void shouldParseNativeToolCallsAndReasoningContent() {
        LlmResponse response = LlmResponse.builder()
                .reasoningContent("先查询北京明天天气")
                .nativeToolCalls(List.of(
                        ToolCallRequest.builder()
                                .id("call_123")
                                .name("weather")
                                .argumentsJson("{\"city\":\"北京\",\"day\":\"tomorrow\"}")
                                .build()
                ))
                .build();

        ParsedLlmDecision decision = parser.parse(response);
        assertThat(decision.getDecisionType()).isEqualTo(ParsedLlmDecision.DecisionType.TOOL_CALL);
        assertThat(decision.getThought()).isEqualTo("先查询北京明天天气");
        assertThat(decision.getToolCalls()).hasSize(1);
        assertThat(decision.getToolCalls().get(0).getName()).isEqualTo("weather");
        assertThat(decision.getToolCalls().get(0).getArguments())
                .containsEntry("city", "北京")
                .containsEntry("day", "tomorrow");
    }

    @Test
    void shouldParseFencedJsonActionAndFinalAnswer() {
        LlmResponse toolResp = LlmResponse.builder()
                .rawContent("""
                        ```json
                        {
                          "thought": "计算总金额",
                          "action": "calculator",
                          "action_input": {"expression": "2 * 39.5"}
                        }
                        ```
                        """)
                .build();
        ParsedLlmDecision toolDecision = parser.parse(toolResp);
        assertThat(toolDecision.getDecisionType()).isEqualTo(ParsedLlmDecision.DecisionType.TOOL_CALL);
        assertThat(toolDecision.getThought()).isEqualTo("计算总金额");
        assertThat(toolDecision.getToolCalls().get(0).getName()).isEqualTo("calculator");
        assertThat(toolDecision.getToolCalls().get(0).getArguments()).containsEntry("expression", "2 * 39.5");

        LlmResponse finalResp = LlmResponse.builder()
                .rawContent("{\"thought\":\"已有全部结果\",\"final_answer\":\"一共需要 79 元。\"}")
                .build();
        ParsedLlmDecision finalDecision = parser.parse(finalResp);
        assertThat(finalDecision.getDecisionType()).isEqualTo(ParsedLlmDecision.DecisionType.FINAL_ANSWER);
        assertThat(finalDecision.getThought()).isEqualTo("已有全部结果");
        assertThat(finalDecision.getFinalAnswer()).isEqualTo("一共需要 79 元。");
    }

    @Test
    void shouldParseReactTextFormat() {
        LlmResponse reactTool = LlmResponse.builder()
                .rawContent("""
                        Thought: 需要查询知识库里的周报要点
                        Action: search
                        Action Input: {"query": "周报", "topK": 2}
                        """)
                .build();
        ParsedLlmDecision d1 = parser.parse(reactTool);
        assertThat(d1.getDecisionType()).isEqualTo(ParsedLlmDecision.DecisionType.TOOL_CALL);
        assertThat(d1.getThought()).isEqualTo("需要查询知识库里的周报要点");
        assertThat(d1.getToolCalls().get(0).getName()).isEqualTo("search");

        LlmResponse reactFinal = LlmResponse.builder()
                .rawContent("""
                        Thought: 已经汇总完规范
                        Final Answer: 周报需包含本周交付、问题结论与下周计划。
                        """)
                .build();
        ParsedLlmDecision d2 = parser.parse(reactFinal);
        assertThat(d2.getDecisionType()).isEqualTo(ParsedLlmDecision.DecisionType.FINAL_ANSWER);
        assertThat(d2.getThought()).isEqualTo("已经汇总完规范");
        assertThat(d2.getFinalAnswer()).contains("本周交付");
    }

    @Test
    void shouldExtractAndStripThoughtTagFromPlainText() {
        LlmResponse resp = LlmResponse.builder()
                .rawContent("<thought>简单问候无需调用工具</thought>你好！请问有什么可以帮你？")
                .build();
        ParsedLlmDecision decision = parser.parse(resp);
        assertThat(decision.getDecisionType()).isEqualTo(ParsedLlmDecision.DecisionType.FINAL_ANSWER);
        assertThat(decision.getThought()).isEqualTo("简单问候无需调用工具");
        assertThat(decision.getFinalAnswer()).isEqualTo("你好！请问有什么可以帮你？");
    }

    @Test
    void shouldReturnParseErrorOnMalformedJsonOrEmptyOutput() {
        ParsedLlmDecision empty = parser.parse(LlmResponse.builder().rawContent("   ").build());
        assertThat(empty.getDecisionType()).isEqualTo(ParsedLlmDecision.DecisionType.PARSE_ERROR);

        ParsedLlmDecision malformedToolArgs = parser.parse(LlmResponse.builder()
                .nativeToolCalls(List.of(ToolCallRequest.builder()
                        .id("call_bad")
                        .name("calculator")
                        .argumentsJson("{not-valid-json")
                        .build()))
                .build());
        assertThat(malformedToolArgs.getDecisionType()).isEqualTo(ParsedLlmDecision.DecisionType.PARSE_ERROR);
        assertThat(malformedToolArgs.getParseError()).contains("JSON 解析失败");
    }
}
