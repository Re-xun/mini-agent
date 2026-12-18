package com.shengxing.agent.core.tool;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Validates tool call arguments against ToolParameterSchema before execution.
 */
public final class ToolArgumentValidator {

    private ToolArgumentValidator() {
    }

    public static List<String> validate(ToolDefinition definition, Map<String, Object> arguments) {
        List<String> errors = new ArrayList<>();
        if (definition == null || definition.getParameters() == null) {
            return errors;
        }
        ToolParameterSchema schema = definition.getParameters();
        Map<String, Object> safeArgs = arguments == null ? Map.of() : arguments;

        if (schema.getRequired() != null) {
            for (String req : schema.getRequired()) {
                Object val = safeArgs.get(req);
                if (val == null || (val instanceof String && ((String) val).isBlank())) {
                    errors.add("缺少必填参数: " + req);
                }
            }
        }

        if (schema.getProperties() != null) {
            for (Map.Entry<String, Object> entry : safeArgs.entrySet()) {
                String paramName = entry.getKey();
                Object value = entry.getValue();
                if (value == null) {
                    continue;
                }
                ParameterProperty prop = schema.getProperties().get(paramName);
                if (prop == null) {
                    continue;
                }
                String expectedType = prop.getType();
                if (expectedType != null && !matchesType(value, expectedType)) {
                    errors.add(String.format("参数 %s 类型不匹配，期望 %s，实际为 %s",
                            paramName, expectedType, value.getClass().getSimpleName()));
                }
                if (prop.getEnumValues() != null && !prop.getEnumValues().isEmpty()) {
                    String strVal = String.valueOf(value);
                    if (!prop.getEnumValues().contains(strVal)) {
                        errors.add(String.format("参数 %s 值 '%s' 不在允许枚举中 %s",
                                paramName, strVal, prop.getEnumValues()));
                    }
                }
            }
        }
        return errors;
    }

    private static boolean matchesType(Object value, String expectedType) {
        switch (expectedType.toLowerCase()) {
            case "string":
                return value instanceof String;
            case "integer":
                if (value instanceof Integer || value instanceof Long) {
                    return true;
                }
                if (value instanceof Number) {
                    double d = ((Number) value).doubleValue();
                    return Math.floor(d) == d && !Double.isInfinite(d);
                }
                return false;
            case "number":
                return value instanceof Number;
            case "boolean":
                return value instanceof Boolean;
            case "array":
                return value instanceof Collection<?> || value.getClass().isArray();
            case "object":
                return value instanceof Map<?, ?>;
            default:
                return true;
        }
    }
}
