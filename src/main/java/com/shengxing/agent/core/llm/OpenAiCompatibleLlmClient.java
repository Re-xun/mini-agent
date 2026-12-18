package com.shengxing.agent.core.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.shengxing.agent.api.exception.AgentException;
import com.shengxing.agent.api.model.enums.AgentStatusEnum;
import com.shengxing.agent.core.config.AgentProperties;
import com.shengxing.agent.core.tool.ToolDefinition;
import com.shengxing.agent.core.util.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Raw OkHttp client for any OpenAI-compatible /chat/completions endpoint
 * (OpenAI, DeepSeek, Qwen, Moonshot, local vLLM/Ollama, etc.) without any Agent framework SDK.
 * API Key is read strictly from runtime config/env and NEVER logged.
 */
@Slf4j
@Component
public class OpenAiCompatibleLlmClient implements LlmClient {

    private static final MediaType JSON_MEDIA_TYPE = MediaType.parse("application/json; charset=utf-8");

    private final AgentProperties properties;
    private final OkHttpClient okHttpClient;

    @Autowired
    public OpenAiCompatibleLlmClient(AgentProperties properties) {
        this.properties = properties;
        int timeout = Math.max(5, properties.getLlm().getTimeoutSeconds());
        this.okHttpClient = new OkHttpClient.Builder()
                .connectTimeout(timeout, TimeUnit.SECONDS)
                .readTimeout(timeout, TimeUnit.SECONDS)
                .writeTimeout(timeout, TimeUnit.SECONDS)
                .build();
    }

    OpenAiCompatibleLlmClient(AgentProperties properties, OkHttpClient okHttpClient) {
        this.properties = properties;
        this.okHttpClient = okHttpClient;
    }

    @Override
    public String providerName() {
        return "openai-compatible";
    }

    @Override
    public LlmResponse chat(LlmRequest request) {
        AgentProperties.Llm llmConf = properties.getLlm();
        String apiKey = llmConf.getApiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new AgentException(AgentStatusEnum.LLM_API_KEY_MISSING,
                    "请通过环境变量 LLM_API_KEY 配置大模型密钥，或在演示模式下使用 LLM_PROVIDER=mock");
        }

        String endpoint = normalizeBaseUrl(llmConf.getBaseUrl()) + "/chat/completions";
        String requestBodyJson = buildRequestJson(request, llmConf);

        int maxAttempts = 1 + Math.max(0, llmConf.getMaxRetries());
        AgentException lastException = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            Request httpRequest = new Request.Builder()
                    .url(endpoint)
                    .addHeader("Authorization", "Bearer " + apiKey.trim())
                    .addHeader("Content-Type", "application/json")
                    .post(RequestBody.create(requestBodyJson, JSON_MEDIA_TYPE))
                    .build();

