package com.miniagent.agent;

import com.miniagent.agent.api.model.enums.MemoryType;
import com.miniagent.agent.api.model.vo.AgentChatResponse;
import com.miniagent.agent.core.config.AgentProperties;
import com.miniagent.agent.core.context.ContextCompressor;
import com.miniagent.agent.core.context.ContextManager;
import com.miniagent.agent.core.llm.LlmMessage;
import com.miniagent.agent.core.llm.LlmRequest;
import com.miniagent.agent.core.memory.MemoryEntry;
import com.miniagent.agent.core.memory.MemoryManager;
import com.miniagent.agent.core.memory.MemoryRecallResult;
import com.miniagent.agent.core.parser.LlmOutputParser;
import com.miniagent.agent.core.runtime.AgentRuntime;
import com.miniagent.agent.core.session.AgentSession;
import com.miniagent.agent.core.session.ConversationTurn;
import com.miniagent.agent.core.session.InMemorySessionStore;
import com.miniagent.agent.core.tool.ToolRegistry;
import com.miniagent.agent.core.trace.TraceStore;
import com.miniagent.agent.service.tool.CalculatorTool;
import com.miniagent.agent.service.tool.TodoStore;
import com.miniagent.agent.service.tool.TodoTool;
import com.miniagent.agent.service.tool.WeatherTool;
import com.miniagent.agent.testsupport.ScriptedLlmClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ContextCompressionAndMemoryTest {

    private AgentProperties properties;
    private InMemorySessionStore sessionStore;
    private MemoryManager memoryManager;
    private ContextCompressor contextCompressor;
    private ContextManager contextManager;
    private ScriptedLlmClient scriptedLlm;
    private AgentRuntime runtime;

    @BeforeEach
    void setUp() {
        properties = new AgentProperties();
        properties.getContext().setMaxRecentTurns(4);
        properties.getContext().setKeepRecentTurnsAfterCompression(2);
        properties.getContext().setMaxSummaryChars(500);
        properties.getMemory().setMaxRecallItems(3);
        properties.getMemory().setMaxMemoryChars(400);

        sessionStore = new InMemorySessionStore();
        memoryManager = new MemoryManager(properties);
        contextCompressor = new ContextCompressor(properties);
        contextManager = new ContextManager(properties);
        scriptedLlm = new ScriptedLlmClient();
        ToolRegistry registry = new ToolRegistry(List.of(
                new CalculatorTool(),
                new WeatherTool(),
                new TodoTool(new TodoStore())
        ));
        runtime = new AgentRuntime(
                properties,
                sessionStore,
                registry,
                scriptedLlm,
                new LlmOutputParser(),
                contextManager,
                contextCompressor,
                memoryManager,
                new TraceStore()
        );
    }

    @Test
    void shouldIncludeToolDigestsButExcludeStaleThoughtsInSubsequentTurns() {
        scriptedLlm.enqueueNativeToolCall("SECRET_INTERNAL_THOUGHT_DO_NOT_LEAK", "calculator", Map.of("expression", "6 * 7"));
        scriptedLlm.enqueueDirectAnswer("FINAL_THOUGHT_ALSO_PRIVATE", "6 * 7 = 42。");

        runtime.runTurn("userA", "win-ctx", "帮我算 6 * 7");

        scriptedLlm.enqueueDirectAnswer("第二轮", "上一轮结果是 42。");
        runtime.runTurn("userA", "win-ctx", "刚才的结果是多少？");

        LlmRequest secondTurnReq = scriptedLlm.lastRequest();
        String joined = secondTurnReq.getMessages().stream()
                .map(m -> m.getRole() + ":" + m.getContent())
                .reduce("", (a, b) -> a + "\n" + b);

        assertThat(joined).contains("工具调用摘要").contains("calculator");
        assertThat(joined).doesNotContain("SECRET_INTERNAL_THOUGHT_DO_NOT_LEAK");
        assertThat(joined).doesNotContain("FINAL_THOUGHT_ALSO_PRIVATE");
    }

    @Test
    void shouldTriggerRollingCompressionAndPreserveSummaryWithinCharBudget() {
        for (int i = 1; i <= 5; i++) {
            scriptedLlm.enqueueDirectAnswer("thought-" + i, "第" + i + "轮答复：完成项目事项 #" + i);
            AgentChatResponse resp = runtime.runTurn("userA", "win-compress", "请记录第" + i + "轮工作内容");
            if (i == 5) {
                assertThat(resp.getContextStats().isCompressionTriggered()).isTrue();
            }
        }

        AgentSession session = sessionStore.find("userA", "win-compress").orElseThrow();
        assertThat(session.getCompressedUpToTurnIndex()).isEqualTo(3);
        assertThat(session.getCompressedSummary()).isNotBlank();
        assertThat(session.getCompressedSummary().length()).isLessThanOrEqualTo(properties.getContext().getMaxSummaryChars());
        assertThat(session.getCompressedSummary()).contains("第1轮").contains("第2轮").contains("第3轮");

        // Turn 6 verifies compressed summary is injected as system dynamic block and only 2 recent turns are verbatim
        scriptedLlm.enqueueDirectAnswer("t6", "收到第6轮。");
        AgentChatResponse r6 = runtime.runTurn("userA", "win-compress", "第6轮继续");
        assertThat(r6.getContextStats().isCompressedSummaryUsed()).isTrue();
        assertThat(r6.getContextStats().getHistoryTurnsIncluded()).isEqualTo(2);

        LlmRequest r6Req = scriptedLlm.lastRequest();
        assertThat(r6Req.getMessages().get(0).getRole()).isEqualTo("system");
        assertThat(r6Req.getMessages().get(1).getRole()).isEqualTo("system");
        assertThat(r6Req.getMessages().get(1).getContent()).contains("[历史对话摘要]");
    }

    @Test
    void shouldRecallMemoriesPreTurnAndPlaceAfterStaticSystemPromptAndBeforeRecentTurns() {
        // Turn 1: explicit preference + weather tool -> extracts 2 memories post-turn
        scriptedLlm.enqueueNativeToolCall("查天气", "weather", Map.of("city", "北京", "day", "tomorrow"));
        scriptedLlm.enqueueDirectAnswer("回复", "北京明天小雨转阵雨，请带伞。");
        runtime.runTurn("userA", "win-mem", "请记住我偏好简洁回答，顺便查一下北京明天天气");

        AgentSession session = sessionStore.find("userA", "win-mem").orElseThrow();
        assertThat(session.getMemories()).hasSizeGreaterThanOrEqualTo(2);

        // Turn 2: asks about umbrella/temperature -> pre-turn recall injects memory into system[1]
        scriptedLlm.enqueueDirectAnswer("基于召回记忆回复", "明天北京有阵雨，需要带伞。");
        AgentChatResponse r2 = runtime.runTurn("userA", "win-mem", "北京明天下雨需要带伞吗？");

        assertThat(r2.getContextStats().getRecalledMemoryCount()).isGreaterThanOrEqualTo(1);
        assertThat(r2.getContextStats().getRecalledMemoryKeys()).contains("weather:北京");

        List<LlmMessage> msgs = scriptedLlm.lastRequest().getMessages();
        assertThat(msgs.get(0).getRole()).isEqualTo("system");
        assertThat(msgs.get(0).getContent()).contains("工作原则");
        assertThat(msgs.get(1).getRole()).isEqualTo("system");
        assertThat(msgs.get(1).getContent()).contains("[召回的会话记忆]").contains("北京");
        assertThat(msgs.get(2).getRole()).isEqualTo("user"); // recent turn 1 user input
        assertThat(msgs.get(msgs.size() - 1).getRole()).isEqualTo("user"); // current turn user input
    }

    @Test
    void shouldUpsertDeduplicatedMemoryAndRespectTopKRecallCap() {
        AgentSession session = sessionStore.createOrGet("userA", "win-upsert", "Test");
        long t0 = System.currentTimeMillis();
        memoryManager.upsertMemory(session, MemoryType.TOOL_STATE, "weather:北京", "北京今天晴", 0.85, t0);
        memoryManager.upsertMemory(session, MemoryType.TOOL_STATE, "weather:北京", "北京明天阵雨", 0.85, t0 + 100);
        memoryManager.upsertMemory(session, MemoryType.TOOL_STATE, "todo:T1", "带伞", 0.90, t0 + 200);
        memoryManager.upsertMemory(session, MemoryType.WORKING_FACT, "calc:latest", "2*39.5=79", 0.70, t0 + 300);
        memoryManager.upsertMemory(session, MemoryType.USER_PREFERENCE, "pref:user", "偏好简洁输出", 0.95, t0 + 400);

        // Upsert on same (type, key) should update in place, leaving 4 entries total
        assertThat(session.getMemories()).hasSize(4);
        MemoryEntry bj = session.getMemories().stream()
                .filter(m -> "weather:北京".equals(m.getKey()))
                .findFirst().orElseThrow();
        assertThat(bj.getContent()).isEqualTo("北京明天阵雨");

        // Recall respects maxRecallItems=3
        MemoryRecallResult recall = memoryManager.recallForTurn(session, "北京明天天气和待办");
        assertThat(recall.getRecalledEntries()).hasSize(3);
        assertThat(recall.getRecalledEntries()).extracting(MemoryEntry::getKey).contains("weather:北京", "todo:T1");
        assertThat(bj.getAccessCount()).isEqualTo(1);

        // Post-turn extraction from ConversationTurn works standalone too
        ConversationTurn turn = ConversationTurn.builder()
                .turnIndex(1)
                .userInput("记住以后都用要点列出")
                .assistantAnswer("好的")
                .build();
        memoryManager.extractAndStorePostTurn(session, turn);
        assertThat(session.getMemories().stream().anyMatch(m -> "pref:user".equals(m.getKey()) && m.getContent().contains("要点列出"))).isTrue();
    }
}
