package com.miniagent.agent.core.llm;

import com.miniagent.agent.core.util.JsonUtil;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic zero-API-key LLM implementation for local demo and smoke tests.
 * Inspects conversation history, recalled memories, and current-turn tool results
 * to drive multi-step tool chains and follow-up turns realistically.
 */
@Component
public class MockRuleLlmClient implements LlmClient {

    private static final Pattern EXPRESSION_PATTERN = Pattern.compile("([0-9]+(?:\\.[0-9]+)?(?:\\s*[+\\-*/%^()]\\s*[0-9.()]+)+)");
    private static final List<String> KNOWN_CITIES = List.of(
            "北京", "上海", "广州", "深圳", "杭州", "成都", "武汉", "南京", "Tokyo", "London", "New York"
    );

    @Override
    public String providerName() {
        return "mock-rule";
    }

    @Override
    public LlmResponse chat(LlmRequest request) {
        List<LlmMessage> messages = request.getMessages() != null ? request.getMessages() : List.of();
        String lastUserInput = findLastUserInput(messages);
        List<LlmMessage> currentTurnTools = collectCurrentTurnToolResults(messages);
        boolean toolsEnabled = request.getTools() != null && !request.getTools().isEmpty();

        if (!toolsEnabled) {
            return directAnswer("已完成当前阶段工具调用，总结如下：\n" + summarizeToolResults(currentTurnTools),
                    "达到最大轮次或无可用工具，直接汇总已有工具执行结果。");
        }

        if (lastUserInput == null || lastUserInput.isBlank()) {
            return directAnswer("你好！我是基于自主研发 Agent Runtime 的助手，请告诉我需要查天气、记待办、计算、搜索还是读文档。",
                    "用户输入为空，直接引导。");
        }

        // Handle active tool chain observations first
        if (!currentTurnTools.isEmpty()) {
            return continueAfterToolObservation(lastUserInput, currentTurnTools, messages);
        }

        // Step 1: Decide whether tools are needed for the new user input
        String lower = lastUserInput.toLowerCase(Locale.ROOT);

        // Weather + optional Todo scenario
        if (containsAny(lastUserInput, "天气", "气温", "下雨", "weather")) {
            String city = extractCity(lastUserInput);
            String day = extractDay(lastUserInput);
            return toolCall("需要查询天气信息，先调用 weather 工具。",
                    "weather", Map.of("city", city, "day", day));
        }

        // Weekly report / docs + optional Todo scenario
        if (containsAny(lastUserInput, "周报", "文档", "规范", "指南", "架构文档", "doc", "manual")) {
            String docId = inferDocId(lastUserInput);
            return toolCall("用户询问文档或周报规范，先调用 read_docs 读取对应文档。",
                    "read_docs", Map.of("action", "read", "docId", docId));
        }

        // Calculator query (including follow-ups like "买2把39.5元的伞")
        String expr = extractMathExpression(lastUserInput);
        if (expr != null || containsAny(lastUserInput, "计算", "算一下", "算下", "多少钱", "总价")) {
            String resolvedExpr = expr != null ? expr : inferUmbrellaOrFallbackExpr(lastUserInput);
            if (resolvedExpr != null) {
                return toolCall("检测到数值计算需求，调用 calculator 工具精确计算。",
                        "calculator", Map.of("expression", resolvedExpr));
            }
        }

        // Todo operations
        if (containsAny(lastUserInput, "待办", "todo", "任务清单")) {
            if (containsAny(lastUserInput, "列出", "查看", "有哪些", "所有待办", "list")) {
                return toolCall("需要查看当前会话的待办列表，调用 todo(list)。",
                        "todo", Map.of("action", "list"));
            }
            if (containsAny(lastUserInput, "完成", "标记", "done", "complete")) {
                String id = extractTodoId(lastUserInput);
                return toolCall("需要将指定待办标记为完成，调用 todo(complete)。",
                        "todo", Map.of("action", "complete", "todoId", id));
            }
            String title = cleanTodoTitle(lastUserInput);
            return toolCall("需要记录一条新待办，调用 todo(add)。",
                    "todo", Map.of("action", "add", "title", title));
        }

        // Search query
        if (containsAny(lower, "搜索", "查一下", "查找", "search", "什么是", "介绍")) {
            String query = lastUserInput.replaceAll("^(请帮我|帮我|请)?(搜索|查一下|查找|介绍一下)\\s*", "").trim();
            if (query.isEmpty()) {
                query = lastUserInput;
            }
            return toolCall("需要检索知识库资料，调用 search 工具。",
                    "search", Map.of("query", query, "topK", 3));
        }

        // Pure conversation follow-up (e.g., asking about temperature/advice/previous context without tools)
        String contextHint = findRelevantContextLine(messages, lastUserInput);
        if (contextHint != null) {
            return directAnswer("根据当前会话上下文与记忆：" + contextHint,
                    "无需新调用工具，可直接基于当前会话上下文与召回记忆进行纯对话追问回复。");
        }

        return directAnswer("你好！我已收到你的消息：「" + lastUserInput
                        + "」。我可以帮你查天气、记录/查询当前窗口待办、数学计算、检索资料或阅读内置文档。",
                "普通闲聊或无需工具的问题，直接生成最终回答。");
    }

