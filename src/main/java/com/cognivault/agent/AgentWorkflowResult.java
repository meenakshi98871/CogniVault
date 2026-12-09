package com.cognivault.agent;

import com.cognivault.document.DocumentChunk;

import java.util.List;
import java.util.Map;

public record AgentWorkflowResult(
        String executionId,
        String question,
        String answer,
        Map<String, Object> queryAnalysis,
        Map<String, Object> plan,
        List<DocumentChunk> retrievedChunks,
        String reasoning,
        List<AgentExecutionStep> executionLog) {
}