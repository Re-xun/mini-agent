package com.miniagent.agent.service;

import com.miniagent.agent.api.exception.AgentException;
import com.miniagent.agent.api.model.dto.AgentChatRequest;
import com.miniagent.agent.api.model.dto.RuntimeConfigUpdateRequest;
import com.miniagent.agent.api.model.enums.AgentStatusEnum;
import com.miniagent.agent.api.model.vo.AgentChatResponse;
import com.miniagent.agent.api.model.vo.RuntimeConfigVo;
import com.miniagent.agent.api.model.vo.ToolDefinitionVo;
import com.miniagent.agent.core.config.AgentProperties;
import com.miniagent.agent.core.llm.LlmClientRouter;
import com.miniagent.agent.core.runtime.AgentRuntime;
import com.miniagent.agent.core.tool.ToolRegistry;
import com.miniagent.agent.core.trace.AgentTrace;
import com.miniagent.agent.core.trace.TraceStore;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Unified Agent service facade.
 */
@Service
public class AgentFacade {

    private static final Set<String> VALID_PROVIDERS = Set.of("auto", "mock", "openai");

    private final AgentRuntime agentRuntime;
    private final TraceStore traceStore;
    private final ToolRegistry toolRegistry;
    private final LlmClientRouter llmClientRouter;
    private final AgentProperties agentProperties;

    public AgentFacade(AgentRuntime agentRuntime,
                       TraceStore traceStore,
                       ToolRegistry toolRegistry,
                       LlmClientRouter llmClientRouter,
                       AgentProperties agentProperties) {
        this.agentRuntime = agentRuntime;
        this.traceStore = traceStore;
        this.toolRegistry = toolRegistry;
        this.llmClientRouter = llmClientRouter;
        this.agentProperties = agentProperties;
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
        info.put("llmMode", safeActiveMode());
        info.put("registeredToolCount", toolRegistry.listDefinitions().size());
        return info;
    }

    public RuntimeConfigVo getRuntimeConfig() {
        AgentProperties.Llm llm = agentProperties.getLlm();
        boolean hasKey = llm.getApiKey() != null && !llm.getApiKey().isBlank();
        return RuntimeConfigVo.builder()
                .provider(llm.getProvider())
                .activeMode(safeActiveMode())
                .baseUrl(llm.getBaseUrl())
                .model(llm.getModel())
                .apiKeyConfigured(hasKey)
                .maxIterations(agentProperties.getLoop().getMaxIterations())
                .maxRecentTurns(agentProperties.getContext().getMaxRecentTurns())
                .maxContextChars(agentProperties.getContext().getMaxContextChars())
                .compressionMode(agentProperties.getContext().getCompressionMode())
                .registeredToolCount(toolRegistry.listDefinitions().size())
                .build();
    }

    public RuntimeConfigVo updateRuntimeConfig(RuntimeConfigUpdateRequest req) {
        if (req == null) {
            throw new AgentException(AgentStatusEnum.ILLEGAL_ARGUMENTS, "配置参数不能为空");
        }
        AgentProperties.Llm llm = agentProperties.getLlm();
        if (req.getProvider() != null && !req.getProvider().isBlank()) {
            String p = req.getProvider().trim().toLowerCase();
            if (!VALID_PROVIDERS.contains(p)) {
                throw new AgentException(AgentStatusEnum.ILLEGAL_ARGUMENTS, "provider 仅支持 auto / mock / openai");
            }
            llm.setProvider(p);
        }
        if (req.getBaseUrl() != null && !req.getBaseUrl().isBlank()) {
            llm.setBaseUrl(req.getBaseUrl().trim());
        }
        if (req.getModel() != null && !req.getModel().isBlank()) {
            llm.setModel(req.getModel().trim());
        }
        if (Boolean.TRUE.equals(req.getClearApiKey())) {
            llm.setApiKey("");
        } else if (req.getApiKey() != null && !req.getApiKey().isBlank()) {
            llm.setApiKey(req.getApiKey().trim());
        }
        if (req.getMaxIterations() != null) {
            int maxIter = req.getMaxIterations();
            if (maxIter < 1 || maxIter > 20) {
                throw new AgentException(AgentStatusEnum.ILLEGAL_ARGUMENTS, "maxIterations 范围应为 1~20");
            }
            agentProperties.getLoop().setMaxIterations(maxIter);
        }
        if (req.getMaxRecentTurns() != null) {
            int recent = req.getMaxRecentTurns();
            if (recent < 1 || recent > 50) {
                throw new AgentException(AgentStatusEnum.ILLEGAL_ARGUMENTS, "maxRecentTurns 范围应为 1~50");
            }
            agentProperties.getContext().setMaxRecentTurns(recent);
        }
        return getRuntimeConfig();
    }

    private String safeActiveMode() {
        try {
            return llmClientRouter.activeModeDescription();
        } catch (AgentException ae) {
            return "openai (未配置 LLM_API_KEY)";
        }
    }
}
