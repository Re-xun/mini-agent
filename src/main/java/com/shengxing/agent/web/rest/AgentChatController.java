package com.shengxing.agent.web.rest;

import com.shengxing.agent.api.model.dto.AgentChatRequest;
import com.shengxing.agent.api.model.dto.RuntimeConfigUpdateRequest;
import com.shengxing.agent.api.model.vo.AgentChatResponse;
import com.shengxing.agent.api.model.vo.ResVo;
import com.shengxing.agent.api.model.vo.RuntimeConfigVo;
import com.shengxing.agent.api.model.vo.ToolDefinitionVo;
import com.shengxing.agent.core.trace.AgentTrace;
import com.shengxing.agent.service.AgentFacade;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * REST endpoints for chatting with the Agent Runtime and inspecting traces/tools.
 */
@RestController
@RequestMapping("/api/agent")
public class AgentChatController {

    private final AgentFacade agentFacade;

    public AgentChatController(AgentFacade agentFacade) {
        this.agentFacade = agentFacade;
    }

    @PostMapping("/chat")
    public ResVo<AgentChatResponse> chat(@RequestBody AgentChatRequest request) {
        return ResVo.ok(agentFacade.chat(request));
    }

    @GetMapping("/traces/{traceId}")
    public ResVo<AgentTrace> getTrace(@PathVariable("traceId") String traceId) {
        return ResVo.ok(agentFacade.getTrace(traceId));
    }

    @GetMapping("/sessions/{sessionId}/traces")
    public ResVo<List<AgentTrace>> listSessionTraces(@PathVariable("sessionId") String sessionId,
                                                     @RequestParam("userId") String userId) {
        return ResVo.ok(agentFacade.listSessionTraces(userId, sessionId));
    }

    @GetMapping("/tools")
    public ResVo<List<ToolDefinitionVo>> listTools() {
        return ResVo.ok(agentFacade.listTools());
    }

    @GetMapping("/health")
    public ResVo<Map<String, Object>> health() {
        return ResVo.ok(agentFacade.healthInfo());
    }

    @GetMapping("/config")
    public ResVo<RuntimeConfigVo> getRuntimeConfig() {
        return ResVo.ok(agentFacade.getRuntimeConfig());
    }

    @PostMapping("/config/runtime")
    public ResVo<RuntimeConfigVo> updateRuntimeConfig(@RequestBody RuntimeConfigUpdateRequest request) {
        return ResVo.ok(agentFacade.updateRuntimeConfig(request));
    }
}
