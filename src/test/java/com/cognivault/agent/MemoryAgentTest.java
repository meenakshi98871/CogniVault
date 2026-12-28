package com.cognivault.agent;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MemoryAgentTest {

    @Test
    void persistsSummariesAndRetrievesRelevantMemory() {
        TransformerSummarizerClient summarizer =
                mock(TransformerSummarizerClient.class);
        MemoryRepository repository = mock(MemoryRepository.class);
        MemoryAgent agent = new MemoryAgent(summarizer, repository);
        List<Map<String, Object>> expected = List.of(
                Map.of("id", 1L, "content", "Refund period is 30 days."));

        when(summarizer.summarize("Question and answer"))
                .thenReturn("Refund period is 30 days.");
        when(repository.findRelevantMemories("refund period", 3))
                .thenReturn(expected);

        assertEquals("Refund period is 30 days.",
                agent.createMemory("Question and answer"));
        assertEquals(expected,
                agent.retrieveRelevantMemories("refund period"));
        verify(repository).saveMemory("Refund period is 30 days.");
    }

    @Test
    void preparesSummaryWithoutPersistingIt() {
        TransformerSummarizerClient summarizer =
                mock(TransformerSummarizerClient.class);
        MemoryRepository repository = mock(MemoryRepository.class);
        MemoryAgent agent = new MemoryAgent(summarizer, repository);
        when(summarizer.summarize("raw conversation"))
                .thenReturn("Decision: ship Friday.");

        assertEquals("Decision: ship Friday.",
                agent.prepareMemory("raw conversation"));

        verify(repository, never()).saveMemory(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void storesPreparedSummaryOnlyOnce() {
        TransformerSummarizerClient summarizer =
                mock(TransformerSummarizerClient.class);
        MemoryRepository repository = mock(MemoryRepository.class);
        MemoryAgent agent = new MemoryAgent(summarizer, repository);
        when(repository.existsEquivalentMemory("Decision: ship Friday."))
                .thenReturn(false);

        agent.storeMemory("Decision: ship Friday.");

        verify(repository).saveMemory("Decision: ship Friday.");
    }

    @Test
    void usesRecentMemoryWhenFollowUpHasNoLexicalMatch() {
        TransformerSummarizerClient summarizer =
                mock(TransformerSummarizerClient.class);
        MemoryRepository repository = mock(MemoryRepository.class);
        MemoryAgent agent = new MemoryAgent(summarizer, repository);
        List<Map<String, Object>> recent = List.of(
                Map.of("id", 4L, "content", "Refund period is 30 days."));
        when(repository.findRelevantMemories("What about it?", 3))
                .thenReturn(List.of());
        when(repository.findRecentMemories(3)).thenReturn(recent);

        assertEquals(recent, agent.retrieveRelevantMemories("What about it?"));
        verify(repository).findRecentMemories(3);
    }

    @Test
    void filtersIrrelevantMemoriesWhenQueryHasOnlyWeakMatches() {
        TransformerSummarizerClient summarizer =
                mock(TransformerSummarizerClient.class);
        MemoryRepository repository = mock(MemoryRepository.class);
        MemoryAgent agent = new MemoryAgent(summarizer, repository);
        List<Map<String, Object>> returned = List.of(
                Map.of("id", 1L, "content", "The weather is sunny today."),
                Map.of("id", 2L, "content", "Refund policy allows returns within 30 days."),
                Map.of("id", 3L, "content", "The meeting starts at 9 AM."));

        when(repository.findRelevantMemories("refund policy", 3))
                .thenReturn(returned);

        List<Map<String, Object>> result = agent.retrieveRelevantMemories("refund policy");

        assertEquals(1, result.size());
        assertEquals("Refund policy allows returns within 30 days.", result.get(0).get("content"));
    }

    @Test
    void doesNotPersistDuplicateSummaries() {
        TransformerSummarizerClient summarizer =
                mock(TransformerSummarizerClient.class);
        MemoryRepository repository = mock(MemoryRepository.class);
        MemoryAgent agent = new MemoryAgent(summarizer, repository);
        when(summarizer.summarize("new conversation"))
                .thenReturn("Refund period is 30 days.");
        when(repository.existsEquivalentMemory("Refund period is 30 days."))
                .thenReturn(true);

        assertEquals("Refund period is 30 days.",
                agent.createMemory("new conversation"));

        verify(repository, never()).saveMemory("Refund period is 30 days.");
    }

    @Test
    void rejectsLowInformationSummaryWithoutPersistingIt() {
        TransformerSummarizerClient summarizer =
                mock(TransformerSummarizerClient.class);
        MemoryRepository repository = mock(MemoryRepository.class);
        MemoryAgent agent = new MemoryAgent(summarizer, repository);
        when(summarizer.summarize("unimportant chatter"))
                .thenReturn("Nothing important.");

        assertThrows(IllegalArgumentException.class,
                () -> agent.createMemory("unimportant chatter"));

        verify(repository, never()).saveMemory("Nothing important.");
    }

@Test
void trimsSummaryBeforeDuplicateCheckAndPersistence() {
    TransformerSummarizerClient summarizer =
            mock(TransformerSummarizerClient.class);
    MemoryRepository repository = mock(MemoryRepository.class);
    MemoryAgent agent = new MemoryAgent(summarizer, repository);

    when(repository.existsEquivalentMemory("Decision: ship Friday."))
            .thenReturn(false);

    agent.storeMemory("  Decision: ship Friday.  ");

    verify(repository).existsEquivalentMemory("Decision: ship Friday.");
    verify(repository).saveMemory("Decision: ship Friday.");
}

@Test
void rejectsBlankSummaryWithoutCheckingDatabase() {
    TransformerSummarizerClient summarizer =
            mock(TransformerSummarizerClient.class);
    MemoryRepository repository = mock(MemoryRepository.class);
    MemoryAgent agent = new MemoryAgent(summarizer, repository);

    assertThrows(
            IllegalArgumentException.class,
            () -> agent.storeMemory("   ")
    );

    verifyNoInteractions(repository);
}

@Test
void createMemoryReturnsTrimmedSummaryAndPersistsTrimmedValue() {
    TransformerSummarizerClient summarizer =
            mock(TransformerSummarizerClient.class);
    MemoryRepository repository = mock(MemoryRepository.class);
    MemoryAgent agent = new MemoryAgent(summarizer, repository);

    when(summarizer.summarize("raw conversation"))
            .thenReturn("  Decision: ship Friday.  ");

    when(repository.existsEquivalentMemory("Decision: ship Friday."))
            .thenReturn(false);

    assertEquals(
            "Decision: ship Friday.",
            agent.createMemory("raw conversation")
    );

    verify(repository).existsEquivalentMemory("Decision: ship Friday.");
    verify(repository).saveMemory("Decision: ship Friday.");
}

}
