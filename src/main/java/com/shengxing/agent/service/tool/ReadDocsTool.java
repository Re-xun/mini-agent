package com.shengxing.agent.service.tool;

import com.shengxing.agent.core.tool.AgentTool;
import com.shengxing.agent.core.tool.ParameterProperty;
import com.shengxing.agent.core.tool.ToolDefinition;
import com.shengxing.agent.core.tool.ToolExecutionContext;
import com.shengxing.agent.core.tool.ToolParameterSchema;
import com.shengxing.agent.core.tool.ToolResult;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Mock internal documentation reader tool supporting list and read actions.
 */
@Component
public class ReadDocsTool implements AgentTool {

    public record DocEntry(String docId, String title, String content) {
    }

    private static final ToolDefinition DEFINITION = ToolDefinition.builder()
            .name("read_docs")
            .description("读取项目或团队内置规范文档（支持 list 列出文档目录，或 read 根据 docId 读取正文）。")
            .parameters(ToolParameterSchema.builder()
                    .type("object")
                    .properties(new LinkedHashMap<>(Map.of(
                            "action", ParameterProperty.builder()
                                    .type("string")
                                    .description("操作类型：list | read")
                                    .enumValues(List.of("list", "read"))
                                    .defaultValue("read")
                                    .build(),
                            "docId", ParameterProperty.builder()
                                    .type("string")
                                    .description("文档ID，如 weekly-report-guide, paicoding-architecture, agent-design-spec, oncall-sop")
                                    .build()
                    )))
                    .required(List.of("action"))
                    .build())
            .build();

    private final Map<String, DocEntry> docs;

    public ReadDocsTool() {
        Map<String, DocEntry> map = new LinkedHashMap<>();
        map.put("weekly-report-guide", new DocEntry(
                "weekly-report-guide",
                "研发周报编写规范",
                "1. 提交时间：每周五 17:30 前完成周报提交。\n" +
                        "2. 结构要求：本周核心交付（附指标/PR链接）、关键风险与阻塞项、下周计划。\n" +
                        "3. 写作原则：结论先行，数据量化，避免流水账。"
        ));
        map.put("paicoding-architecture", new DocEntry(
                "paicoding-architecture",
                "PaiCoding 技术派系统架构说明",
                "模块划分：paicoding-api（VO/DTO/枚举/异常）、paicoding-core（工具类/MDC/缓存）、" +
                        "paicoding-service（业务与AI对话门面 ChatFacade）、paicoding-web（RestController 与全局异常）。"
        ));
        map.put("agent-design-spec", new DocEntry(
                "agent-design-spec",
                "Agent Runtime 设计规范",
                "核心循环包含 4 步：接收用户输入 -> LLM 决策直接回复或工具调用 -> 工具校验与执行 -> 判断继续循环或输出最终结果。" +
                        "必须支持 Session 隔离、最大轮次限制、上下文压缩、记忆召回与全链路 Trace。"
        ));
        map.put("oncall-sop", new DocEntry(
                "oncall-sop",
                "线上值班与故障响应 SOP",
                "1. 先通过 traceId 定位故障链路；2. 优先止损降级；3. 事后 24 小时内沉淀复盘文档与改进待办。"
        ));
        this.docs = map;
    }

    @Override
    public ToolDefinition definition() {
        return DEFINITION;
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments, ToolExecutionContext context) {
        String action = String.valueOf(arguments.get("action")).trim().toLowerCase();
        if ("list".equals(action)) {
            StringBuilder sb = new StringBuilder("可用内置文档列表：\n");
            for (DocEntry doc : docs.values()) {
                sb.append("- ").append(doc.docId()).append(": ").append(doc.title()).append("\n");
            }
            return ToolResult.ok("read_docs", sb.toString().trim(), "共 " + docs.size() + " 篇可用文档");
        }
        if ("read".equals(action)) {
            Object docIdObj = arguments.get("docId");
            String docId = docIdObj != null ? String.valueOf(docIdObj).trim() : "";
            if (docId.isEmpty()) {
                return ToolResult.error("read_docs", "MISSING_DOC_ID", "action=read 时必须提供 docId");
            }
            DocEntry entry = docs.get(docId);
            if (entry == null) {
                return ToolResult.error("read_docs", "DOC_NOT_FOUND",
                        "未找到文档 '" + docId + "'，可用文档ID: " + docs.keySet());
            }
            String out = "【" + entry.title() + " (" + entry.docId() + ")】\n" + entry.content();
            return ToolResult.ok("read_docs", out, "已读取文档《" + entry.title() + "》");
        }
        return ToolResult.error("read_docs", "UNSUPPORTED_ACTION", "不支持的 read_docs action: " + action);
    }
}
