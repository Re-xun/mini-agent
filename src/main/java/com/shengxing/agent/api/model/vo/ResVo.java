package com.shengxing.agent.api.model.vo;

import com.shengxing.agent.api.model.enums.AgentStatusEnum;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * Generic REST response envelope (aligned with PaiCoding ResVo).
 */
@Data
@NoArgsConstructor
public class ResVo<T> implements Serializable {
    private static final long serialVersionUID = 1L;

    private Status status;
    private T result;

    public ResVo(Status status) {
        this.status = status;
    }

    public ResVo(T result) {
        this.status = Status.newStatus(AgentStatusEnum.SUCCESS);
        this.result = result;
    }

    public static <T> ResVo<T> ok(T result) {
        return new ResVo<>(result);
    }

    public static ResVo<String> ok() {
        return ok("ok");
    }

    public static <T> ResVo<T> fail(AgentStatusEnum statusEnum, Object... args) {
        return new ResVo<>(Status.newStatus(statusEnum, args));
    }

    public static <T> ResVo<T> fail(Status status) {
        return new ResVo<>(status);
    }
}
