package com.miniagent.agent.api.model.vo;

import com.miniagent.agent.core.tool.ToolParameterSchema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * Public view of a registered tool definition.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolDefinitionVo implements Serializable {
    private static final long serialVersionUID = 1L;

    private String name;
    private String description;
    private ToolParameterSchema parametersSchema;
}
