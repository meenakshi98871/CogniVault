
package com.cognivault.conversation;

import com.cognivault.agent.MemoryAgent;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class ConversationMemoryService {

    private final ConversationManager conversationManager;
    private final SlidingWindowManager slidingWindowManager;
    private final MemoryAgent memoryAgent;

    public ConversationMemoryService(
            ConversationManager conversationManager,
            SlidingWindowManager slidingWindowManager,
            MemoryAgent memoryAgent) {

        this.conversationManager = conversationManager;
        this.slidingWindowManager = slidingWindowManager;
        this.memoryAgent = memoryAgent;
    }

    public synchronized boolean processWindowIfNeeded() {
        List<ConversationMessage> messages =
                conversationManager.getPendingMessages();

        if (!slidingWindowManager.shouldSlide(messages)) {
            return false;
        }

        List<ConversationMessage> oldMessages =
                slidingWindowManager.getMessagesToSummarize(messages);

        if (oldMessages.isEmpty()) {
            return false;
        }

        String textToSummarize = oldMessages.stream()
                .map(message ->
                        message.getRole() + ": " + message.getContent())
                .collect(Collectors.joining("\n"));

        
        String priorMemory = memoryAgent.retrieveRelevantMemories(textToSummarize)
        .stream()
        .map(memory -> memory.get("content"))
        .filter(String.class::isInstance)
        .map(String.class::cast)
        .filter(content -> !content.isBlank())
        .collect(Collectors.joining("\n"));

        if (!priorMemory.isBlank()) {
            textToSummarize = "Prior conversation memory:\n" + priorMemory
                    + "\n\nNew messages to integrate:\n" + textToSummarize;
        }

        // The slow summarization call happens outside the conversation lock.
        String summary = memoryAgent.prepareMemory(textToSummarize);

        // Persist only if this exact pending batch is still current.
        return conversationManager.commitSummary(
                oldMessages, () -> memoryAgent.storeMemory(summary));
    }
}
