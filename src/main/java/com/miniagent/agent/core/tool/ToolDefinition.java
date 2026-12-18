package com.miniagent.agent.core.tool;

import com.miniagent.agent.core.util.JsonUtil;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Self-describing tool contract exposed to both the LLM and runtime validator.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolDefinition implements Serializable {
    private static final long serialVersionUID = 1L;

    private String name;
    private String description;
    private ToolParameterSchema parameters;

    public Map<String, Object> toOpenAiToolSpec() {
        Map<String, Object> function = new LinkedHashMap<>();
        function.put("name", name);
        function.put("description", description);
        function.put("parameters", parameters != null ? parameters.toJsonSchemaMap() : new LinkedHashMap<>());

        Map<String, Object> spec = new LinkedHashMap<>();
        spec.put("type", "function");
        spec.put("function", function);
        return spec;
    }

    public String toPromptSignature() {
        String schemaJson = parameters != null ? JsonUtil.toStr(parameters.toJsonSchemaMap()) : "{}";
        return String.format("- %s: %s | parameters=%s", name, description, schemaJson);
    }
}
