package com.shengxing.agent.service.tool;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * Todo item strictly isolated per (userId, sessionId).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TodoItem implements Serializable {
    private static final long serialVersionUID = 1L;

    private String id;
    private String userId;
    private String sessionId;
    private String title;
    private String priority;
    private boolean completed;
    private long createdAt;
    private long updatedAt;
}
