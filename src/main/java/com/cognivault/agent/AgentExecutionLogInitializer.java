package com.cognivault.agent;

import jakarta.annotation.PostConstruct;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class AgentExecutionLogInitializer {

    private final JdbcTemplate jdbcTemplate;

    public AgentExecutionLogInitializer(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostConstruct
    public void createExecutionLogTable() {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS agent_execution_logs (
                    id BIGSERIAL PRIMARY KEY,
                    execution_id VARCHAR(36) NOT NULL,
                    step_number INTEGER NOT NULL,
                    agent TEXT NOT NULL,
                    status TEXT NOT NULL,
                    output TEXT NOT NULL,
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    UNIQUE (execution_id, step_number)
                )
                """);
    }
}