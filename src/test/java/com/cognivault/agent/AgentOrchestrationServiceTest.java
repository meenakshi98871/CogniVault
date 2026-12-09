package com.cognivault.agent;

import com.cognivault.document.AnswerGenerationService;
import com.cognivault.document.DocumentChunk;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentOrchestrationServiceTest {

    @Mock
    private QueryUnderstandingAgent queryUnderstandingAgent;
    @Mock
    private PlanningAgent planningAgent;
    @Mock
    private RetrievalAgent retrievalAgent;
    @Mock
    private ReasoningAgent reasoningAgent;
    @Mock
    private AnswerGenerationService answerGenerationService;
    @Mock
    private MemoryAgent memoryAgent;
    @Mock
    private AgentExecutionLogRepository executionLogRepository;

    private AgentOrchestrationService orchestrationService;

    @BeforeEach
    void setUp() {
        orchestrationService = new AgentOrchestrationService(
                queryUnderstandingAgent,
                planningAgent,
                retrievalAgent,
                reasoningAgent,
                answerGenerationService,
                memoryAgent,
                executionLogRepository);
    }

    @Test
    void executesDocumentQuestionAgentsInOrder() {
        String question = "What is the refund period?";
        Map<String, Object> analysis = Map.of(
                "intent", "find refund period",
                "reformulatedQuery", "refund policy period");
        Map<String, Object> plan = Map.of(
                "goal", "Answer from uploaded documents",
                "steps", List.of(Map.of(
                        "step", 1,
                        "agent", "Retrieval Agent",
                        "action", "Find refund terms",
                        "dependsOn", List.of())));
        DocumentChunk chunk = new DocumentChunk(
                "chunk-1", "policy.txt", 0,
                "Customers may request a refund within 30 days.");

        when(queryUnderstandingAgent.understandQuery(question, ""))
                .thenReturn(analysis);
        when(memoryAgent.retrieveRelevantMemories(question))
                .thenReturn(List.of());
        when(planningAgent.createPlan(analysis)).thenReturn(plan);
        when(retrievalAgent.retrieve("refund policy period", 5))
                .thenReturn(Map.of(
                        "query", "refund policy period",
                        "retrievedChunks", List.of(chunk),
                        "chunkCount", 1,
                        "context", chunk.getContent()));
        String reasoning = "The document states the period is 30 days.";
        when(reasoningAgent.reason(
                question, chunk.getContent(), "",
                "Answer the user's document question."))
                .thenReturn(reasoning);
        when(answerGenerationService.generateAnswer(
                eq(question), contains("Customers may request a refund"),
                eq(""), eq(reasoning)))
                .thenReturn("The refund period is 30 days.");
        when(memoryAgent.createMemory(contains(question)))
                .thenReturn("Refund period: 30 days.");

        AgentWorkflowResult result = orchestrationService.execute(question);

        assertEquals("The refund period is 30 days.", result.answer());
        assertEquals(1, result.retrievedChunks().size());
        assertEquals(7, result.executionLog().size());
        assertTrue(result.executionLog().get(1).agent()
                .equals("Query Understanding Agent"));
        assertEquals("Memory Agent Persistence",
                result.executionLog().get(6).agent());

        InOrder sequence = inOrder(
                memoryAgent,
                queryUnderstandingAgent,
                planningAgent,
                retrievalAgent,
                reasoningAgent,
                answerGenerationService,
                memoryAgent);
        sequence.verify(memoryAgent).retrieveRelevantMemories(question);
        sequence.verify(queryUnderstandingAgent)
                .understandQuery(question, "");
        sequence.verify(planningAgent).createPlan(analysis);
        sequence.verify(retrievalAgent).retrieve("refund policy period", 5);
        sequence.verify(reasoningAgent).reason(
                question, chunk.getContent(), "",
                "Answer the user's document question.");
        sequence.verify(answerGenerationService).generateAnswer(
                eq(question), contains("Customers may request a refund"),
                eq(""), eq(reasoning));
        sequence.verify(memoryAgent).createMemory(contains(question));
        verify(executionLogRepository).save(
                eq(result.executionId()), eq(result.executionLog().get(0)));
    }

    @Test
    void returnsGroundedNoContextAnswerWhenRetrievalIsEmpty() {
        String question = "What is the warranty period?";
        Map<String, Object> analysis = Map.of(
                "intent", "find warranty period",
                "reformulatedQuery", "warranty period");
        Map<String, Object> plan = Map.of(
                "goal", "Answer from uploaded documents",
                "steps", List.of(Map.of(
                        "step", 1,
                        "agent", "Retrieval Agent",
                        "action", "Find warranty terms",
                        "dependsOn", List.of())));
        String fallbackReasoning =
                "The provided documents do not contain enough information to answer this question.";

        when(queryUnderstandingAgent.understandQuery(question, ""))
                .thenReturn(analysis);
        when(memoryAgent.retrieveRelevantMemories(question))
                .thenReturn(List.of());
        when(planningAgent.createPlan(analysis)).thenReturn(plan);
        when(retrievalAgent.retrieve("warranty period", 5))
                .thenReturn(Map.of(
                        "query", "warranty period",
                        "retrievedChunks", List.of(),
                        "chunkCount", 0,
                        "context", ""));
        when(reasoningAgent.reason(
                question, "", "", "Answer the user's document question."))
                .thenReturn(fallbackReasoning);
        when(memoryAgent.createMemory(contains(question)))
                .thenReturn("No warranty information was found.");

        AgentWorkflowResult result = orchestrationService.execute(question);

        assertEquals(fallbackReasoning, result.answer());
        assertTrue(result.retrievedChunks().isEmpty());
        assertEquals("no_context", result.executionLog().get(3).status());
        verifyNoInteractions(answerGenerationService);

        InOrder sequence = inOrder(
                memoryAgent,
                queryUnderstandingAgent,
                planningAgent,
                retrievalAgent,
                reasoningAgent,
                memoryAgent);
        sequence.verify(memoryAgent).retrieveRelevantMemories(question);
        sequence.verify(queryUnderstandingAgent)
                .understandQuery(question, "");
        sequence.verify(planningAgent).createPlan(analysis);
        sequence.verify(retrievalAgent).retrieve("warranty period", 5);
        sequence.verify(reasoningAgent).reason(
                question, "", "", "Answer the user's document question.");
        sequence.verify(memoryAgent).createMemory(contains(question));
    }

    @Test
    void usesRelevantMemoryWhenDocumentContextIsEmpty() {
        String question = "What is the refund policy?";
        Map<String, Object> analysis = Map.of(
                "intent", "retrieve refund policy",
                "reformulatedQuery", "refund policy");
        Map<String, Object> plan = Map.of(
                "goal", "Answer from memory if documents are missing",
                "steps", List.of(Map.of(
                        "step", 1,
                        "agent", "Retrieval Agent",
                        "action", "Check for matching document evidence",
                        "dependsOn", List.of())));
        String memoryContext = "Previous conversation: refunds are allowed within 30 days.";
        String reasoning = "The memory states refunds are allowed within 30 days.";

        when(queryUnderstandingAgent.understandQuery(question, memoryContext))
                .thenReturn(analysis);
        when(memoryAgent.retrieveRelevantMemories(question))
                .thenReturn(List.of(Map.of("content", memoryContext)));
        when(planningAgent.createPlan(analysis)).thenReturn(plan);
        when(retrievalAgent.retrieve("refund policy", 5))
                .thenReturn(Map.of(
                        "query", "refund policy",
                        "retrievedChunks", List.of(),
                        "chunkCount", 0,
                        "context", ""));
        when(reasoningAgent.reason(
                question, "", memoryContext, "Answer the user's document question."))
                .thenReturn(reasoning);
        when(answerGenerationService.generateAnswer(
                eq(question), eq(""), eq(memoryContext), eq(reasoning)))
                .thenReturn("Refunds are allowed within 30 days.");
        when(memoryAgent.createMemory(contains(question)))
                .thenReturn("Refund policy: refunds are allowed within 30 days.");

        AgentWorkflowResult result = orchestrationService.execute(question);

        assertEquals("Refunds are allowed within 30 days.", result.answer());
        assertEquals("completed", result.executionLog().get(3).status());
        verify(answerGenerationService).generateAnswer(
                eq(question), eq(""), eq(memoryContext), eq(reasoning));
    }

    @Test
    void respectsMemoryOnlyPlanStrategyAndRecordsTiming() {
        String question = "What did we decide earlier?";
        String memoryContext = "Earlier we agreed to ship next week.";
        String reasoning = "The conversation memory says we agreed to ship next week.";
        Map<String, Object> analysis = Map.of(
                "intent", "follow up on previous decision",
                "reformulatedQuery", question);
        Map<String, Object> plan = Map.of(
                "goal", "Answer from memory",
                "steps", List.of(Map.of(
                        "step", 1,
                        "agent", "Memory Agent",
                        "action", "Retrieve relevant conversation memory",
                        "dependsOn", List.of())),
                "executionStrategy", "sequential",
                "requiresRetrieval", false,
                "retrievalStrategy", "memory",
                "retrievalTopK", 3,
                "requiresMemory", true,
                "requiresTools", false);

        when(queryUnderstandingAgent.understandQuery(question, memoryContext))
                .thenReturn(analysis);
        when(memoryAgent.retrieveRelevantMemories(question))
                .thenReturn(List.of(Map.of("content", memoryContext)));
        when(planningAgent.createPlan(analysis)).thenReturn(plan);
        when(reasoningAgent.reason(
                question, "", memoryContext, "Answer the user's document question."))
                .thenReturn(reasoning);
        when(answerGenerationService.generateAnswer(
                eq(question), eq(""), eq(memoryContext), eq(reasoning)))
                .thenReturn("We agreed to ship next week.");
        when(memoryAgent.createMemory(contains(question)))
                .thenReturn("Decision: ship next week.");

        AgentWorkflowResult result = orchestrationService.execute(question);

        assertEquals("We agreed to ship next week.", result.answer());
        assertTrue(result.executionLog().stream().anyMatch(step ->
                step.agent().equals("Retrieval Agent")
                && step.status().equals("skipped")));
        assertTrue(result.executionLog().stream().anyMatch(step ->
                step.output().contains("\"input\"")
                && step.output().contains("\"durationMs\"")));
        verify(retrievalAgent, never()).retrieve(anyString(), anyInt());
    }
}