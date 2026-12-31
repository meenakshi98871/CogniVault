
package com.cognivault.agent;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import com.cognivault.document.AnswerGenerationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import com.cognivault.document.DocumentChunk;
import static org.mockito.Mockito.*;

@ExtendWith(OutputCaptureExtension.class)
class AgentOrchestrationServiceTest {
        private Logger serviceLogger;
        private ListAppender<ILoggingEvent> logAppender;

    private static final Map<String, Object> ANALYSIS =
            Map.of("reformulatedQuery", "reformulated question");
        private static final Map<String, Object> SIMPLE_ANALYSIS =
                Map.of(
                        "reformulatedQuery", "How many paid leaves do employees receive per year?",
                        "taskType", "simple"
                );

        private static final Map<String, Object> SIMPLE_RETRIEVAL_PLAN =
                Map.of(
                        "requiresRetrieval", true,
                        "requiresMemory", false,
                        "requiresTools", false,
                        "retrievalStrategy", "semantic",
                        "retrievalTopK", 3,
                        "steps", List.of(
                                Map.of(
                                        "agent", "Reasoning Agent",
                                        "action", "Explain"
                                )
                        )
                );

    private static final Map<String, Object> RETRIEVAL_PLAN =
            Map.of(
                    "requiresRetrieval", true,
                    "retrievalStrategy", "semantic",
                    "retrievalTopK", 3,
                    "steps", List.of(
                            Map.of(
                                    "agent", "Reasoning Agent",
                                    "action", "Explain"
                            )
                    )
            );

        private static final Map<String, Object> MEMORY_ONLY_PLAN =
            Map.of(
                    "requiresRetrieval", false,
                    "requiresMemory", true,
                    "retrievalStrategy", "memory",
                    "steps", List.of(Map.of("agent", "Memory Agent"))
            );

    private final QueryUnderstandingAgent understanding =
            mock(QueryUnderstandingAgent.class);

    private final PlanningAgent planning =
            mock(PlanningAgent.class);

    private final RetrievalAgent retrieval =
            mock(RetrievalAgent.class);

    private final ReasoningAgent reasoning =
            mock(ReasoningAgent.class);

    private final AnswerGenerationService answers =
            mock(AnswerGenerationService.class);

    private final MemoryAgent memory =
            mock(MemoryAgent.class);

    private final AgentExecutionLogRepository repository =
            mock(AgentExecutionLogRepository.class);

    private AgentOrchestrationService service;

    @BeforeEach
    void setUp() {
        service = new AgentOrchestrationService(
                understanding,
                planning,
                retrieval,
                reasoning,
                answers,
                memory,
                repository
        );
        serviceLogger = (Logger) LoggerFactory.getLogger(
        AgentOrchestrationService.class
);

                logAppender = new ListAppender<>();
                logAppender.start();

                serviceLogger.addAppender(logAppender);

        when(memory.retrieveRelevantMemories("question"))
                .thenReturn(List.of());

        when(understanding.understandQuery("question", ""))
                .thenReturn(ANALYSIS);
    }