    private LlmResponse continueAfterToolObservation(String userInput, List<LlmMessage> toolMsgs, List<LlmMessage> allMsgs) {
        boolean hasWeather = hasTool(toolMsgs, "weather");
        boolean hasReadDocs = hasTool(toolMsgs, "read_docs");
        boolean hasCalculator = hasTool(toolMsgs, "calculator");
        boolean hasTodo = hasTool(toolMsgs, "todo");

        // Multi-step: Weather -> add Todo if requested
        if (hasWeather && !hasTodo && containsAny(userInput, "待办", "todo", "记一个", "提醒")) {
            String weatherText = findToolOutput(toolMsgs, "weather");
            String city = extractCity(userInput);
            String title = weatherText.contains("雨")
                    ? city + "出行带伞提醒（" + extractBriefWeather(weatherText) + "）"
                    : city + "出行准备（" + extractBriefWeather(weatherText) + "）";
            return toolCall("已拿到天气结果，继续调用 todo(add) 在当前会话创建待办。",
                    "todo", Map.of("action", "add", "title", title));
        }

        // Multi-step: ReadDocs -> add Todo if requested
        if (hasReadDocs && !hasTodo && containsAny(userInput, "待办", "todo", "记一个", "提醒")) {
            String title = containsAny(userInput, "周报") ? "按周报规范提交本周工作周报" : "跟进文档事项";
            return toolCall("已读取文档内容，继续调用 todo(add) 在当前会话创建待办。",
                    "todo", Map.of("action", "add", "title", title));
        }

        // Multi-step: Calculator -> list Todo if user also asked to list todos
        if (hasCalculator && !hasTodo && containsAny(userInput, "待办", "todo", "列出")) {
            return toolCall("计算完成，继续调用 todo(list) 获取当前窗口的所有待办。",
                    "todo", Map.of("action", "list"));
        }

        // Synthesize final answer from collected tool outputs
        StringBuilder sb = new StringBuilder();
        for (LlmMessage msg : toolMsgs) {
            sb.append("[").append(msg.getName()).append("] ").append(msg.getContent()).append("\n");
        }
        return directAnswer("已完成操作：\n" + sb.toString().trim(),
                "已获取全部所需工具执行结果，可以汇总并返回最终答复。");
    }

    private LlmResponse toolCall(String thought, String toolName, Map<String, Object> args) {
        String id = "call_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        ToolCallRequest call = ToolCallRequest.builder()
                .id(id)
                .name(toolName)
                .arguments(new LinkedHashMap<>(args))
                .argumentsJson(JsonUtil.toStr(args))
                .build();
        return LlmResponse.builder()
                .reasoningContent(thought)
                .nativeToolCalls(List.of(call))
                .finishReason("tool_calls")
                .provider(providerName())
                .build();
    }

    private LlmResponse directAnswer(String answer, String thought) {
        return LlmResponse.builder()
                .reasoningContent(thought)
                .rawContent(answer)
                .nativeToolCalls(List.of())
                .finishReason("stop")
                .provider(providerName())
                .build();
    }

    private static String findLastUserInput(List<LlmMessage> messages) {
        for (int i = messages.size() - 1; i >= 0; i--) {
            if ("user".equals(messages.get(i).getRole())) {
                return messages.get(i).getContent();
            }
        }
        return null;
    }

