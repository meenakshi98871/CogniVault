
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
import static org.mockito.Mockito.*;

@ExtendWith(OutputCaptureExtension.class)
class AgentOrchestrationServiceTest {
        private Logger serviceLogger;
        private ListAppender<ILoggingEvent> logAppender;

    private static final Map<String, Object> ANALYSIS =
            Map.of("reformulatedQuery", "reformulated question");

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

    private static final Map<String, Object> SKIP_RETRIEVAL_PLAN =
            Map.of(
                    "requiresRetrieval", false,
                    "retrievalStrategy", "none"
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
    void logsSkippedStagesWithoutCallingTheirAgents(
            CapturedOutput output
    ) {

        when(planning.createPlan(ANALYSIS))
                .thenReturn(SKIP_RETRIEVAL_PLAN);

        when(reasoning.reason(
                eq("question"),
                eq(""),
                eq(""),
                anyString()
        )).thenReturn("reasoning");

        AgentWorkflowResult result = service.execute("question");

        assertNotNull(result);
        assertNotNull(result.executionId());

        // Verify the planning path was executed.
        verify(memory).retrieveRelevantMemories("question");

        verify(understanding)
                .understandQuery("question", "");

        verify(planning)
                .createPlan(ANALYSIS);

        // Retrieval and answer generation must not be invoked.
        verifyNoInteractions(retrieval, answers);

        // Reasoning still runs, even when retrieval is skipped.
        verify(reasoning).reason(
                eq("question"),
                eq(""),
                eq(""),
                anyString()
        );

        // Verify skipped-stage timing logs.
        assertTimed(output, "Retrieval Agent", "skipped");
        assertTimed(output, "Answer Generation", "skipped");

        // Verify total orchestration completed successfully.
        assertTimed(output, "Total Orchestration", "completed");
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
