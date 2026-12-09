package com.cognivault.conversation;

import com.cognivault.agent.MemoryAgent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConversationMemoryServiceTest {

    @Test
    void carriesPriorMemoryIntoWindowSummaryBeforeTrimmingMessages() {
        ConversationManager conversationManager = new ConversationManager();
        addTwentyMessages(conversationManager);
        SlidingWindowManager slidingWindowManager = new SlidingWindowManager();
        MemoryAgent memoryAgent = mock(MemoryAgent.class);
        when(memoryAgent.retrieveRelevantMemories(anyString()))
                .thenReturn(List.of(Map.of(
                        "content", "Earlier decision: ship next week.")));
        when(memoryAgent.createMemory(anyString()))
                .thenReturn("Decision is to ship next week; new details are pending.");
        ConversationMemoryService service = new ConversationMemoryService(
                conversationManager, slidingWindowManager, memoryAgent);

        assertTrue(service.processWindowIfNeeded());

        verify(memoryAgent).createMemory(org.mockito.ArgumentMatchers.argThat(text ->
                text.contains("Prior conversation memory:")
                        && text.contains("Earlier decision: ship next week.")
                        && text.contains("New messages to integrate:")
                        && text.contains("message 0")));
        assertFalse(conversationManager.getMessages().isEmpty());
        assertEquals("user", conversationManager.getMessages().get(0).getRole());
        assertEquals("message 9", conversationManager.getMessages().get(0).getContent());
    }

    @Test
    void preservesMessagesWhenWindowSummaryCannotBePersisted() {
        ConversationManager conversationManager = new ConversationManager();
        addTwentyMessages(conversationManager);
        List<ConversationMessage> before = conversationManager.getMessages();
        MemoryAgent memoryAgent = mock(MemoryAgent.class);
        when(memoryAgent.retrieveRelevantMemories(anyString())).thenReturn(List.of());
        when(memoryAgent.createMemory(anyString()))
                .thenThrow(new IllegalArgumentException("low-value summary"));
        ConversationMemoryService service = new ConversationMemoryService(
                conversationManager, new SlidingWindowManager(), memoryAgent);

        assertThrows(IllegalArgumentException.class, service::processWindowIfNeeded);

        assertEquals(before, conversationManager.getMessages());
    }

    private void addTwentyMessages(ConversationManager conversationManager) {
        for (int index = 0; index < 20; index++) {
            String role = index % 2 == 0 ? "assistant" : "user";
            conversationManager.addMessage(role, "message " + index);
        }
    }
}
