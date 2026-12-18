package com.shengxing.agent.core.llm;

import com.shengxing.agent.api.exception.AgentException;
import com.shengxing.agent.api.model.enums.AgentStatusEnum;
import com.shengxing.agent.core.config.AgentProperties;
import org.springframework.stereotype.Component;

/**
 * Selects the active LlmClient based on agent.llm.provider (auto | openai | mock).
 */
@Component
public class LlmClientRouter {

    private final AgentProperties properties;
    private final OpenAiCompatibleLlmClient openAiClient;
    private final MockRuleLlmClient mockClient;

    public LlmClientRouter(AgentProperties properties,
                           OpenAiCompatibleLlmClient openAiClient,
                           MockRuleLlmClient mockClient) {
        this.properties = properties;
        this.openAiClient = openAiClient;
        this.mockClient = mockClient;
    }

    public LlmClient activeClient() {
        String provider = properties.getLlm().getProvider();
        String apiKey = properties.getLlm().getApiKey();
        boolean hasKey = apiKey != null && !apiKey.isBlank();

        if ("mock".equalsIgnoreCase(provider)) {
            return mockClient;
        }
        if ("openai".equalsIgnoreCase(provider)) {
            if (!hasKey) {
                throw new AgentException(AgentStatusEnum.LLM_API_KEY_MISSING,
                        "agent.llm.provider=openai 但未设置 LLM_API_KEY");
            }
            return openAiClient;
        }
        // auto mode
        return hasKey ? openAiClient : mockClient;
    }

    public String activeModeDescription() {
        LlmClient client = activeClient();
        if (client == openAiClient) {
            return "openai-compatible (model=" + properties.getLlm().getModel() + ")";
        }
        return "mock-rule (no external LLM_API_KEY required)";
    }
}
