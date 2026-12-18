package com.miniagent.agent.core.memory;

import com.miniagent.agent.api.model.enums.MemoryType;
import com.miniagent.agent.core.config.AgentProperties;
import com.miniagent.agent.core.session.AgentSession;
import com.miniagent.agent.core.session.ConversationTurn;
import com.miniagent.agent.core.session.ToolExecutionDigest;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Session-scoped memory recall (pre-turn) and extraction/upsert (post-turn).
 */
@Component
public class MemoryManager {

    private static final Pattern TOKEN_SPLIT = Pattern.compile("[\\s,，。！？；：、\"'()（）\\[\\]{}]+");
    private static final Pattern CITY_HINT = Pattern.compile("(北京|上海|广州|深圳|杭州|成都|武汉|南京|Tokyo|London|New York)");
    private static final Pattern TODO_ID_HINT = Pattern.compile("(T[0-9]+)");

    private final AgentProperties properties;

    public MemoryManager(AgentProperties properties) {
        this.properties = properties;
    }

    /**
     * Pre-Turn Recall: retrieves relevant session memories before building the prompt.
     */
    public MemoryRecallResult recallForTurn(AgentSession session, String userInput) {
        return recallForTurn(
                session,
                userInput,
                properties.getMemory().getMaxRecallItems(),
                properties.getMemory().getMaxMemoryChars()
        );
    }

    public MemoryRecallResult recallForTurn(AgentSession session, String userInput, int maxItems, int maxChars) {
        List<MemoryEntry> candidates = session.getMemories();
        if (candidates == null || candidates.isEmpty() || maxItems <= 0 || maxChars <= 0) {
            return MemoryRecallResult.builder()
                    .recalledEntries(List.of())
                    .formattedBlock("")
                    .totalCandidateCount(0)
                    .build();
        }

        Set<String> queryTerms = extractKeywords(userInput);
        long now = System.currentTimeMillis();

        List<ScoredMemory> scored = new ArrayList<>(candidates.size());
        for (MemoryEntry entry : candidates) {
            double score = scoreEntry(entry, queryTerms, userInput, now);
            scored.add(new ScoredMemory(entry, score));
        }

        scored.sort(Comparator.comparingDouble(ScoredMemory::score).reversed()
                .thenComparingLong(sm -> -sm.entry().getLastAccessedAt()));

        List<MemoryEntry> selected = new ArrayList<>();
        StringBuilder block = new StringBuilder();
        int usedChars = 0;

        for (ScoredMemory sm : scored) {
            if (selected.size() >= maxItems) {
                break;
            }
            MemoryEntry entry = sm.entry();
            String line = String.format("- [%s|%s] %s", entry.getType().name(), entry.getKey(), entry.getContent());
            if (!selected.isEmpty() && usedChars + line.length() + 1 > maxChars) {
                continue;
            }
            if (line.length() > maxChars) {
                line = line.substring(0, maxChars);
            }
            if (block.length() > 0) {
                block.append("\n");
            }
            block.append(line);
            usedChars += line.length() + 1;

            entry.setLastAccessedAt(now);
            entry.setAccessCount(entry.getAccessCount() + 1);
            selected.add(entry);
        }

        return MemoryRecallResult.builder()
                .recalledEntries(selected)
                .formattedBlock(block.toString())
                .totalCandidateCount(candidates.size())
                .build();
    }

    /**
     * Post-Turn Extraction: extracts key working facts, tool state, and preferences into session memory.
     */
    public void extractAndStorePostTurn(AgentSession session, ConversationTurn turn) {
        if (session == null || turn == null) {
            return;
        }
        long now = System.currentTimeMillis();

        // 1. Extract explicit user preferences or persistent working facts
        String userInput = turn.getUserInput();
        if (userInput != null && isExplicitMemoryCue(userInput)) {
            MemoryType type = containsAny(userInput, "偏好", "喜欢", "习惯", "以后都", "风格")
                    ? MemoryType.USER_PREFERENCE
                    : MemoryType.WORKING_FACT;
            String key = type == MemoryType.USER_PREFERENCE ? "pref:user" : "fact:user-" + turn.getTurnIndex();
            upsertMemory(session, type, key, truncate(userInput, 220), 0.95, now);
        }

        // 2. Extract structured state from tool executions
        if (turn.getToolDigests() != null) {
            for (ToolExecutionDigest digest : turn.getToolDigests()) {
                if (!digest.isSuccess()) {
                    continue;
                }
                String toolName = digest.getToolName();
                String summary = digest.getResultSummary();
                if (summary == null || summary.isBlank()) {
                    continue;
                }
                switch (toolName) {
                    case "weather": {
                        String city = findFirstMatch(CITY_HINT, digest.getArgumentsSummary() + " " + summary);
                        String key = city != null ? "weather:" + city : "weather:latest";
                        upsertMemory(session, MemoryType.TOOL_STATE, key, truncate(summary, 240), 0.85, now);
                        break;
                    }
                    case "todo": {
                        String todoId = findFirstMatch(TODO_ID_HINT, summary);
                        String key = todoId != null ? "todo:" + todoId : "todo:state";
                        upsertMemory(session, MemoryType.TOOL_STATE, key, truncate(summary, 240), 0.90, now);
                        break;
                    }
                    case "calculator":
                        upsertMemory(session, MemoryType.WORKING_FACT, "calc:latest",
                                truncate(digest.getArgumentsSummary() + " => " + summary, 200), 0.72, now);
                        break;
                    case "read_docs":
                        upsertMemory(session, MemoryType.WORKING_FACT, "doc:" + safeDocKey(digest.getArgumentsSummary()),
                                truncate(summary, 240), 0.80, now);
                        break;
                    case "search":
                        upsertMemory(session, MemoryType.WORKING_FACT, "search:latest",
                                truncate(summary, 220), 0.68, now);
                        break;
                    default:
                        upsertMemory(session, MemoryType.TOOL_STATE, "tool:" + toolName,
                                truncate(summary, 200), 0.65, now);
                }
            }
        }

        // 3. Enforce max entries per session
        int maxEntries = Math.max(1, properties.getMemory().getMaxEntriesPerSession());
        List<MemoryEntry> memories = session.getMemories();
        while (memories.size() > maxEntries) {
            MemoryEntry lowest = memories.stream()
                    .min(Comparator.comparingDouble(MemoryEntry::getImportance)
                            .thenComparingLong(MemoryEntry::getLastAccessedAt))
                    .orElse(memories.get(0));
            memories.remove(lowest);
        }
    }

