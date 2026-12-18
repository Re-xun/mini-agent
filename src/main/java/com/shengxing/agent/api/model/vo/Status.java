package com.shengxing.agent.api.model.vo;

import com.shengxing.agent.api.model.enums.AgentStatusEnum;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * Standard response status metadata (aligned with PaiCoding Status).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Status implements Serializable {
    private static final long serialVersionUID = 1L;

    private int code;
    private String msg;

    public static Status newStatus(int code, String msg) {
        return new Status(code, msg);
    }

    public static Status newStatus(AgentStatusEnum statusEnum, Object... args) {
        String formatted;
        if (args != null && args.length > 0 && statusEnum.getMsg().contains("%s")) {
            formatted = String.format(statusEnum.getMsg(), args);
        } else if (args != null && args.length > 0) {
            formatted = statusEnum.getMsg() + ":" + args[0];
        } else {
            formatted = statusEnum.getMsg().replace(":%s", "");
        }
        return new Status(statusEnum.getCode(), formatted);
    }
}
