package com.shengxing.agent.api.exception;

import com.shengxing.agent.api.model.enums.AgentStatusEnum;
import com.shengxing.agent.api.model.vo.Status;
import lombok.Getter;

/**
 * Domain exception for the Agent Runtime.
 */
@Getter
public class AgentException extends RuntimeException {
    private final Status status;
    private final AgentStatusEnum statusEnum;

    public AgentException(AgentStatusEnum statusEnum, Object... args) {
        this(statusEnum, null, args);
    }

    public AgentException(AgentStatusEnum statusEnum, Throwable cause, Object... args) {
        super(Status.newStatus(statusEnum, args).getMsg(), cause);
        this.statusEnum = statusEnum;
        this.status = Status.newStatus(statusEnum, args);
    }
}