            try (Response response = okHttpClient.newCall(httpRequest).execute()) {
                int code = response.code();
                ResponseBody body = response.body();
                String bodyStr = body != null ? body.string() : "";

                if (response.isSuccessful()) {
                    return parseCompletionResponse(bodyStr);
                }

                String errorSnippet = bodyStr.length() > 300 ? bodyStr.substring(0, 300) + "..." : bodyStr;
                if (code == 401 || code == 403) {
                    throw new AgentException(AgentStatusEnum.LLM_CALL_ERROR,
                            "鉴权失败(HTTP " + code + ")，请检查 LLM_API_KEY 或接口权限");
                }
                if ((code == 429 || code >= 500) && attempt < maxAttempts) {
                    log.warn("LLM HTTP {} on attempt {}/{}, retrying...", code, attempt, maxAttempts);
                    sleepBackoff(attempt);
                    continue;
                }
                throw new AgentException(AgentStatusEnum.LLM_CALL_ERROR,
                        "HTTP " + code + ": " + errorSnippet);
            } catch (AgentException ae) {
                throw ae;
            } catch (IOException ioe) {
                lastException = new AgentException(AgentStatusEnum.LLM_CALL_ERROR, ioe,
                        "网络/超时异常: " + ioe.getMessage());
                if (attempt < maxAttempts) {
                    log.warn("LLM IO exception on attempt {}/{}: {}", attempt, maxAttempts, ioe.getMessage());
                    sleepBackoff(attempt);
                }
            } catch (Exception ex) {
                throw new AgentException(AgentStatusEnum.LLM_CALL_ERROR, ex, ex.getMessage());
            }
        }

        throw lastException != null ? lastException : new AgentException(AgentStatusEnum.LLM_CALL_ERROR, "未知请求失败");
    }

    String buildRequestJson(LlmRequest request, AgentProperties.Llm llmConf) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("model", llmConf.getModel());
        payload.put("temperature", request.getTemperature());
        if (request.getMaxTokens() != null && request.getMaxTokens() > 0) {
            payload.put("max_tokens", request.getMaxTokens());
        } else if (llmConf.getMaxTokens() > 0) {
            payload.put("max_tokens", llmConf.getMaxTokens());
        }
        payload.put("stream", false);

        List<Map<String, Object>> serializedMessages = new ArrayList<>();
        if (request.getMessages() != null) {
            for (LlmMessage msg : request.getMessages()) {
                serializedMessages.add(serializeMessage(msg));
            }
        }
        payload.put("messages", serializedMessages);

        if (request.getTools() != null && !request.getTools().isEmpty()) {
            List<Map<String, Object>> toolSpecs = new ArrayList<>(request.getTools().size());
            for (ToolDefinition def : request.getTools()) {
                toolSpecs.add(def.toOpenAiToolSpec());
            }
            payload.put("tools", toolSpecs);
            payload.put("tool_choice", "auto");
        }
        return JsonUtil.toStr(payload);
    }

    private Map<String, Object> serializeMessage(LlmMessage msg) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("role", msg.getRole());
        if (msg.getContent() != null) {
            map.put("content", msg.getContent());
        } else if ("assistant".equals(msg.getRole()) && msg.getToolCalls() != null && !msg.getToolCalls().isEmpty()) {
            map.put("content", "");
        }
        if (msg.getToolCallId() != null) {
            map.put("tool_call_id", msg.getToolCallId());
        }
        if (msg.getName() != null) {
            map.put("name", msg.getName());
        }
        if (msg.getToolCalls() != null && !msg.getToolCalls().isEmpty()) {
            List<Map<String, Object>> calls = new ArrayList<>(msg.getToolCalls().size());
            for (ToolCallRequest call : msg.getToolCalls()) {
                Map<String, Object> fn = new LinkedHashMap<>();
                fn.put("name", call.getName());
                fn.put("arguments", call.getArgumentsJson() != null
                        ? call.getArgumentsJson()
                        : JsonUtil.toStr(call.getArguments() != null ? call.getArguments() : Map.of()));
                Map<String, Object> tc = new LinkedHashMap<>();
                tc.put("id", call.getId());
                tc.put("type", "function");
                tc.put("function", fn);
                calls.add(tc);
            }
            map.put("tool_calls", calls);
        }
        return map;
    }

    LlmResponse parseCompletionResponse(String bodyStr) {
        JsonNode root = JsonUtil.toNode(bodyStr);
        JsonNode choices = root.path("choices");
        if (!choices.isArray() || choices.isEmpty()) {
            throw new AgentException(AgentStatusEnum.LLM_CALL_ERROR, "响应缺少 choices 字段");
        }
        JsonNode first = choices.get(0);
        JsonNode message = first.path("message");

        String content = message.path("content").isNull() ? null : message.path("content").asText(null);
        String reasoning = message.path("reasoning_content").isNull() ? null : message.path("reasoning_content").asText(null);
        String finishReason = first.path("finish_reason").asText(null);

        List<ToolCallRequest> toolCalls = new ArrayList<>();
        JsonNode tcArray = message.path("tool_calls");
        if (tcArray.isArray()) {
            for (JsonNode tcNode : tcArray) {
                JsonNode fnNode = tcNode.path("function");
                toolCalls.add(ToolCallRequest.builder()
                        .id(tcNode.path("id").asText())
                        .name(fnNode.path("name").asText())
                        .argumentsJson(fnNode.path("arguments").asText("{}"))
                        .build());
            }
        }

        TokenUsage usage = null;
        JsonNode usageNode = root.path("usage");
        if (!usageNode.isMissingNode() && !usageNode.isNull()) {
            usage = TokenUsage.builder()
                    .promptTokens(usageNode.path("prompt_tokens").asInt(0))
                    .completionTokens(usageNode.path("completion_tokens").asInt(0))
                    .totalTokens(usageNode.path("total_tokens").asInt(0))
                    .build();
        }

        return LlmResponse.builder()
                .rawContent(content)
                .reasoningContent(reasoning)
                .nativeToolCalls(toolCalls)
                .finishReason(finishReason)
                .usage(usage)
                .provider(providerName())
                .build();
    }

    private static String normalizeBaseUrl(String baseUrl) {
        if (baseUrl == null || baseUrl.isBlank()) {
            return "https://api.openai.com/v1";
        }
        String trimmed = baseUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static void sleepBackoff(int attempt) {
        try {
            Thread.sleep(250L * attempt);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}
