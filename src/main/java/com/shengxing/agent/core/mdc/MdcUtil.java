package com.shengxing.agent.core.mdc;

import org.slf4j.MDC;

import java.util.UUID;

/**
 * Request & Agent Turn MDC context helper (inspired by PaiCoding's MdcUtil).
 */
public final class MdcUtil {

    public static final String TRACE_ID_KEY = "traceId";
    public static final String USER_ID_KEY = "userId";
    public static final String SESSION_ID_KEY = "sessionId";

    private MdcUtil() {
    }

    public static String generateTraceId() {
        return "tr-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    public static String initTurnContext(String userId, String sessionId) {
        String traceId = generateTraceId();
        MDC.put(TRACE_ID_KEY, traceId);
        if (userId != null) {
            MDC.put(USER_ID_KEY, userId);
        }
        if (sessionId != null) {
            MDC.put(SESSION_ID_KEY, sessionId);
        }
        return traceId;
    }

    public static String getTraceId() {
        return MDC.get(TRACE_ID_KEY);
    }

    public static void clear() {
        MDC.clear();
    }
}
