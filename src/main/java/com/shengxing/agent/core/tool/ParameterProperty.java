package com.shengxing.agent.core.tool;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * JSON Schema property descriptor for a single tool parameter.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ParameterProperty implements Serializable {
    private static final long serialVersionUID = 1L;

    /**
     * string | integer | number | boolean | array
     */
    private String type;
    private String description;
    private List<String> enumValues;
    private String defaultValue;

    public Map<String, Object> toJsonSchemaMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("type", type != null ? type : "string");
        if (description != null) {
            map.put("description", description);
        }
        if (enumValues != null && !enumValues.isEmpty()) {
            map.put("enum", enumValues);
        }
        if (defaultValue != null) {
            map.put("default", defaultValue);
        }
        return map;
    }
}
