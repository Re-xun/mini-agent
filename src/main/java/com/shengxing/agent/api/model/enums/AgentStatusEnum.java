package com.shengxing.agent.api.model.enums;

import lombok.Getter;

/**
 * Unified business status codes modeled after PaiCoding's StatusEnum.
 */
@Getter
public enum AgentStatusEnum {
    SUCCESS(0, "OK"),

    ILLEGAL_ARGUMENTS(100_400_001, "参数异常:%s"),
    SESSION_NOT_FOUND(200_404_001, "会话不存在:%s"),
    SESSION_ACCESS_DENIED(200_403_001, "无权访问该会话:%s"),

    TOOL_NOT_FOUND(300_404_001, "工具不存在:%s"),
    TOOL_ARGUMENT_INVALID(300_400_001, "工具参数校验失败:%s"),
    TOOL_EXECUTION_ERROR(300_500_001, "工具执行失败:%s"),

    LLM_API_KEY_MISSING(400_401_001, "未配置LLM API Key:%s"),
    LLM_CALL_ERROR(400_502_001, "LLM调用失败:%s"),
    LLM_OUTPUT_PARSE_ERROR(400_422_001, "LLM输出解析失败:%s"),

    MAX_ITERATIONS_EXCEEDED(500_500_001, "Agent达到最大循环轮次:%s"),
    INTERNAL_ERROR(500_500_000, "系统内部异常:%s");

    private final int code;
    private final String msg;

    AgentStatusEnum(int code, String msg) {
        this.code = code;
        this.msg = msg;
    }

    public boolean is4xx() {
        return code % 1000_000 / 1000 < 500;
    }
}
