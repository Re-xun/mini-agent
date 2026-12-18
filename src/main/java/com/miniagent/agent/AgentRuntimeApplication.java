package com.miniagent.agent;

import com.miniagent.agent.core.llm.LlmClientRouter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/**
 * Entry point for the From-Scratch Agent Runtime.
 */
@Slf4j
@SpringBootApplication
public class AgentRuntimeApplication {

    public static void main(String[] args) {
        SpringApplication.run(AgentRuntimeApplication.class, args);
    }

    @Bean
    public CommandLineRunner startupBanner(LlmClientRouter router) {
        return args -> log.info("Mini Agent Runtime started | LLM Mode: {}", router.activeModeDescription());
    }
}
