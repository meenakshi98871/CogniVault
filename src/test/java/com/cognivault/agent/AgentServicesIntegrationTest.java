package com.cognivault.agent;

import com.cognivault.document.AnswerGenerationService;
import com.cognivault.document.DocumentChunk;
import com.cognivault.document.DocumentStore;
import com.cognivault.document.EmbeddingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@EnabledIfEnvironmentVariable(
        named = "COGNIVAULT_REAL_SERVICES",
        matches = "true")
class AgentServicesIntegrationTest {

        @Autowired
        private DocumentStore documentStore;

        @Autowired
        private EmbeddingService embeddingService;

        @Autowired
        private AgentOrchestrationService orchestrationService;

        @Autowired
        private QueryUnderstandingAgent queryUnderstandingAgent;

        @Autowired
        private PlanningAgent planningAgent;

        @Autowired
        private ReasoningAgent reasoningAgent;

        @Autowired
        private AnswerGenerationService answerGenerationService;

        private String documentName;

        @BeforeEach
        void insertIntegrationDocument() {
                documentName = "agent-workflow-integration-" +
                                java.util.UUID.randomUUID() + ".txt";
                saveChunk(0, "The refund policy accepts requests within 30 days.");
                saveChunk(1, "The product warranty lasts for 2 years.");
        }

        @AfterEach
        void removeIntegrationChunks() {
                if (documentName != null) {
                        documentStore.deleteChunksByDocumentName(documentName);
                }
        }

    @Test
    @Timeout(120)
        void aiAndPythonServicesHandleGroundedAgentInputs() {
        String question = "What refund period does the policy specify?";
        String context = "[1] Source: refund-policy.txt, chunk 1\n"
                + "The policy allows a refund within 30 days.";

        Map<String, Object> analysis =
                queryUnderstandingAgent.understandQuery(question);
        Map<String, Object> plan = planningAgent.createPlan(analysis);
        String reasoning = reasoningAgent.reason(question, context);
        String answer = answerGenerationService.generateAnswer(question, context);
        List<Double> embedding = embeddingService.generateEmbedding(context);
        String memory = new TransformerSummarizerClient()
                .summarize("Question: " + question + " Answer: " + answer);

        assertTrue(analysis.get("reformulatedQuery") instanceof String);
        assertTrue(plan.get("steps") instanceof List<?>);
        assertFalse(reasoning.isBlank());
        assertFalse(answer.isBlank());
        assertTrue(answer.contains("[1]"));
        assertEquals(768, embedding.size());
        assertFalse(memory.isBlank());
    }

    @Test
    @Timeout(180)
    void fullWorkflowAnswersMultipleDocumentQuestionsWithSources() {
        AgentWorkflowResult refund = orchestrationService.execute(
                "What refund period does the policy specify?");
        AgentWorkflowResult warranty = orchestrationService.execute(
                "How long does the product warranty last?");

        assertTrue(refund.retrievedChunks().stream().anyMatch(chunk ->
                documentName.equals(chunk.getDocumentName())
                        && chunk.getChunkIndex() == 0));
        assertTrue(warranty.retrievedChunks().stream().anyMatch(chunk ->
                documentName.equals(chunk.getDocumentName())
                        && chunk.getChunkIndex() == 1));
        assertEquals(List.of(
                        "Memory Agent Retrieval",
                        "Query Understanding Agent",
                        "Planning Agent",
                        "Retrieval Agent",
                        "Reasoning Agent",
                        "Answer Generation",
                        "Memory Agent Persistence"),
                refund.executionLog().stream()
                        .map(AgentExecutionStep::agent)
                        .toList());
        assertFalse(refund.answer().isBlank());
        assertFalse(warranty.answer().isBlank());
        assertTrue(refund.answer().matches("(?s).*\\[\\d+].*"));
        assertTrue(warranty.answer().matches("(?s).*\\[\\d+].*"));
    }

    private void saveChunk(int index, String content) {
        DocumentChunk chunk = new DocumentChunk(
                "integration-" + index,
                documentName,
                index,
                content);
        documentStore.saveChunkWithEmbedding(
                chunk, embeddingService.generateEmbedding(content));
    }
}