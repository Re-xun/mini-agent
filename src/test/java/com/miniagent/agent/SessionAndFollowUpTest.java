package com.miniagent.agent;

import com.miniagent.agent.api.exception.AgentException;
import com.miniagent.agent.api.model.enums.AgentStatusEnum;
import com.miniagent.agent.api.model.vo.AgentChatResponse;
import com.miniagent.agent.core.config.AgentProperties;
import com.miniagent.agent.core.context.ContextCompressor;
import com.miniagent.agent.core.context.ContextManager;
import com.miniagent.agent.core.llm.LlmMessage;
import com.miniagent.agent.core.llm.LlmRequest;
import com.miniagent.agent.core.memory.MemoryManager;
import com.miniagent.agent.core.parser.LlmOutputParser;
import com.miniagent.agent.core.runtime.AgentRuntime;
import com.miniagent.agent.core.session.AgentSession;
import com.miniagent.agent.core.session.InMemorySessionStore;
import com.miniagent.agent.core.tool.ToolRegistry;
import com.miniagent.agent.core.trace.TraceStore;
import com.miniagent.agent.service.SessionService;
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
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SessionAndFollowUpTest {

    private AgentProperties properties;
    private InMemorySessionStore sessionStore;
    private TodoStore todoStore;
    private TraceStore traceStore;
    private ScriptedLlmClient scriptedLlm;
    private AgentRuntime runtime;
    private SessionService sessionService;

    @BeforeEach
    void setUp() {
        properties = new AgentProperties();
        sessionStore = new InMemorySessionStore();
        todoStore = new TodoStore();
        traceStore = new TraceStore();
        ToolRegistry toolRegistry = new ToolRegistry(List.of(
                new CalculatorTool(),
                new SearchTool(),
                new WeatherTool(),
                new TodoTool(todoStore),
                new ReadDocsTool()
        ));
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
        sessionService = new SessionService(sessionStore, todoStore, traceStore);
    }

    @Test
    void shouldIsolateWindow1AndWindow2ForSameUserAndSupportBothFollowUpTypes() {
        // Window 1 Turn 1: 查天气记待办
        scriptedLlm.enqueueNativeToolCall("查询北京明天天气", "weather", Map.of("city", "北京", "day", "tomorrow"));
        scriptedLlm.enqueueNativeToolCall("天气有阵雨，记录带伞待办", "todo", Map.of("action", "add", "title", "明天北京带伞"));
        scriptedLlm.enqueueDirectAnswer("汇总天气与待办", "北京明天小雨转阵雨（12°C ~ 20°C），已记录待办：明天北京带伞。");

        AgentChatResponse w1t1 = runtime.runTurn("userA", "window-1", "帮我查一下北京明天天气，并记一个带伞待办");
        assertThat(w1t1.getAnswer()).contains("12°C ~ 20°C").contains("明天北京带伞");

        // Window 2 Turn 1: 写周报记待办 (same userA, independent window-2)
        scriptedLlm.enqueueNativeToolCall("先读周报规范", "read_docs", Map.of("action", "read", "docId", "weekly-report-guide"));
        scriptedLlm.enqueueNativeToolCall("记录周报待办", "todo", Map.of("action", "add", "title", "周五17:30前提交研发周报"));
        scriptedLlm.enqueueDirectAnswer("汇总周报规范与待办", "已读取周报规范，并记录待办：周五17:30前提交研发周报。");

        AgentChatResponse w2t1 = runtime.runTurn("userA", "window-2", "帮我写周报并记一个提交周报的待办");
        assertThat(w2t1.getAnswer()).contains("周五17:30前提交研发周报");

        // Verify Window 2 prompt did NOT see Window 1 weather/umbrella history
        LlmRequest w2Request = scriptedLlm.getRecordedRequests().get(3);
        String w2MessagesText = w2Request.getMessages().stream().map(LlmMessage::getContent).reduce("", (a, b) -> a + "\n" + b);
        assertThat(w2MessagesText).doesNotContain("明天北京带伞").doesNotContain("12°C ~ 20°C");

        // Window 1 Turn 2: Pure conversation follow-up (no tools)
        scriptedLlm.enqueueDirectAnswer("历史与记忆中已有北京明天温度与建议", "刚才查询北京明天 12°C ~ 20°C，建议穿防风外套。");
        AgentChatResponse w1t2 = runtime.runTurn("userA", "window-1", "刚说的温度是多少？适合穿什么？");
        assertThat(w1t2.getToolCallCount()).isZero();
        assertThat(w1t2.getAnswer()).contains("12°C ~ 20°C");

        LlmRequest w1t2Req = scriptedLlm.lastRequest();
        String w1t2Text = w1t2Req.getMessages().stream().map(LlmMessage::getContent).reduce("", (a, b) -> a + "\n" + b);
        assertThat(w1t2Text).contains("12°C ~ 20°C").doesNotContain("周五17:30前提交研发周报");

        // Window 1 Turn 3: Tool-assisted follow-up (calculator + todo list)
        scriptedLlm.enqueueNativeToolCall("计算买2把伞花费", "calculator", Map.of("expression", "2 * 39.5"));
        scriptedLlm.enqueueNativeToolCall("列出窗口1所有待办", "todo", Map.of("action", "list"));
        scriptedLlm.enqueueDirectAnswer("汇总计算和待办", "2把伞共79元；窗口1待办仅含「明天北京带伞」。");

        AgentChatResponse w1t3 = runtime.runTurn("userA", "window-1", "再算下买2把39.5元的伞多少钱，并列出我的待办");
        assertThat(w1t3.getToolCallCount()).isEqualTo(2);
        assertThat(w1t3.getAnswer()).contains("79");

        // Verify TodoStore strict isolation between Window 1 and Window 2
        assertThat(todoStore.list("userA", "window-1")).hasSize(1);
        assertThat(todoStore.list("userA", "window-1").get(0).getTitle()).isEqualTo("明天北京带伞");
        assertThat(todoStore.list("userA", "window-2")).hasSize(1);
        assertThat(todoStore.list("userA", "window-2").get(0).getTitle()).isEqualTo("周五17:30前提交研发周报");

        // Switch back to Window 2 Turn 2: continues smoothly without seeing Window 1
        scriptedLlm.enqueueDirectAnswer("基于窗口2历史回答", "你在这个窗口的待办是周五17:30前提交研发周报。");
        AgentChatResponse w2t2 = runtime.runTurn("userA", "window-2", "提醒我一下我这边的待办截止时间");
        assertThat(w2t2.getAnswer()).contains("周五17:30前");
        LlmRequest w2t2Req = scriptedLlm.lastRequest();
        String w2t2NonStaticText = w2t2Req.getMessages().stream()
                .skip(1)
                .map(LlmMessage::getContent)
                .reduce("", (a, b) -> a + "\n" + b);
        assertThat(w2t2NonStaticText).contains("研发周报").doesNotContain("明天北京带伞").doesNotContain("79元");
    }

    @Test
    void shouldHandleConcurrentRequestsAcrossWindowsSafely() throws Exception {
        AgentRuntime mockModeRuntime = new AgentRuntime(
                properties,
                sessionStore,
                new ToolRegistry(List.of(new CalculatorTool(), new WeatherTool(), new TodoTool(todoStore))),
                new com.miniagent.agent.core.llm.MockRuleLlmClient(),
                new LlmOutputParser(),
                new ContextManager(properties),
                new ContextCompressor(properties),
                new MemoryManager(properties),
                traceStore
        );

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<AgentChatResponse> task1 = () -> mockModeRuntime.runTurn("userA", "concurrent-1", "查北京明天天气并记待办");
            Callable<AgentChatResponse> task2 = () -> mockModeRuntime.runTurn("userA", "concurrent-2", "计算 15 * 4");
            List<Future<AgentChatResponse>> futures = pool.invokeAll(List.of(task1, task2));
            AgentChatResponse r1 = futures.get(0).get();
            AgentChatResponse r2 = futures.get(1).get();

            assertThat(r1.getAnswer()).contains("北京");
            assertThat(r2.getAnswer()).contains("60");
            AgentSession s1 = sessionStore.find("userA", "concurrent-1").orElseThrow();
            AgentSession s2 = sessionStore.find("userA", "concurrent-2").orElseThrow();
            assertThat(s1.getTurns()).hasSize(1);
            assertThat(s2.getTurns()).hasSize(1);
            assertThat(todoStore.list("userA", "concurrent-1")).hasSize(1);
            assertThat(todoStore.list("userA", "concurrent-2")).isEmpty();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void shouldDenyCrossUserAccessToExistingSessionId() {
        sessionService.createSession("userA", "private-win", "UserA Window");

        assertThatThrownBy(() -> sessionService.getSessionDetail("userB", "private-win"))
                .isInstanceOf(AgentException.class)
                .extracting(e -> ((AgentException) e).getStatusEnum())
                .isEqualTo(AgentStatusEnum.SESSION_ACCESS_DENIED);

        assertThatThrownBy(() -> runtime.runTurn("userB", "private-win", "偷看历史"))
                .isInstanceOf(AgentException.class)
                .extracting(e -> ((AgentException) e).getStatusEnum())
                .isEqualTo(AgentStatusEnum.SESSION_ACCESS_DENIED);
    }
}
