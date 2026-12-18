package com.miniagent.agent.core.memory;

import com.miniagent.agent.api.model.enums.MemoryType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Single structured memory unit scoped strictly to one session.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MemoryEntry implements Serializable {
    private static final long serialVersionUID = 1L;

    private String id;
    private String sessionId;
    private MemoryType type;
    /**
     * Semantic deduplication key (e.g., "weather:北京", "todo:T1", "pref:style").
     */
    private String key;
    private String content;
    @Builder.Default
    private Set<String> keywords = new LinkedHashSet<>();
    private double importance;
    private long createdAt;
    private long lastAccessedAt;
    private int accessCount;
}