    public void upsertMemory(AgentSession session,
                             MemoryType type,
                             String key,
                             String content,
                             double importance,
                             long now) {
        if (session.getMemories() == null) {
            session.setMemories(new ArrayList<>());
        }
        Set<String> keywords = extractKeywords(key + " " + content);
        for (MemoryEntry existing : session.getMemories()) {
            if (key.equals(existing.getKey()) && type == existing.getType()) {
                existing.setContent(content);
                existing.setKeywords(keywords);
                existing.setImportance(Math.max(existing.getImportance(), importance));
                existing.setLastAccessedAt(now);
                return;
            }
        }
        session.getMemories().add(MemoryEntry.builder()
                .id("mem-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8))
                .sessionId(session.getSessionId())
                .type(type)
                .key(key)
                .content(content)
                .keywords(keywords)
                .importance(importance)
                .createdAt(now)
                .lastAccessedAt(now)
                .accessCount(0)
                .build());
    }

    private double scoreEntry(MemoryEntry entry, Set<String> queryTerms, String rawQuery, long now) {
        double overlap = 0.0;
        if (!queryTerms.isEmpty() && entry.getKeywords() != null) {
            int hits = 0;
            for (String qt : queryTerms) {
                if (entry.getKeywords().contains(qt)) {
                    hits++;
                }
            }
            overlap = (double) hits / Math.max(1, Math.min(queryTerms.size(), 6));
        }

        // Boost direct substring match on key or content
        double directBonus = 0.0;
        if (rawQuery != null && !rawQuery.isBlank()) {
            String lowerQuery = rawQuery.toLowerCase(Locale.ROOT);
            if (entry.getKey() != null && entry.getKey().contains(":")) {
                String suffix = entry.getKey().substring(entry.getKey().indexOf(':') + 1).toLowerCase(Locale.ROOT);
                if (!suffix.isBlank() && lowerQuery.contains(suffix)) {
                    directBonus += 0.5;
                }
            }
        }

        // Recency decay over 1 hour window
        long ageMs = Math.max(0L, now - entry.getLastAccessedAt());
        double recency = 1.0 / (1.0 + (ageMs / 3_600_000.0));

        // User preferences and active working facts keep baseline relevance
        double typeBonus = (entry.getType() == MemoryType.USER_PREFERENCE) ? 0.25 : 0.0;

        return overlap * 2.0 + directBonus + entry.getImportance() * 0.8 + recency * 0.3 + typeBonus;
    }

    static Set<String> extractKeywords(String text) {
        Set<String> terms = new LinkedHashSet<>();
        if (text == null || text.isBlank()) {
            return terms;
        }
        String normalized = text.toLowerCase(Locale.ROOT).trim();
        for (String token : TOKEN_SPLIT.split(normalized)) {
            if (token.isBlank()) {
                continue;
            }
            terms.add(token);
            // Add CJK character bigrams so Chinese sentences match cleanly without an external tokenizer
            for (int i = 0; i < token.length() - 1; i++) {
                char c1 = token.charAt(i);
                char c2 = token.charAt(i + 1);
                if (isCjk(c1) || isCjk(c2)) {
                    terms.add(token.substring(i, i + 2));
                }
            }
        }
        return terms;
    }

    private static boolean isCjk(char ch) {
        Character.UnicodeBlock block = Character.UnicodeBlock.of(ch);
        return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
                || block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS
                || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A;
    }

    private static boolean isExplicitMemoryCue(String text) {
        return containsAny(text, "记住", "请记住", "我叫", "我是", "偏好", "喜欢", "习惯", "以后都", "默认用");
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

    private static String findFirstMatch(Pattern pattern, String text) {
        if (text == null) {
            return null;
        }
        Matcher m = pattern.matcher(text);
        return m.find() ? m.group(1) : null;
    }

    private static String safeDocKey(String argsSummary) {
        if (argsSummary == null || argsSummary.isBlank()) {
            return "latest";
        }
        String cleaned = argsSummary.replaceAll("[^A-Za-z0-9_\\-\\u4e00-\\u9fa5]", "");
        return cleaned.isEmpty() ? "latest" : (cleaned.length() > 30 ? cleaned.substring(0, 30) : cleaned);
    }

    private static String truncate(String text, int maxLen) {
        if (text == null) {
            return "";
        }
        String flat = text.replace("\r\n", " ").replace("\n", " ").trim();
        return flat.length() <= maxLen ? flat : flat.substring(0, maxLen) + "...";
    }

    private record ScoredMemory(MemoryEntry entry, double score) {
    }
}