    @Test
    void logsEveryStageOnSuccess(CapturedOutput output) {

        when(planning.createPlan(ANALYSIS))
                .thenReturn(RETRIEVAL_PLAN);

        when(retrieval.retrieve("reformulated question", 3))
                .thenReturn(Map.of(
                        "context", "ctx",
                        "retrievedChunks", List.of()
                ));

        when(reasoning.reason(
                "question",
                "ctx",
                "",
                "Explain"
        )).thenReturn("reasoning");

        when(answers.generateAnswer(
                "question",
                "ctx",
                "",
                "reasoning"
        )).thenReturn("answer");

        AgentWorkflowResult result = service.execute("question");

        assertNotNull(result);
        assertNotNull(result.executionId());
        assertFalse(result.executionId().isBlank());
        assertEquals("answer", result.answer());

        // Verify every expected agent was invoked.
        verify(memory).retrieveRelevantMemories("question");

        verify(understanding)
                .understandQuery("question", "");

        verify(planning)
                .createPlan(ANALYSIS);

        verify(retrieval)
                .retrieve("reformulated question", 3);

        verify(reasoning)
                .reason("question", "ctx", "", "Explain");

        verify(answers)
                .generateAnswer(
                        "question",
                        "ctx",
                        "",
                        "reasoning"
                );

        // Verify timing logs for every executed stage.
        for (String stage : List.of(
                "Memory Agent Retrieval",
                "Query Understanding Agent",
                "Planning Agent",
                "Retrieval Agent",
                "Reasoning Agent",
                "Answer Generation",
                "Total Orchestration"
        )) {
            assertTimed(output, stage, "completed");
        }
    }

@Test
void skipsReasoningForSimpleQuestionWithOneRetrievedChunk(
        CapturedOutput output
) {
    String question =
            "How many paid leaves do employees receive per year?";

    String context =
            "Employees receive 20 paid leaves per year.";

    DocumentChunk chunk = new DocumentChunk(
            "chunk-1",
            "company_policy.txt",
            1,
            context
    );

    when(memory.retrieveRelevantMemories(question))
            .thenReturn(List.of());

    when(understanding.understandQuery(question, ""))
            .thenReturn(SIMPLE_ANALYSIS);

    when(planning.createPlan(SIMPLE_ANALYSIS))
            .thenReturn(SIMPLE_RETRIEVAL_PLAN);

    when(retrieval.retrieve(question, 3))
            .thenReturn(Map.of(
                    "context", context,
                    "retrievedChunks", List.of(chunk)
            ));

    when(answers.generateAnswer(
            question,
            context,
            "",
            ""
    )).thenReturn(
            "Employees receive 20 paid leaves per year. [1]"
    );

    AgentWorkflowResult result = service.execute(question);

    assertNotNull(result);
    assertEquals(
            "Employees receive 20 paid leaves per year. [1]",
            result.answer()
    );
    assertEquals("", result.reasoning());

    verify(reasoning, never()).reason(
            anyString(),
            anyString(),
            anyString(),
            anyString()
    );

    verify(answers).generateAnswer(
            question,
            context,
            "",
            ""
    );

    assertTimed(output, "Reasoning Agent", "skipped");

    verify(repository).save(
            anyString(),
            argThat(step ->
                    step != null
                            && step.agent().equals("Reasoning Agent")
                            && step.status().equals("skipped")
            )
    );
}

@Test
void doesNotSkipReasoningWhenMultipleChunksAreRetrieved(
        CapturedOutput output
) {
    String question =
            "How many paid leaves do employees receive per year?";

    String context =
            "Employees receive 20 paid leaves per year. "
            + "Unused leaves may be carried forward.";

    DocumentChunk chunk1 = new DocumentChunk(
            "chunk-1", "company_policy.txt", 1,
            "Employees receive 20 paid leaves per year."
    );

    DocumentChunk chunk2 = new DocumentChunk(
            "chunk-2", "company_policy.txt", 2,
            "Unused leaves may be carried forward."
    );

    when(memory.retrieveRelevantMemories(question))
            .thenReturn(List.of());

    when(understanding.understandQuery(question, ""))
            .thenReturn(SIMPLE_ANALYSIS);

    when(planning.createPlan(SIMPLE_ANALYSIS))
            .thenReturn(SIMPLE_RETRIEVAL_PLAN);

    when(retrieval.retrieve(question, 3))
            .thenReturn(Map.of(
                    "context", context,
                    "retrievedChunks", List.of(chunk1, chunk2)
            ));

    when(reasoning.reason(
            question, context, "", "Explain"
    )).thenReturn("The evidence confirms 20 paid leaves.");

    when(answers.generateAnswer(
            question,
            context,
            "",
            "The evidence confirms 20 paid leaves."
    )).thenReturn(
            "Employees receive 20 paid leaves per year. [1]"
    );

    AgentWorkflowResult result = service.execute(question);

    assertNotNull(result);
    assertEquals(
        "The evidence confirms 20 paid leaves.",
        result.reasoning()
);
    verify(reasoning).reason(
            question, context, "", "Explain"
    );

    verify(answers).generateAnswer(
            question,
            context,
            "",
            "The evidence confirms 20 paid leaves."
    );

    assertTimed(output, "Reasoning Agent", "completed");
}

@Test
void doesNotSkipReasoningForComplexQuestion() {
    assertReasoningRetained(
            Map.of(
                    "reformulatedQuery", "Compare the leave policies",
                    "taskType", "complex"
            ),
            SIMPLE_RETRIEVAL_PLAN
    );
}

@Test
void doesNotSkipReasoningWhenPlanRequiresMemory() {
    Map<String, Object> plan = new java.util.HashMap<>(
            SIMPLE_RETRIEVAL_PLAN
    );
    plan.put("requiresMemory", true);

    assertReasoningRetained(SIMPLE_ANALYSIS, plan);
}

@Test
void doesNotSkipReasoningWhenPlanRequiresTools() {
    Map<String, Object> plan = new java.util.HashMap<>(
            SIMPLE_RETRIEVAL_PLAN
    );
    plan.put("requiresTools", true);

    assertReasoningRetained(SIMPLE_ANALYSIS, plan);
}

private void assertReasoningRetained(
        Map<String, Object> analysis,
        Map<String, Object> plan) {

    String question = "question";
    String context = "Employees receive 20 paid leaves per year.";

    DocumentChunk chunk = new DocumentChunk(
            "chunk-1",
            "company_policy.txt",
            1,
            context
    );

    when(memory.retrieveRelevantMemories(question))
            .thenReturn(List.of());

    when(understanding.understandQuery(question, ""))
            .thenReturn(analysis);

    when(planning.createPlan(analysis))
            .thenReturn(plan);

    when(retrieval.retrieve(anyString(), anyInt()))
            .thenReturn(Map.of(
                    "context", context,
                    "retrievedChunks", List.of(chunk)
            ));

    when(reasoning.reason(
            eq(question),
            eq(context),
            eq(""),
            anyString()
    )).thenReturn("Reasoning retained.");

    when(answers.generateAnswer(
            eq(question),
            eq(context),
            eq(""),
            eq("Reasoning retained.")
    )).thenReturn("Answer [1]");

    AgentWorkflowResult result = service.execute(question);

    assertEquals("Reasoning retained.", result.reasoning());

    verify(reasoning).reason(
            eq(question),
            eq(context),
            eq(""),
            anyString()
    );

    verify(answers).generateAnswer(
            question,
            context,
            "",
            "Reasoning retained."
    );
}



