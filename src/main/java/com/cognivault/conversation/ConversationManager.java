
package com.cognivault.conversation;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Service
public class ConversationManager {

    // Every message is retained; the first summarizedCount are already stored.
    private final List<ConversationMessage> messages = new ArrayList<>();
    private int summarizedCount;

    public synchronized void addMessage(String role, String content) {
        if (role == null || role.isBlank()) {
            throw new IllegalArgumentException("Message role cannot be empty.");
        }

        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("Message content cannot be empty.");
        }

        messages.add(new ConversationMessage(role, content));
    }

    public synchronized List<ConversationMessage> getMessages() {
        return getPendingMessages();
    }

    public synchronized List<ConversationMessage> getPendingMessages() {
        return Collections.unmodifiableList(
                new ArrayList<>(messages.subList(summarizedCount, messages.size())));
    }

    public synchronized List<ConversationMessage> getAllMessages() {
        return Collections.unmodifiableList(new ArrayList<>(messages));
    }

    /**
     * Persists a pending batch and advances the active window only when the
     * batch is still current. A failed persistence leaves the batch pending.
     */
    public synchronized boolean commitSummary(
            List<ConversationMessage> batch, Runnable persist) {
        int size = batch.size();
        if (size == 0 || size > messages.size() - summarizedCount) {
            return false;
        }

        for (int index = 0; index < size; index++) {
            if (messages.get(summarizedCount + index) != batch.get(index)) {
                return false;
            }
        }

        persist.run();
        summarizedCount += size;
        return true;
    }

    public synchronized void clearConversation() {
        messages.clear();
        summarizedCount = 0;
    }

}
