package com.cognivault.agent;

public record AgentExecutionStep(
        int step,
        String agent,
        String status,
        String output) {
}