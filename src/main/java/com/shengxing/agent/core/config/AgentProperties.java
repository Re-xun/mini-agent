package com.shengxing.agent.core.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Typed configuration properties for the Agent Runtime.
 * Designed so unit tests can instantiate and customize without Spring context.
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "agent")
public class AgentProperties {

    private Llm llm = new Llm();
    private Loop loop = new Loop();
    private Context context = new Context();
    private Memory memory = new Memory();

    @Data
    public static class Llm {
        /**
         * auto | openai | mock
         */
        private String provider = "auto";
        private String baseUrl = "https://api.openai.com/v1";
        private String model = "gpt-4o-mini";
        private String apiKey = "";
        private int timeoutSeconds = 60;
        private int maxRetries = 1;
        private double temperature = 0.2;
        private int maxTokens = 1500;
    }

    @Data
    public static class Loop {
        private int maxIterations = 8;
        private int maxParseRetries = 2;
        private int maxConsecutiveToolErrors = 3;
        private int maxToolOutputChars = 2000;
    }

    @Data
    public static class Context {
        private int maxRecentTurns = 6;
        private int keepRecentTurnsAfterCompression = 3;
        private int maxContextChars = 6000;
        private double compressionTriggerRatio = 0.8;
        private int maxSummaryChars = 1200;
        /**
         * extractive | llm
         */
        private String compressionMode = "extractive";
    }

    @Data
    public static class Memory {
        private int maxRecallItems = 5;
        private int maxMemoryChars = 1000;
        private int maxEntriesPerSession = 50;
    }
}
