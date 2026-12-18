package com.shengxing.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.shengxing.agent.core.util.JsonUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"agent.llm.provider=mock"})
@AutoConfigureMockMvc
class AgentRestApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void shouldExposeHealthAndRegisteredTools() throws Exception {
        mockMvc.perform(get("/api/agent/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status.code").value(0))
                .andExpect(jsonPath("$.result.status").value("UP"))
                .andExpect(jsonPath("$.result.registeredToolCount").value(5));

        mockMvc.perform(get("/api/agent/tools"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status.code").value(0))
                .andExpect(jsonPath("$.result.length()").value(5));
    }

    @Test
    void shouldSupportFullMultiWindowLifecycleChatTraceAndFollowUp() throws Exception {
        // 1. Create Window 1 & Window 2 for userA
        mockMvc.perform(post("/api/agent/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonUtil.toStr(Map.of("userId", "apiUserA", "sessionId", "w1", "title", "查天气记待办"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.sessionId").value("w1"));

        mockMvc.perform(post("/api/agent/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonUtil.toStr(Map.of("userId", "apiUserA", "sessionId", "w2", "title", "写周报记待办"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.sessionId").value("w2"));

        // 2. Chat in Window 1 (weather + todo)
        MvcResult w1Chat = mockMvc.perform(post("/api/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonUtil.toStr(Map.of(
                                "userId", "apiUserA",
                                "sessionId", "w1",
                                "message", "查一下北京明天天气，并帮我记一个带伞待办"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status.code").value(0))
                .andExpect(jsonPath("$.result.toolCallCount").value(2))
                .andReturn();

        JsonNode w1Json = JsonUtil.toNode(w1Chat.getResponse().getContentAsString());
        String w1TraceId = w1Json.path("result").path("traceId").asText();
        assertThat(w1Json.path("result").path("answer").asText()).contains("北京").contains("阵雨");

        // 3. Query Trace by traceId
        mockMvc.perform(get("/api/agent/traces/{traceId}", w1TraceId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.traceId").value(w1TraceId))
                .andExpect(jsonPath("$.result.toolCallCount").value(2));

        // 4. Chat in Window 2 (weekly report docs + todo)
        mockMvc.perform(post("/api/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonUtil.toStr(Map.of(
                                "userId", "apiUserA",
                                "sessionId", "w2",
                                "message", "帮我读取周报规范文档，并记一个周五前提交周报的待办"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.toolCallCount").value(2));

        // 5. Verify Window 1 and Window 2 details have isolated todos and turns
        MvcResult w1Detail = mockMvc.perform(get("/api/agent/sessions/w1").param("userId", "apiUserA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.todos.length()").value(1))
                .andReturn();
        assertThat(w1Detail.getResponse().getContentAsString()).contains("北京").doesNotContain("周报");

        MvcResult w2Detail = mockMvc.perform(get("/api/agent/sessions/w2").param("userId", "apiUserA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.todos.length()").value(1))
                .andReturn();
        assertThat(w2Detail.getResponse().getContentAsString()).contains("周报").doesNotContain("北京");

        // 6. Rename and delete Window 2
        mockMvc.perform(patch("/api/agent/sessions/w2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonUtil.toStr(Map.of("userId", "apiUserA", "title", "周报工作窗口"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.title").value("周报工作窗口"));

        mockMvc.perform(delete("/api/agent/sessions/w2").param("userId", "apiUserA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value(true));
    }

    @Test
    void shouldReturnStructuredErrorResponsesForInvalidInputAndAccessDenial() throws Exception {
        mockMvc.perform(post("/api/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonUtil.toStr(Map.of("userId", "", "sessionId", "s1", "message", "hi"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status.code").value(100_400_001));

        mockMvc.perform(post("/api/agent/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonUtil.toStr(Map.of("userId", "ownerA", "sessionId", "shared-id-check", "title", "Private"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/agent/sessions/shared-id-check").param("userId", "intruderB"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status.code").value(200_403_001));
    }

    @Test
    void shouldServeWebUiAndSupportRuntimeConfigTodosAndManualCompression() throws Exception {
        // 1. Verify root / forwards to static index.html
        MvcResult indexRes = mockMvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(indexRes.getResponse().getContentAsString()).contains("Shengxing Agent");

        // 2. Verify GET /api/agent/config never exposes raw apiKey
        MvcResult cfgRes = mockMvc.perform(get("/api/agent/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.apiKeyConfigured").value(false))
                .andExpect(jsonPath("$.result.maxIterations").value(8))
                .andReturn();
        assertThat(cfgRes.getResponse().getContentAsString()).doesNotContain("\"apiKey\":");

        // 3. Update runtime maxIterations and restore
        mockMvc.perform(post("/api/agent/config/runtime")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonUtil.toStr(Map.of("maxIterations", 10))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.maxIterations").value(10));

        mockMvc.perform(post("/api/agent/config/runtime")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonUtil.toStr(Map.of("maxIterations", 8))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.maxIterations").value(8));

        // 4. Create session, run 2 turns, toggle & delete todo, and manually compress
        mockMvc.perform(post("/api/agent/sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonUtil.toStr(Map.of("userId", "webUser", "sessionId", "web-win", "title", "Web Test"))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonUtil.toStr(Map.of(
                                "userId", "webUser",
                                "sessionId", "web-win",
                                "message", "查一下北京明天天气，并帮我记一个带伞待办"
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/agent/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JsonUtil.toStr(Map.of(
                                "userId", "webUser",
                                "sessionId", "web-win",
                                "message", "计算 2 * 39.5"
                        ))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/agent/sessions/web-win/todos/T1/toggle").param("userId", "webUser"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.completed").value(true));

        mockMvc.perform(post("/api/agent/sessions/web-win/compress").param("userId", "webUser"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.compressedUpToTurnIndex").value(1))
                .andExpect(jsonPath("$.result.compressedSummary").isNotEmpty());

        mockMvc.perform(delete("/api/agent/sessions/web-win/todos/T1").param("userId", "webUser"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value(true));
    }
}
