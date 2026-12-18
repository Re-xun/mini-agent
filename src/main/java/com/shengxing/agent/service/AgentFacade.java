package com.shengxing.agent.service;

import com.shengxing.agent.api.exception.AgentException;
import com.shengxing.agent.api.model.dto.AgentChatRequest;
import com.shengxing.agent.api.model.enums.AgentStatusEnum;
import com.shengxing.agent.api.model.vo.AgentChatResponse;
import com.shengxing.agent.api.model.vo.ToolDefinitionVo;
import com.shengxing.agent.core.llm.LlmClientRouter;
import com.shengxing.agent.core.runtime.AgentRuntime;
import com.shengxing.agent.core.tool.ToolRegistry;
import com.shengxing.agent.core.trace.AgentTrace;
import com.shengxing.agent.core.trace.TraceStore;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Unified Agent service facade (modeled after PaiCoding's ChatFacade).
 */
@Service
public class AgentFacade {

    private final AgentRuntime agentRuntime;
    private final TraceStore traceStore;
    private final ToolRegistry toolRegistry;
    private final LlmClientRouter llmClientRouter;

    public AgentFacade(AgentRuntime agentRuntime,
                       TraceStore traceStore,
                       ToolRegistry toolRegistry,
                       LlmClientRouter llmClientRouter) {
        this.agentRuntime = agentRuntime;
        this.traceStore = traceStore;
        this.toolRegistry = toolRegistry;
        this.llmClientRouter = llmClientRouter;
    }

    public AgentChatResponse chat(AgentChatRequest request) {
        if (request == null) {
            throw new AgentException(AgentStatusEnum.ILLEGAL_ARGUMENTS, "请求体不能为空");
        }
        return agentRuntime.runTurn(request.getUserId(), request.getSessionId(), request.getMessage());
    }

    public AgentTrace getTrace(String traceId) {
        if (traceId == null || traceId.isBlank()) {
            throw new AgentException(AgentStatusEnum.ILLEGAL_ARGUMENTS, "traceId 不能为空");
        }
        return traceStore.findByTraceId(traceId.trim())
                .orElseThrow(() -> new AgentException(AgentStatusEnum.ILLEGAL_ARGUMENTS, "未找到 traceId=" + traceId));
    }

    public List<AgentTrace> listSessionTraces(String userId, String sessionId) {
        if (userId == null || userId.isBlank() || sessionId == null || sessionId.isBlank()) {
            throw new AgentException(AgentStatusEnum.ILLEGAL_ARGUMENTS, "userId 和 sessionId 不能为空");
        }
        return traceStore.listBySession(userId.trim(), sessionId.trim());
    }

    public List<ToolDefinitionVo> listTools() {
        return toolRegistry.listDefinitions().stream()
                .map(def -> ToolDefinitionVo.builder()
                        .name(def.getName())
                        .description(def.getDescription())
                        .parametersSchema(def.getParameters())
                        .build())
                .collect(Collectors.toList());
    }

    public Map<String, Object> healthInfo() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("status", "UP");
        info.put("llmMode", llmClientRouter.activeModeDescription());
        info.put("registeredToolCount", toolRegistry.listDefinitions().size());
        return info;
    }
}
