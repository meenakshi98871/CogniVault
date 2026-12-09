package com.cognivault.agent;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class AgentExecutionLogRepository {

    private final JdbcTemplate jdbcTemplate;

    public AgentExecutionLogRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void save(String executionId, AgentExecutionStep step) {
        jdbcTemplate.update(
                """
                INSERT INTO agent_execution_logs
                    (execution_id, step_number, agent, status, output)
                VALUES (?, ?, ?, ?, ?)
                """,
                executionId,
                step.step(),
                step.agent(),
                step.status(),
                step.output()
        );
    }

    public List<AgentExecutionStep> findByExecutionId(String executionId) {
        return jdbcTemplate.query(
                """
                SELECT step_number, agent, status, output
                FROM agent_execution_logs
                WHERE execution_id = ?
                ORDER BY step_number
                """,
                (rs, rowNum) -> new AgentExecutionStep(
                        rs.getInt("step_number"),
                        rs.getString("agent"),
                        rs.getString("status"),
                        rs.getString("output")
                ),
                executionId
        );
    }
}