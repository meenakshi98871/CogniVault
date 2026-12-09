package com.cognivault.conversation;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SlidingWindowManagerTest {

    @Test
    void keepsWholeUserAssistantTurnAtWindowBoundary() {
        SlidingWindowManager manager = new SlidingWindowManager();
        List<ConversationMessage> messages = new ArrayList<>();
        for (int index = 0; index < 20; index++) {
            String role = index % 2 == 0 ? "assistant" : "user";
            messages.add(new ConversationMessage(role, "message " + index));
        }

        List<ConversationMessage> recent = manager.getRecentMessages(messages);
        List<ConversationMessage> summarized =
                manager.getMessagesToSummarize(messages);

        assertEquals("user", recent.get(0).getRole());
        assertEquals("message 9", recent.get(0).getContent());
        assertEquals(9, summarized.size());
        assertEquals("assistant", summarized.get(summarized.size() - 1).getRole());
    }

    @Test
    void movesWindowBoundaryBackToStartOfTurnWhenBoundaryIsToolMessage() {
        SlidingWindowManager manager = new SlidingWindowManager();
        List<ConversationMessage> messages = new ArrayList<>();
        for (int index = 0; index < 20; index++) {
            String role = index == 9 ? "user"
                    : index == 10 ? "tool" : "assistant";
            messages.add(new ConversationMessage(role, "message " + index));
        }

        List<ConversationMessage> recent = manager.getRecentMessages(messages);
        List<ConversationMessage> summarized =
                manager.getMessagesToSummarize(messages);

        assertEquals("user", recent.get(0).getRole());
        assertEquals("message 9", recent.get(0).getContent());
        assertEquals(9, summarized.size());
    }
}