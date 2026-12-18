package com.miniagent.agent.core.parser;

import com.fasterxml.jackson.databind.JsonNode;
import com.miniagent.agent.core.llm.LlmResponse;
import com.miniagent.agent.core.llm.ToolCallRequest;
import com.miniagent.agent.core.util.JsonUtil;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * From-scratch parser extracting thought process, structured tool calls, or final answer
 * from native tool_calls, JSON blocks, ReAct text, or plain text responses.
 */
@Component
public class LlmOutputParser {

    private static final Pattern THOUGHT_TAG_PATTERN =
            Pattern.compile("<thought>(.*?)</thought>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern FENCED_JSON_PATTERN =
            Pattern.compile("```(?:json)?\\s*(\\{.*?})\\s*```", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern REACT_THOUGHT_PATTERN =
            Pattern.compile("(?m)^Thought\\s*:\\s*(.+?)(?=^Action\\s*:|^Final Answer\\s*:|\\z)", Pattern.DOTALL);
    private static final Pattern REACT_ACTION_PATTERN =
            Pattern.compile("(?m)^Action\\s*:\\s*([A-Za-z0-9_\\-]+)\\s*$");
    private static final Pattern REACT_ACTION_INPUT_PATTERN =
            Pattern.compile("(?m)^Action Input\\s*:\\s*(\\{.*\\})\\s*$", Pattern.DOTALL);
    private static final Pattern REACT_FINAL_ANSWER_PATTERN =
            Pattern.compile("(?m)^Final Answer\\s*:\\s*(.+)$", Pattern.DOTALL);

    public ParsedLlmDecision parse(LlmResponse response) {
        if (response == null) {
            return ParsedLlmDecision.parseError(null, "LLM 返回响应对象为空");
        }

        String thought = trimToNull(response.getReasoningContent());
        String raw = response.getRawContent();

        // 1. Native tool_calls take highest priority
        if (response.getNativeToolCalls() != null && !response.getNativeToolCalls().isEmpty()) {
            if (thought == null && raw != null) {
                thought = extractThoughtTag(raw);
            }
            List<ToolCallRequest> normalizedCalls = new ArrayList<>();
            for (ToolCallRequest call : response.getNativeToolCalls()) {
                if (call.getName() == null || call.getName().isBlank()) {
                    return ParsedLlmDecision.parseError(thought, "工具调用缺少工具名称");
                }
                Map<String, Object> args = call.getArguments();
                if (args == null) {
                    String argsJson = call.getArgumentsJson();
                    if (argsJson == null || argsJson.isBlank()) {
                        args = new LinkedHashMap<>();
                    } else {
                        try {
                            args = JsonUtil.toMap(argsJson);
                        } catch (Exception e) {
                            return ParsedLlmDecision.parseError(thought,
                                    "工具 '" + call.getName() + "' 参数 JSON 解析失败: " + e.getMessage());
                        }
                    }
                }
                String callId = (call.getId() != null && !call.getId().isBlank()) ? call.getId() : nextCallId();
                normalizedCalls.add(ToolCallRequest.builder()
                        .id(callId)
                        .name(call.getName().trim())
                        .arguments(args)
                        .argumentsJson(call.getArgumentsJson() != null ? call.getArgumentsJson() : JsonUtil.toStr(args))
                        .build());
            }
            return ParsedLlmDecision.toolCall(thought, normalizedCalls);
        }

        if (raw == null || raw.isBlank()) {
            return ParsedLlmDecision.parseError(thought, "LLM 输出内容为空且未包含 tool_calls");
        }

        String trimmed = raw.trim();
        if (thought == null) {
            thought = extractThoughtTag(trimmed);
        }
        String withoutThoughtTag = stripThoughtTag(trimmed);

        // 2. Structured JSON envelope (fenced ```json ... ``` or bare JSON object)
        String jsonCandidate = extractJsonCandidate(withoutThoughtTag);
        if (jsonCandidate != null) {
            try {
                JsonNode node = JsonUtil.toNode(jsonCandidate);
                if (node.isObject()) {
                    if (thought == null && node.hasNonNull("thought")) {
                        thought = trimToNull(node.get("thought").asText());
                    }
                    if (node.has("tool_calls") && node.get("tool_calls").isArray() && !node.get("tool_calls").isEmpty()) {
                        List<ToolCallRequest> calls = parseJsonToolCalls(node.get("tool_calls"));
                        return ParsedLlmDecision.toolCall(thought, calls);
                    }
                    if (node.hasNonNull("action")) {
                        String actionName = node.get("action").asText().trim();
                        if (actionName.isEmpty()) {
                            return ParsedLlmDecision.parseError(thought, "JSON 中 action 不能为空");
                        }
                        Map<String, Object> args = parseActionInputNode(node.get("action_input"));
                        ToolCallRequest single = ToolCallRequest.builder()
                                .id(nextCallId())
                                .name(actionName)
                                .arguments(args)
                                .argumentsJson(JsonUtil.toStr(args))
                                .build();
                        return ParsedLlmDecision.toolCall(thought, List.of(single));
                    }
                    if (node.hasNonNull("final_answer")) {
                        return ParsedLlmDecision.finalAnswer(thought, node.get("final_answer").asText());
                    }
                }
            } catch (Exception e) {
                return ParsedLlmDecision.parseError(thought, "JSON 结构解析失败: " + e.getMessage());
            }
        }

        // 3. ReAct text format: Thought / Action / Action Input or Thought / Final Answer
        Matcher reactThoughtMatcher = REACT_THOUGHT_PATTERN.matcher(withoutThoughtTag);
        if (thought == null && reactThoughtMatcher.find()) {
            thought = trimToNull(reactThoughtMatcher.group(1));
        }

        Matcher actionMatcher = REACT_ACTION_PATTERN.matcher(withoutThoughtTag);
        if (actionMatcher.find()) {
            String actionName = actionMatcher.group(1).trim();
            Matcher inputMatcher = REACT_ACTION_INPUT_PATTERN.matcher(withoutThoughtTag);
            if (!inputMatcher.find()) {
                return ParsedLlmDecision.parseError(thought,
                        "检测到 Action: " + actionName + " 但缺少合法的 Action Input JSON");
            }
            try {
                Map<String, Object> args = JsonUtil.toMap(inputMatcher.group(1).trim());
                ToolCallRequest single = ToolCallRequest.builder()
                        .id(nextCallId())
                        .name(actionName)
                        .arguments(args)
                        .argumentsJson(JsonUtil.toStr(args))
                        .build();
                return ParsedLlmDecision.toolCall(thought, List.of(single));
            } catch (Exception e) {
                return ParsedLlmDecision.parseError(thought,
                        "ReAct Action Input JSON 解析失败: " + e.getMessage());
            }
        }

        Matcher finalAnswerMatcher = REACT_FINAL_ANSWER_PATTERN.matcher(withoutThoughtTag);
        if (finalAnswerMatcher.find()) {
            String ans = finalAnswerMatcher.group(1).trim();
            if (ans.isEmpty()) {
                return ParsedLlmDecision.parseError(thought, "Final Answer 内容为空");
            }
            return ParsedLlmDecision.finalAnswer(thought, ans);
        }

        // 4. Plain text final reply (with <thought> tag stripped if present)
        if (withoutThoughtTag.isBlank()) {
            return ParsedLlmDecision.parseError(thought, "仅输出了思考过程，缺少最终答案或工具调用");
        }
        return ParsedLlmDecision.finalAnswer(thought, withoutThoughtTag);
    }

    private List<ToolCallRequest> parseJsonToolCalls(JsonNode arrayNode) {
        List<ToolCallRequest> list = new ArrayList<>();
        for (JsonNode item : arrayNode) {
            String name = item.path("name").asText("").trim();
            if (name.isEmpty()) {
                throw new IllegalArgumentException("tool_calls 条目缺少 name");
            }
            Map<String, Object> args = new LinkedHashMap<>();
            JsonNode argsNode = item.get("arguments");
            if (argsNode != null && !argsNode.isNull()) {
                if (argsNode.isObject()) {
                    args = JsonUtil.toMap(argsNode.toString());
                } else if (argsNode.isTextual()) {
                    args = JsonUtil.toMap(argsNode.asText());
                } else {
                    throw new IllegalArgumentException("tool_calls.arguments 必须为 JSON 对象或 JSON 字符串");
                }
            }
            String id = item.hasNonNull("id") ? item.get("id").asText() : nextCallId();
            list.add(ToolCallRequest.builder()
                    .id(id)
                    .name(name)
                    .arguments(args)
                    .argumentsJson(JsonUtil.toStr(args))
                    .build());
        }
        return list;
    }

    private Map<String, Object> parseActionInputNode(JsonNode inputNode) {
        if (inputNode == null || inputNode.isNull()) {
            return new LinkedHashMap<>();
        }
        if (inputNode.isObject()) {
            return JsonUtil.toMap(inputNode.toString());
        }
        if (inputNode.isTextual()) {
            return JsonUtil.toMap(inputNode.asText());
        }
        throw new IllegalArgumentException("action_input 必须为 JSON 对象");
    }

    private static String extractJsonCandidate(String text) {
        Matcher fenced = FENCED_JSON_PATTERN.matcher(text);
        if (fenced.find()) {
            return fenced.group(1).trim();
        }
        if (text.startsWith("{") && text.endsWith("}")) {
            return text;
        }
        return null;
    }

    private static String extractThoughtTag(String text) {
        Matcher m = THOUGHT_TAG_PATTERN.matcher(text);
        if (m.find()) {
            return trimToNull(m.group(1));
        }
        return null;
    }

    private static String stripThoughtTag(String text) {
        return THOUGHT_TAG_PATTERN.matcher(text).replaceAll("").trim();
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String nextCallId() {
        return "call_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }
}