    @Test
    void retrievesDocumentsEvenWhenPlanMarksTheRequestMemoryOnly(
            CapturedOutput output) {
        String context = "The policy states refunds are available within 30 days.";
        DocumentChunk chunk = new DocumentChunk(
                "chunk-1", "refund-policy.txt", 0, context);

        when(planning.createPlan(ANALYSIS))
                .thenReturn(MEMORY_ONLY_PLAN);
        when(retrieval.retrieve("reformulated question", 5))
                .thenReturn(Map.of(
                        "context", context,
                        "retrievedChunks", List.of(chunk)));
        when(reasoning.reason(
                "question", context, "", "Answer the user's document question."))
                .thenReturn("Refunds are available within 30 days.");
        when(answers.generateAnswer(
                "question", context, "", "Refunds are available within 30 days."))
                .thenReturn("Refunds are available within 30 days. [1]");

        AgentWorkflowResult result = service.execute("question");

        assertNotNull(result);
        assertEquals("Refunds are available within 30 days. [1]", result.answer());
        verify(retrieval).retrieve("reformulated question", 5);
        verify(answers).generateAnswer(
                "question", context, "", "Refunds are available within 30 days.");

        assertTimed(output, "Retrieval Agent", "completed");
        assertTimed(output, "Answer Generation", "completed");
        assertTimed(output, "Total Orchestration", "completed");
    }

    @Test
    void retrievesWhenPlanFlagsConflict() {
        assertRetrievalRunsForQuestion(
                "What does the uploaded refund policy say?",
                Map.of(
                        "requiresRetrieval", false,
                        "retrievalStrategy", "semantic",
                        "requiresMemory", false
                ));
    }

    @Test
    void retrievesForDocumentQuestionWhenPlanDoesNotExplicitlyRequireMemory() {
        assertRetrievalRunsForQuestion(
                "What does the uploaded refund policy say?",
                Map.of(
                        "requiresRetrieval", false,
                        "retrievalStrategy", "none",
                        "requiresMemory", false
                ));
    }

    private void assertRetrievalRunsForQuestion(
            String question,
            Map<String, Object> plan) {
        String query = "refund policy";
        String context = "Refunds are available within 30 days.";
        DocumentChunk chunk = new DocumentChunk(
                "chunk-1", "refund-policy.txt", 0, context);
        Map<String, Object> analysis = Map.of(
                "reformulatedQuery", query,
                "taskType", "simple");

        when(memory.retrieveRelevantMemories(question)).thenReturn(List.of());
        when(understanding.understandQuery(question, "")).thenReturn(analysis);
        when(planning.createPlan(analysis)).thenReturn(plan);
        when(retrieval.retrieve(query, 5)).thenReturn(Map.of(
                "context", context,
                "retrievedChunks", List.of(chunk)));
        when(reasoning.reason(
                question,
                context,
                "",
                "Answer the user's document question."))
                .thenReturn("");
        when(answers.generateAnswer(question, context, "", ""))
                .thenReturn("Refunds are available within 30 days. [1]");

        service.execute(question);

        verify(retrieval).retrieve(query, 5);
        verify(answers).generateAnswer(question, context, "", "");
    }

    @Test
    void logsFailedStageAndPropagatesException(
            CapturedOutput output
    ) {

        IllegalStateException failure =
                new IllegalStateException("boom");

        when(planning.createPlan(ANALYSIS))
                .thenThrow(failure);

        IllegalStateException thrown = assertThrows(
                IllegalStateException.class,
                () -> service.execute("question")
        );

        // The original exception must be propagated unchanged.
        assertSame(failure, thrown);
        assertEquals("boom", thrown.getMessage());

        // Verify the failed stage and total execution were timed.
        assertTimed(output, "Planning Agent", "failed");
        assertTimed(output, "Total Orchestration", "failed");

        // Verify the failed stage was persisted.
        verify(repository).save(
                anyString(),
                argThat(step ->
                        step != null
                                && step.agent().equals("Planning Agent")
                                && step.status().equals("failed")
                )
        );

        // Verify execution stopped after the planning failure.
        verify(memory).retrieveRelevantMemories("question");

        verify(understanding)
                .understandQuery("question", "");

        verify(planning)
                .createPlan(ANALYSIS);

        verifyNoInteractions(retrieval, reasoning, answers);
    }

   
private static void assertTimed(
        CapturedOutput output,
        String stage,
        String status
) {
    Pattern pattern = Pattern.compile(
            "stage=\"" + Pattern.quote(stage)
                    + "\" status=" + Pattern.quote(status)
                    + " durationMs=\\d+"
    );

    assertTrue(
            pattern.matcher(output.getAll()).find(),
            "Missing timing log for stage: "
                    + stage + ", expected status: " + status
                    + "\nCaptured output:\n" + output.getAll()
    );
}

}
