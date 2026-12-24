
package com.cognivault.agent;

import com.cognivault.document.AnswerGenerationService;
import com.cognivault.document.DocumentChunk;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class AgentOrchestrationService {

    private static final Logger log =
            LoggerFactory.getLogger(AgentOrchestrationService.class);

    private static final String NO_CONTEXT_ANSWER =
            "The provided documents do not contain enough information to answer this question.";

    private final QueryUnderstandingAgent queryUnderstandingAgent;
    private final PlanningAgent planningAgent;
    private final RetrievalAgent retrievalAgent;
    private final ReasoningAgent reasoningAgent;
    private final AnswerGenerationService answerGenerationService;
    private final MemoryAgent memoryAgent;
    private final AgentExecutionLogRepository executionLogRepository;
    private final ObjectMapper objectMapper;

    public AgentOrchestrationService(
            QueryUnderstandingAgent queryUnderstandingAgent,
            PlanningAgent planningAgent,
            RetrievalAgent retrievalAgent,
            ReasoningAgent reasoningAgent,
            AnswerGenerationService answerGenerationService,
            MemoryAgent memoryAgent,
            AgentExecutionLogRepository executionLogRepository) {

        this.queryUnderstandingAgent = queryUnderstandingAgent;
        this.planningAgent = planningAgent;
        this.retrievalAgent = retrievalAgent;
        this.reasoningAgent = reasoningAgent;
        this.answerGenerationService = answerGenerationService;
        this.memoryAgent = memoryAgent;
        this.executionLogRepository = executionLogRepository;
        this.objectMapper = new ObjectMapper();
    }

    public AgentWorkflowResult execute(String question) {

        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("Question cannot be empty.");
        }

        String executionId = UUID.randomUUID().toString();
        long start = System.nanoTime();
        String status = "failed";

        try {
            AgentWorkflowResult result =
                    runWorkflow(executionId, question);

            status = "completed";
            return result;

        } finally {
            log.info(
                    "executionId={} stage=\"Total Orchestration\" status={} durationMs={}",
                    executionId,
                    status,
                    elapsedMs(start)
            );
        }
    }

    private AgentWorkflowResult runWorkflow(
            String executionId,
            String question) {

        List<AgentExecutionStep> executionLog = new ArrayList<>();

        List<Map<String, Object>> memories = executeStage(
                executionId,
                executionLog,
                "Memory Agent Retrieval",
                () -> memoryAgent.retrieveRelevantMemories(question)
        );

        String memoryContext = memories.stream()
                .map(memory -> String.valueOf(memory.get("content")))
                .reduce("", (first, second) -> first.isEmpty()
                        ? second
                        : first + "\n" + second);

        addStep(
                executionId,
                executionLog,
                "Memory Agent",
                memories.isEmpty() ? "no_relevant_memory" : "completed",
                memories
        );

        Map<String, Object> queryAnalysis = executeStage(
                executionId,
                executionLog,
                "Query Understanding Agent",
                () -> queryUnderstandingAgent.understandQuery(
                        question, memoryContext)
        );

        addStep(
                executionId,
                executionLog,
                "Query Understanding Agent",
                "completed",
                queryAnalysis
        );

        Map<String, Object> plan = executeStage(
                executionId,
                executionLog,
                "Planning Agent",
                () -> planningAgent.createPlan(queryAnalysis)
        );

        addStep(
                executionId,
                executionLog,
                "Planning Agent",
                "completed",
                plan
        );

        String retrievalQuery = valueOrFallback(
                queryAnalysis.get("reformulatedQuery"),
                question
        );

        int retrievalLimit = plannedRetrievalLimit(plan);

        Map<String, Object> retrieval;
        String retrievalStatus;

        if (shouldSkipRetrieval(plan)) {

            long skipStart = System.nanoTime();

            retrieval = Map.of(
                    "query", retrievalQuery,
                    "retrievedChunks", List.of(),
                    "chunkCount", 0,
                    "context", "",
                    "skipped", true,
                    "input", Map.of(
                            "query", retrievalQuery,
                            "limit", retrievalLimit,
                            "strategy", valueOrFallback(
                                    plan.get("retrievalStrategy"),
                                    "memory")
                    ),
                    "durationMs", 0
            );

            retrievalStatus = "skipped";

            logStage(
                    executionId,
                    "Retrieval Agent",
                    "skipped",
                    skipStart
            );

        } else {

            retrieval = executeStage(
                    executionId,
                    executionLog,
                    "Retrieval Agent",
                    () -> retrievalAgent.retrieve(
                            retrievalQuery,
                            retrievalLimit)
            );

            retrievalStatus =
                    retrieval == null || retrieval.isEmpty()
                            ? "skipped"
                            : (documentChunks(
                                    retrieval.get("retrievedChunks")).isEmpty()
                                    && memoryContext.isBlank()
                                    ? "no_context"
                                    : "completed");
        }

        String context = valueOrFallback(
                retrieval == null ? null : retrieval.get("context"),
                ""
        );

        List<DocumentChunk> chunks = documentChunks(
                retrieval == null
                        ? null
                        : retrieval.get("retrievedChunks")
        );

        addStep(
                executionId,
                executionLog,
                "Retrieval Agent",
                retrievalStatus,
                retrieval
        );

        String reasoning = executeStage(
                executionId,
                executionLog,
                "Reasoning Agent",
                () -> reasoningAgent.reason(
                        question,
                        context,
                        memoryContext,
                        plannedReasoningDirective(plan))
        );

        addStep(
                executionId,
                executionLog,
                "Reasoning Agent",
                context.isBlank() && memoryContext.isBlank()
                        ? "no_context"
                        : "completed",
                reasoning
        );

        String answer;

        if (context.isBlank() && memoryContext.isBlank()) {

            long skipStart = System.nanoTime();

            answer = NO_CONTEXT_ANSWER;

            logStage(
                    executionId,
                    "Answer Generation",
                    "skipped",
                    skipStart
            );

        } else {

            answer = executeStage(
                    executionId,
                    executionLog,
                    "Answer Generation",
                    () -> answerGenerationService.generateAnswer(
                            question,
                            context,
                            memoryContext,
                            reasoning)
            );
        }

        addStep(
                executionId,
                executionLog,
                "Answer Generation",
                context.isBlank() && memoryContext.isBlank()
                        ? "no_context"
                        : "completed",
                answer
        );

        return new AgentWorkflowResult(
                executionId,
                question,
                answer,
                queryAnalysis,
                plan,
                chunks,
                reasoning,
                List.copyOf(executionLog)
        );
    }

    public List<AgentExecutionStep> getExecutionLog(String executionId) {
        return executionLogRepository.findByExecutionId(executionId);
    }

    private <T> T executeStage(
            String executionId,
            List<AgentExecutionStep> executionLog,
            String agent,
            Supplier<T> action) {

        long start = System.nanoTime();

        try {

            T result = action.get();

            logStage(executionId, agent, "completed", start);

            return result;

        } catch (RuntimeException exception) {

            logStage(executionId, agent, "failed", start);

            addStep(
                    executionId,
                    executionLog,
                    agent,
                    "failed",
                    exception.getClass().getSimpleName()
            );

            throw exception;

        } catch (Error error) {

            logStage(executionId, agent, "failed", start);

            throw error;
        }
    }

    private void logStage(
            String executionId,
            String stage,
            String status,
            long start) {

        log.info(
                "executionId={} stage=\"{}\" status={} durationMs={}",
                executionId,
                stage,
                status,
                elapsedMs(start)
        );
    }

    private long elapsedMs(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }

    private void addStep(
            String executionId,
            List<AgentExecutionStep> executionLog,
            String agent,
            String status,
            Object output) {

        AgentExecutionStep step = new AgentExecutionStep(
                executionLog.size() + 1,
                agent,
                status,
                toJson(output)
        );

        executionLogRepository.save(executionId, step);
        executionLog.add(step);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception exception) {
            return String.valueOf(value);
        }
    }

    private String valueOrFallback(Object value, String fallback) {
        return value instanceof String text && !text.isBlank()
                ? text
                : fallback;
    }

    private boolean shouldSkipRetrieval(Map<String, Object> plan) {

        if (plan == null) {
            return false;
        }

        Object requiresRetrieval = plan.get("requiresRetrieval");

        if (requiresRetrieval instanceof Boolean bool) {
            return !bool;
        }

        Object retrievalStrategy = plan.get("retrievalStrategy");

        return retrievalStrategy instanceof String strategy
                && ("memory".equalsIgnoreCase(strategy)
                || "none".equalsIgnoreCase(strategy));
    }

    private int plannedRetrievalLimit(Map<String, Object> plan) {

        Object value = plan.get("retrievalTopK");

        if (value instanceof Number number) {
            return Math.max(1, Math.min(number.intValue(), 10));
        }

        return 5;
    }

    private String plannedReasoningDirective(Map<String, Object> plan) {

        Object stepsValue = plan.get("steps");

        if (stepsValue instanceof List<?> steps) {
            return steps.stream()
                    .filter(Map.class::isInstance)
                    .map(Map.class::cast)
                    .filter(step ->
                            "Reasoning Agent".equals(step.get("agent")))
                    .map(step -> valueOrFallback(
                            step.get("action"), ""))
                    .filter(action -> !action.isBlank())
                    .findFirst()
                    .orElse("Answer the user's document question.");
        }

        return "Answer the user's document question.";
    }

    private List<DocumentChunk> documentChunks(Object value) {

        if (!(value instanceof List<?> values)) {
            return List.of();
        }

        return values.stream()
                .filter(DocumentChunk.class::isInstance)
                .map(DocumentChunk.class::cast)
                .toList();
    }
}
