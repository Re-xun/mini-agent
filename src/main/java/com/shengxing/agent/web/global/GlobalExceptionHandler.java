package com.shengxing.agent.web.global;

import com.shengxing.agent.api.exception.AgentException;
import com.shengxing.agent.api.model.enums.AgentStatusEnum;
import com.shengxing.agent.api.model.vo.ResVo;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Global REST exception handler aligned with PaiCoding's GlobalExceptionHandler + ResVo pattern.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(AgentException.class)
    public ResponseEntity<ResVo<Void>> handleAgentException(AgentException ex) {
        AgentStatusEnum statusEnum = ex.getStatusEnum();
        HttpStatus httpStatus = mapHttpStatus(statusEnum);
        log.warn("AgentException [code={}]: {}", ex.getStatus().getCode(), ex.getMessage());
        return ResponseEntity.status(httpStatus).body(ResVo.fail(ex.getStatus()));
    }

    @ExceptionHandler({IllegalArgumentException.class, HttpMessageNotReadableException.class, MissingServletRequestParameterException.class})
    public ResponseEntity<ResVo<Void>> handleBadRequest(Exception ex) {
        log.warn("Bad request: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ResVo.fail(AgentStatusEnum.ILLEGAL_ARGUMENTS, ex.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ResVo<Void>> handleUnexpected(Exception ex) {
        log.error("Unhandled exception in Agent Web layer", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ResVo.fail(AgentStatusEnum.INTERNAL_ERROR, ex.getMessage()));
    }

    private static HttpStatus mapHttpStatus(AgentStatusEnum statusEnum) {
        if (statusEnum == null) {
            return HttpStatus.INTERNAL_SERVER_ERROR;
        }
        return switch (statusEnum) {
            case ILLEGAL_ARGUMENTS, TOOL_ARGUMENT_INVALID, LLM_OUTPUT_PARSE_ERROR -> HttpStatus.BAD_REQUEST;
            case LLM_API_KEY_MISSING -> HttpStatus.UNAUTHORIZED;
            case SESSION_ACCESS_DENIED -> HttpStatus.FORBIDDEN;
            case SESSION_NOT_FOUND, TOOL_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case LLM_CALL_ERROR -> HttpStatus.BAD_GATEWAY;
            default -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
    }
}
