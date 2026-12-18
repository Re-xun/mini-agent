package com.shengxing.agent.testsupport;

import com.shengxing.agent.core.llm.LlmClient;
import com.shengxing.agent.core.llm.LlmMessage;
import com.shengxing.agent.core.llm.LlmRequest;
import com.shengxing.agent.core.llm.LlmResponse;
import com.shengxing.agent.core.llm.ToolCallRequest;
import com.shengxing.agent.core.util.JsonUtil;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Programmable LlmClient test double for deterministic testing of the Agent Loop,
 * Context Assembly, Compression, Memory Recall, and Error Recovery.
 */
public class ScriptedLlmClient implements LlmClient {

    private final Deque<Supplier<LlmResponse>> queue = new ArrayDeque<>();
    private final List<LlmRequest> recordedRequests = new ArrayList<>();

    @Override
    public String providerName() {
        return "scripted-test";
    }

    @Override
    public synchronized LlmResponse chat(LlmRequest request) {
        recordedRequests.add(copyRequest(request));
        if (queue.isEmpty()) {
            throw new IllegalStateException("ScriptedLlmClient 响应队列已耗尽，收到多余调用 #" + recordedRequests.size());
        }
        return queue.removeFirst().get();
    }

    public synchronized ScriptedLlmClient enqueue(LlmResponse response) {
        queue.addLast(() -> response);
        return this;
    }

    public synchronized ScriptedLlmClient enqueueThrow(RuntimeException ex) {
        queue.addLast(() -> {
            throw ex;
        });
        return this;
    }

    public synchronized ScriptedLlmClient enqueueDirectAnswer(String thought, String answer) {
        return enqueue(LlmResponse.builder()
                .reasoningContent(thought)
                .rawContent(answer)
                .nativeToolCalls(List.of())
                .finishReason("stop")
                .provider(providerName())
                .build());
    }

    public synchronized ScriptedLlmClient enqueueNativeToolCall(String thought, String toolName, Map<String, Object> args) {
        ToolCallRequest call = ToolCallRequest.builder()
                .id("call_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8))
                .name(toolName)
                .arguments(args)
                .argumentsJson(JsonUtil.toStr(args))
                .build();
        return enqueue(LlmResponse.builder()
                .reasoningContent(thought)
                .nativeToolCalls(List.of(call))
                .finishReason("tool_calls")
                .provider(providerName())
                .build());
    }

    public synchronized ScriptedLlmClient enqueueRawContent(String rawContent) {
        return enqueue(LlmResponse.builder()
                .rawContent(rawContent)
                .nativeToolCalls(List.of())
                .finishReason("stop")
                .provider(providerName())
                .build());
    }

    public synchronized List<LlmRequest> getRecordedRequests() {
        return Collections.unmodifiableList(new ArrayList<>(recordedRequests));
    }

    public synchronized LlmRequest lastRequest() {
        if (recordedRequests.isEmpty()) {
            return null;
        }
        return recordedRequests.get(recordedRequests.size() - 1);
    }

    private static LlmRequest copyRequest(LlmRequest req) {
        List<LlmMessage> msgs = req.getMessages() != null ? new ArrayList<>(req.getMessages()) : List.of();
        return LlmRequest.builder()
                .messages(msgs)
                .tools(req.getTools())
                .temperature(req.getTemperature())
                .maxTokens(req.getMaxTokens())
                .build();
    }
}
