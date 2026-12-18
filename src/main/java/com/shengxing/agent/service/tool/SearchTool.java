package com.shengxing.agent.service.tool;

import com.shengxing.agent.core.tool.AgentTool;
import com.shengxing.agent.core.tool.ParameterProperty;
import com.shengxing.agent.core.tool.ToolDefinition;
import com.shengxing.agent.core.tool.ToolExecutionContext;
import com.shengxing.agent.core.tool.ToolParameterSchema;
import com.shengxing.agent.core.tool.ToolResult;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Mock knowledge base search tool with realistic Chinese/English technical & productivity snippets.
 */
@Component
public class SearchTool implements AgentTool {

    public record SearchDoc(String id, String title, String content, List<String> tags) {
    }

    private static final ToolDefinition DEFINITION = ToolDefinition.builder()
            .name("search")
            .description("检索内置知识库（支持技术架构、PaiCoding、Agent 运行时设计、周报写作、出差指南等关键词检索）。")
            .parameters(ToolParameterSchema.builder()
                    .type("object")
                    .properties(new LinkedHashMap<>(Map.of(
                            "query", ParameterProperty.builder()
                                    .type("string")
                                    .description("搜索关键词或短语")
                                    .build(),
                            "topK", ParameterProperty.builder()
                                    .type("integer")
                                    .description("返回结果条数（默认 3，最大 5）")
                                    .defaultValue("3")
                                    .build()
                    )))
                    .required(List.of("query"))
                    .build())
            .build();

    private final List<SearchDoc> corpus;

    public SearchTool() {
        this.corpus = List.of(
                new SearchDoc("kb-1", "PaiCoding 技术派分层架构",
                        "PaiCoding 采用 api -> core -> service -> web 四层架构，使用 ResVo<T>/Status/StatusEnum 统一响应，" +
                                "MdcUtil 维护 traceId，DeepSeekIntegration 通过 OkHttp 直接发起 HTTP 请求。",
                        List.of("paicoding", "架构", "resvo", "spring", "java")),
                new SearchDoc("kb-2", "Agent Runtime 四步核心循环",
                        "Agent Loop 由接收输入 -> 判断直接回复或工具调用 -> 校验并执行工具 -> 判断继续循环或返回最终结果组成，" +
                                "并通过 maxIterations 与重复失败熔断防止死循环。",
                        List.of("agent", "loop", "runtime", "tool", "循环")),
                new SearchDoc("kb-3", "上下文压缩与 Memory 召回策略",
                        "ContextManager 将静态系统提示词置于头部保持 KV Cache 命中，紧接着注入历史摘要和 Pre-Turn 召回的会话记忆，" +
                                "历史轮次仅保留用户问题、紧凑工具摘要与最终回答，不注入过期思考过程。",
                        List.of("context", "memory", "压缩", "召回", "kv")),
                new SearchDoc("kb-4", "高效研发周报撰写要点",
                        "研发周报建议包含：1.本周核心产出与量化结果；2.关键问题与排查结论；3.下周重点排期与风险协同。",
                        List.of("周报", "模板", "汇报", "工作")),
                new SearchDoc("kb-5", "北京春季出行与天气准备建议",
                        "北京春季昼夜温差大，遇阵雨天气建议随身携带折叠伞和防风外套。",
                        List.of("北京", "出行", "天气", "雨伞", "穿衣"))
        );
    }

    public SearchTool(List<SearchDoc> customCorpus) {
        this.corpus = customCorpus != null ? List.copyOf(customCorpus) : List.of();
    }

    @Override
    public ToolDefinition definition() {
        return DEFINITION;
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments, ToolExecutionContext context) {
        String query = String.valueOf(arguments.get("query")).trim();
        if (query.isEmpty()) {
            return ToolResult.error("search", "EMPTY_QUERY", "query 不能为空");
        }
        int topK = 3;
        if (arguments.get("topK") instanceof Number num) {
            topK = Math.max(1, Math.min(5, num.intValue()));
        }

        String lowerQuery = query.toLowerCase(Locale.ROOT);
        String[] terms = lowerQuery.split("[\\s,，。！？、]+");

        List<ScoredDoc> hits = new ArrayList<>();
        for (SearchDoc doc : corpus) {
            int score = 0;
            String haystack = (doc.title() + " " + doc.content() + " " + String.join(" ", doc.tags())).toLowerCase(Locale.ROOT);
            if (haystack.contains(lowerQuery)) {
                score += 5;
            }
            for (String term : terms) {
                if (!term.isBlank() && haystack.contains(term)) {
                    score += 2;
                }
            }
            // Bigram fallback for Chinese unsegmented queries
            for (int i = 0; i < lowerQuery.length() - 1; i++) {
                String bg = lowerQuery.substring(i, i + 2).trim();
                if (bg.length() == 2 && haystack.contains(bg)) {
                    score += 1;
                }
            }
            if (score > 0) {
                hits.add(new ScoredDoc(doc, score));
            }
        }

        hits.sort(Comparator.comparingInt(ScoredDoc::score).reversed());
        if (hits.isEmpty()) {
            String msg = "未检索到与「" + query + "」直接匹配的知识库条目，可尝试更换关键词。";
            return ToolResult.ok("search", msg, msg);
        }

        int limit = Math.min(topK, hits.size());
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < limit; i++) {
            SearchDoc d = hits.get(i).doc();
            out.append(i + 1).append(". 【").append(d.title()).append("】").append(d.content());
            if (i < limit - 1) {
                out.append("\n");
            }
        }
        String summary = "命中 " + limit + " 条知识库记录（Top1: " + hits.get(0).doc().title() + "）";
        return ToolResult.ok("search", out.toString(), summary);
    }

    private record ScoredDoc(SearchDoc doc, int score) {
    }
}
