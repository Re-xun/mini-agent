package com.miniagent.agent.service.tool;

import com.miniagent.agent.core.tool.AgentTool;
import com.miniagent.agent.core.tool.ParameterProperty;
import com.miniagent.agent.core.tool.ToolDefinition;
import com.miniagent.agent.core.tool.ToolExecutionContext;
import com.miniagent.agent.core.tool.ToolParameterSchema;
import com.miniagent.agent.core.tool.ToolResult;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * From-scratch arithmetic expression calculator supporting +, -, *, /, %, ^,
 * parentheses, unary +/-, and functions (sqrt, abs, round, min, max, pow).
 */
@Component
public class CalculatorTool implements AgentTool {

    private static final ToolDefinition DEFINITION = ToolDefinition.builder()
            .name("calculator")
            .description("执行精确数学表达式计算，支持 + - * / % ^、括号以及 sqrt/abs/round/min/max/pow 函数。")
            .parameters(ToolParameterSchema.builder()
                    .type("object")
                    .properties(new LinkedHashMap<>(Map.of(
                            "expression", ParameterProperty.builder()
                                    .type("string")
                                    .description("数学表达式，例如 (125 + 75) * 3 / 4 或 2 * 39.5")
                                    .build(),
                            "precision", ParameterProperty.builder()
                                    .type("integer")
                                    .description("可选小数保留位数（默认 4）")
                                    .defaultValue("4")
                                    .build()
                    )))
                    .required(List.of("expression"))
                    .build())
            .build();

    @Override
    public ToolDefinition definition() {
        return DEFINITION;
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments, ToolExecutionContext context) {
        String expression = String.valueOf(arguments.get("expression")).trim();
        if (expression.isEmpty()) {
            return ToolResult.error("calculator", "EMPTY_EXPRESSION", "expression 不能为空");
        }
        int precision = 4;
        if (arguments.get("precision") instanceof Number num) {
            precision = Math.max(0, Math.min(10, num.intValue()));
        }

        try {
            double rawValue = new ExpressionParser(expression).parse();
            if (Double.isNaN(rawValue) || Double.isInfinite(rawValue)) {
                return ToolResult.error("calculator", "MATH_OVERFLOW", "计算结果非有限数值");
            }
            BigDecimal bd = BigDecimal.valueOf(rawValue).setScale(precision, RoundingMode.HALF_UP).stripTrailingZeros();
            String formatted = bd.scale() < 0 ? bd.setScale(0, RoundingMode.UNNECESSARY).toPlainString() : bd.toPlainString();
            String output = String.format("表达式 %s = %s", expression, formatted);
            return ToolResult.ok("calculator", output, expression + " = " + formatted);
        } catch (IllegalArgumentException e) {
            return ToolResult.error("calculator", "SYNTAX_ERROR", e.getMessage());
        }
    }

    /**
     * Recursive-descent parser (no ScriptEngine/eval dependency).
     */
    private static final class ExpressionParser {
        private final String input;
        private int pos = -1;
        private int ch;

        ExpressionParser(String input) {
            this.input = input;
        }

        double parse() {
            nextChar();
            double x = parseExpression();
            if (pos < input.length()) {
                throw new IllegalArgumentException("无法识别的字符 '" + (char) ch + "' 在位置 " + pos);
            }
            return x;
        }

        private void nextChar() {
            pos++;
            ch = pos < input.length() ? input.charAt(pos) : -1;
        }

        private boolean eat(int charToEat) {
            while (ch == ' ' || ch == '\t') {
                nextChar();
            }
            if (ch == charToEat) {
                nextChar();
                return true;
            }
            return false;
        }

        private double parseExpression() {
            double x = parseTerm();
            while (true) {
                if (eat('+')) {
                    x += parseTerm();
                } else if (eat('-')) {
                    x -= parseTerm();
                } else {
                    return x;
                }
            }
        }

        private double parseTerm() {
            double x = parsePower();
            while (true) {
                if (eat('*')) {
                    x *= parsePower();
                } else if (eat('/')) {
                    double d = parsePower();
                    if (d == 0.0) {
                        throw new IllegalArgumentException("除数不能为 0");
                    }
                    x /= d;
                } else if (eat('%')) {
                    double d = parsePower();
                    if (d == 0.0) {
                        throw new IllegalArgumentException("取模除数不能为 0");
                    }
                    x %= d;
                } else {
                    return x;
                }
            }
        }

        private double parsePower() {
            double x = parseFactor();
            if (eat('^')) {
                x = Math.pow(x, parsePower());
            }
            return x;
        }

        private double parseFactor() {
            if (eat('+')) {
                return parseFactor();
            }
            if (eat('-')) {
                return -parseFactor();
            }

            while (ch == ' ' || ch == '\t') {
                nextChar();
            }

            int startPos = pos;
            if (eat('(')) {
                double x = parseExpression();
                if (!eat(')')) {
                    throw new IllegalArgumentException("缺少右括号 ')'");
                }
                return x;
            }

            if ((ch >= '0' && ch <= '9') || ch == '.') {
                while ((ch >= '0' && ch <= '9') || ch == '.') {
                    nextChar();
                }
                return Double.parseDouble(input.substring(startPos, pos));
            }

            if (Character.isLetter(ch)) {
                while (Character.isLetter(ch)) {
                    nextChar();
                }
                String func = input.substring(startPos, pos).toLowerCase();
                if ("pi".equals(func)) {
                    return Math.PI;
                }
                if ("e".equals(func)) {
                    return Math.E;
                }
                if (!eat('(')) {
                    throw new IllegalArgumentException("函数 " + func + " 后缺少 '('");
                }
                List<Double> args = new ArrayList<>();
                if (!eat(')')) {
                    do {
                        args.add(parseExpression());
                    } while (eat(','));
                    if (!eat(')')) {
                        throw new IllegalArgumentException("函数 " + func + " 缺少 ')'");
                    }
                }
                return applyFunction(func, args);
            }

            throw new IllegalArgumentException("表达式语法错误，位置 " + pos);
        }

        private double applyFunction(String func, List<Double> args) {
            return switch (func) {
                case "sqrt" -> {
                    requireArgCount(func, args, 1);
                    if (args.get(0) < 0) {
                        throw new IllegalArgumentException("sqrt 参数不能为负数");
                    }
                    yield Math.sqrt(args.get(0));
                }
                case "abs" -> {
                    requireArgCount(func, args, 1);
                    yield Math.abs(args.get(0));
                }
                case "round" -> {
                    requireArgCount(func, args, 1);
                    yield (double) Math.round(args.get(0));
                }
                case "pow" -> {
                    requireArgCount(func, args, 2);
                    yield Math.pow(args.get(0), args.get(1));
                }
                case "min" -> {
                    if (args.isEmpty()) {
                        throw new IllegalArgumentException("min 至少需要 1 个参数");
                    }
                    yield args.stream().mapToDouble(Double::doubleValue).min().orElseThrow();
                }
                case "max" -> {
                    if (args.isEmpty()) {
                        throw new IllegalArgumentException("max 至少需要 1 个参数");
                    }
                    yield args.stream().mapToDouble(Double::doubleValue).max().orElseThrow();
                }
                default -> throw new IllegalArgumentException("不支持的函数: " + func);
            };
        }

        private static void requireArgCount(String func, List<Double> args, int expected) {
            if (args.size() != expected) {
                throw new IllegalArgumentException("函数 " + func + " 需要 " + expected + " 个参数");
            }
        }
    }
}
