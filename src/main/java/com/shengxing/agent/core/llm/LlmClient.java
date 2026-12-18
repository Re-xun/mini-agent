package com.shengxing.agent.core.llm;

/**
 * Provider-agnostic LLM client interface.
 */
public interface LlmClient {

    String providerName();

    LlmResponse chat(LlmRequest request);
}
