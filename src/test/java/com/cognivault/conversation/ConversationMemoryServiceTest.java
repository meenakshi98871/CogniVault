
package com.cognivault.conversation;

import com.cognivault.agent.MemoryAgent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class ConversationMemoryServiceTest {

    private final ConversationManager manager = new ConversationManager();
    private final MemoryAgent memoryAgent = mock(MemoryAgent.class);

    private final ConversationMemoryService service =
            new ConversationMemoryService(
                    manager,
                    new SlidingWindowManager(),
                    memoryAgent
            );

    @BeforeEach
    void setUp() {
        when(memoryAgent.retrieveRelevantMemories(anyString()))
                .thenReturn(List.of());
    }

    private void add(int from, int to) {
        for (int i = from; i < to; i++) {
            manager.addMessage(
                    i % 2 == 0 ? "user" : "assistant",
                    "message-" + i
            );
        }
    }

    private static List<String> contents(
            List<ConversationMessage> messages) {
        return messages.stream()
                .map(ConversationMessage::getContent)
                .toList();
    }

    @Test
    void successfulSummaryRetainsOriginalMessagesAndAdvancesWindow() {
        add(0, 20);
        when(memoryAgent.prepareMemory(anyString()))
                .thenReturn("summary");

        assertTrue(service.processWindowIfNeeded());

        assertEquals(20, manager.getAllMessages().size());
        assertEquals(10, manager.getPendingMessages().size());
        assertEquals("message-10",
                manager.getPendingMessages().get(0).getContent());

        verify(memoryAgent).storeMemory("summary");
    }

    @Test
    void windowBoundaryRemainsAlignedWithUserMessage() {
        for (int i = 0; i < 20; i++) {
            manager.addMessage(
                    i % 2 == 0 ? "assistant" : "user",
                    "message-" + i
            );
        }

        when(memoryAgent.prepareMemory(anyString()))
                .thenReturn("summary");

        assertTrue(service.processWindowIfNeeded());

        assertEquals(11, manager.getPendingMessages().size());
        assertEquals("message-9",
                manager.getPendingMessages().get(0).getContent());
    }

    @Test
    void sameBatchIsNeverSummarizedTwice() {
        add(0, 20);
        when(memoryAgent.prepareMemory(anyString()))
                .thenReturn("summary");

        assertTrue(service.processWindowIfNeeded());
        assertFalse(service.processWindowIfNeeded());

        add(20, 30);

        assertTrue(service.processWindowIfNeeded());

        ArgumentCaptor<String> text =
                ArgumentCaptor.forClass(String.class);

        verify(memoryAgent, times(2)).prepareMemory(text.capture());

        assertTrue(text.getValue().startsWith("user: message-10\n"));
        assertFalse(text.getValue().contains("message-9\n"));
    }

    @Test
    void failedSummaryLeavesOriginalMessagesPending() {
        add(0, 20);

        when(memoryAgent.prepareMemory(anyString()))
                .thenThrow(new IllegalArgumentException("Summary failed"));

        assertThrows(
                IllegalArgumentException.class,
                service::processWindowIfNeeded
        );

        assertEquals(20, manager.getPendingMessages().size());
        assertEquals(20, manager.getAllMessages().size());

        verify(memoryAgent, never()).storeMemory(anyString());
    }

    @Test
    void messageAddedDuringSummarizationRemainsPending()
            throws Exception {

        add(0, 20);

        CountDownLatch summarizing = new CountDownLatch(1);
        CountDownLatch added = new CountDownLatch(1);

        when(memoryAgent.prepareMemory(anyString())).thenAnswer(call -> {
            summarizing.countDown();
            assertTrue(added.await(5, TimeUnit.SECONDS));
            return "summary";
        });

        CompletableFuture<Boolean> processing =
                CompletableFuture.supplyAsync(
                        service::processWindowIfNeeded
                );

        assertTrue(summarizing.await(5, TimeUnit.SECONDS));

        manager.addMessage("user", "late message");
        added.countDown();

        assertTrue(processing.get(5, TimeUnit.SECONDS));

        List<String> pending = contents(manager.getPendingMessages());

        assertEquals(11, pending.size());
        assertEquals("late message", pending.get(10));
    }

    @Test
    void clearingConversationDuringSummarizationRejectsStaleSummary() {
        add(0, 20);

        when(memoryAgent.prepareMemory(anyString())).thenAnswer(call -> {
            manager.clearConversation();
            return "stale summary";
        });

        assertFalse(service.processWindowIfNeeded());

        verify(memoryAgent, never()).storeMemory(anyString());
        assertTrue(manager.getAllMessages().isEmpty());
    }

    @Test
    void replacingConversationWithIdenticalMessagesRejectsStaleSummary() {
        add(0, 20);

        when(memoryAgent.prepareMemory(anyString())).thenAnswer(call -> {
            manager.clearConversation();
            add(0, 20);
            return "stale summary";
        });

        assertFalse(service.processWindowIfNeeded());

        verify(memoryAgent, never()).storeMemory(anyString());
        assertEquals(20, manager.getPendingMessages().size());
    }

    @Test
    void emptyBatchIsNeverPersisted() {
        add(0, 20);

        assertFalse(manager.commitSummary(
                List.of(),
                () -> memoryAgent.storeMemory("summary")
        ));

        verify(memoryAgent, never()).storeMemory(anyString());
    }
}
