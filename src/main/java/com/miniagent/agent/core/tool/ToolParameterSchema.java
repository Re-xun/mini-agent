package com.miniagent.agent.core.tool;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JSON Schema object descriptor for tool parameters.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolParameterSchema implements Serializable {
    private static final long serialVersionUID = 1L;

    @Builder.Default
    private String type = "object";

    @Builder.Default
    private Map<String, ParameterProperty> properties = new LinkedHashMap<>();

    @Builder.Default
    private List<String> required = new ArrayList<>();

    public Map<String, Object> toJsonSchemaMap() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", type != null ? type : "object");
        Map<String, Object> props = new LinkedHashMap<>();
        if (properties != null) {
            properties.forEach((k, v) -> props.put(k, v.toJsonSchemaMap()));
        }
        schema.put("properties", props);
        if (required != null && !required.isEmpty()) {
            schema.put("required", new ArrayList<>(required));
        }
        return schema;
    }
}