    private static List<LlmMessage> collectCurrentTurnToolResults(List<LlmMessage> messages) {
        List<LlmMessage> list = new ArrayList<>();
        for (int i = messages.size() - 1; i >= 0; i--) {
            LlmMessage msg = messages.get(i);
            if ("user".equals(msg.getRole())) {
                break;
            }
            if ("tool".equals(msg.getRole())) {
                list.add(0, msg);
            }
        }
        return list;
    }

    private static boolean hasTool(List<LlmMessage> toolMsgs, String name) {
        return toolMsgs.stream().anyMatch(m -> name.equals(m.getName()));
    }

    private static String findToolOutput(List<LlmMessage> toolMsgs, String name) {
        return toolMsgs.stream()
                .filter(m -> name.equals(m.getName()))
                .map(LlmMessage::getContent)
                .findFirst()
                .orElse("");
    }

    private static String summarizeToolResults(List<LlmMessage> toolMsgs) {
        if (toolMsgs.isEmpty()) {
            return "暂无工具调用输出。";
        }
        StringBuilder sb = new StringBuilder();
        for (LlmMessage msg : toolMsgs) {
            sb.append("- ").append(msg.getName()).append(": ").append(msg.getContent()).append("\n");
        }
        return sb.toString().trim();
    }

    private static String extractCity(String text) {
        for (String city : KNOWN_CITIES) {
            if (text.toLowerCase(Locale.ROOT).contains(city.toLowerCase(Locale.ROOT))) {
                return city;
            }
        }
        return "北京";
    }

    private static String extractDay(String text) {
        if (text.contains("后天")) {
            return "day_after_tomorrow";
        }
        if (text.contains("明天")) {
            return "tomorrow";
        }
        return "today";
    }

    private static String inferDocId(String text) {
        if (containsAny(text, "周报", "report")) {
            return "weekly-report-guide";
        }
        if (containsAny(text, "架构", "architecture")) {
            return "system-architecture";
        }
        if (containsAny(text, "值班", "oncall", "sop")) {
            return "oncall-sop";
        }
        return "agent-design-spec";
    }

    private static String extractMathExpression(String text) {
        Matcher m = EXPRESSION_PATTERN.matcher(text);
        if (m.find()) {
            return m.group(1).trim();
        }
        return null;
    }

    private static String inferUmbrellaOrFallbackExpr(String text) {
        Matcher numMatcher = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)").matcher(text);
        List<String> nums = new ArrayList<>();
        while (numMatcher.find()) {
            nums.add(numMatcher.group(1));
        }
        if (nums.size() >= 2 && containsAny(text, "买", "把", "个", "乘", "总价", "多少钱")) {
            return nums.get(0) + " * " + nums.get(1);
        }
        return null;
    }

    private static String extractTodoId(String text) {
        Matcher m = Pattern.compile("(T[0-9]+|[0-9]+)").matcher(text);
        return m.find() ? m.group(1) : "T1";
    }

    private static String cleanTodoTitle(String text) {
        String cleaned = text.replaceAll("^(请帮我|帮我|请)?(记一个|新增|添加|创建|记录)?(待办|任务)[:：\\s]*", "").trim();
        return cleaned.isEmpty() ? text : cleaned;
    }

    private static String extractBriefWeather(String weatherOutput) {
        int idx = weatherOutput.indexOf('\n');
        String first = idx > 0 ? weatherOutput.substring(0, idx) : weatherOutput;
        return first.length() > 40 ? first.substring(0, 40) : first;
    }

    private static String findRelevantContextLine(List<LlmMessage> messages, String userInput) {
        StringBuilder history = new StringBuilder();
        for (int i = messages.size() - 2; i >= 0; i--) {
            LlmMessage m = messages.get(i);
            if ("system".equals(m.getRole()) && m.getContent() != null && m.getContent().contains("[召回的会话记忆]")) {
                history.append(m.getContent()).append("\n");
            } else if ("assistant".equals(m.getRole()) && m.getContent() != null) {
                history.append(m.getContent()).append("\n");
            }
        }
        String combined = history.toString().trim();
        if (combined.isEmpty()) {
            return null;
        }
        if (containsAny(userInput, "穿什么", "温度", "气温", "刚说", "刚才", "前面", "之前")) {
            return combined.length() > 260 ? combined.substring(0, 260) + "..." : combined;
        }
        return null;
    }

    private static boolean containsAny(String text, String... keywords) {
        String lower = text.toLowerCase(Locale.ROOT);
        for (String kw : keywords) {
            if (lower.contains(kw.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }
}
