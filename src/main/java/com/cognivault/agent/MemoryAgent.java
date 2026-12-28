
package com.cognivault.agent;

import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class MemoryAgent {

    private static final Set<String> LOW_INFORMATION_TERMS = Set.of(
            "a", "an", "and", "are", "conversation", "discussed", "else",
            "facts", "general", "hello", "hi", "important", "information",
            "is", "it", "new", "no", "nothing", "noted", "okay", "ok",
            "remember", "significant", "thanks", "the", "there", "this",
            "to", "update", "we");

    private final TransformerSummarizerClient summarizerClient;
    private final MemoryRepository memoryRepository;

    public MemoryAgent(
            TransformerSummarizerClient summarizerClient,
            MemoryRepository memoryRepository) {
        this.summarizerClient = summarizerClient;
        this.memoryRepository = memoryRepository;
    }

    
public String createMemory(String information) {
    String summary = prepareMemory(information);
    storeMemory(summary);
    return summary.trim();
}

/** Summarizes and validates information without saving it. */
public String prepareMemory(String information) {
    if (information == null || information.isBlank()) {
        throw new IllegalArgumentException(
                "Information for memory cannot be empty.");
    }

    String summary = summarizerClient.summarize(information);

    if (summary == null || summary.isBlank() || isLowValueSummary(summary)) {
        throw new IllegalArgumentException(
                "The generated memory summary does not contain useful information.");
    }

    return summary;
}

/** Saves a validated summary if an equivalent memory does not exist. */
public void storeMemory(String summary) {
    if (summary == null || summary.isBlank()) {
        throw new IllegalArgumentException(
                "Memory summary cannot be empty.");
    }

    String normalizedSummary = summary.trim();

    boolean alreadyStored =
            memoryRepository.existsEquivalentMemory(normalizedSummary);

    if (!alreadyStored) {
        memoryRepository.saveMemory(normalizedSummary);
    }
}


    public List<Map<String, Object>> retrieveRelevantMemories(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }

        List<Map<String, Object>> relevant =
                memoryRepository.findRelevantMemories(query, 3);
        List<Map<String, Object>> filtered = filterRelevantMemories(query, relevant);

        if (!filtered.isEmpty()) {
            return filtered;
        }

        if (!relevant.isEmpty()) {
            return relevant;
        }

        if (isFollowUp(query)) {
            return memoryRepository.findRecentMemories(3);
        }

        return List.of();
    }

    private List<Map<String, Object>> filterRelevantMemories(
            String query, List<Map<String, Object>> memories) {

        if (memories.isEmpty()) {
            return List.of();
        }

        Set<String> queryTerms = tokenize(query);
        if (queryTerms.isEmpty()) {
            return memories;
        }

        return memories.stream()
                .filter(memory -> {
                    Object content = memory.get("content");
                    if (!(content instanceof String text)) {
                        return false;
                    }

                    String normalizedText = normalizeText(text);
                    if (normalizedText.isBlank()) {
                        return false;
                    }

                    long matches = queryTerms.stream()
                            .filter(term -> normalizedText.contains(term))
                            .count();

                    return matches > 0;
                })
                .limit(3)
                .toList();
    }

    private Set<String> tokenize(String text) {
        return Arrays.stream(normalizeText(text).split("\\s+"))
                .filter(term -> term.length() > 2)
                .collect(java.util.stream.Collectors.toCollection(HashSet::new));
    }

    private String normalizeText(String text) {
        return text.toLowerCase()
                .replaceAll("[^a-z0-9\\s]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private boolean isLowValueSummary(String summary) {
        String normalized = normalizeText(summary);
        Set<String> terms = tokenize(normalized);
        if (terms.isEmpty()) {
            return Set.of("ok", "okay", "hello", "hi", "thanks", "yes", "no")
                    .contains(normalized);
        }
        return terms.stream()
                .allMatch(LOW_INFORMATION_TERMS::contains);
    }

    private boolean isFollowUp(String query) {
        return query.toLowerCase().matches(
                ".*(\\b(it|they|them|that|those|this|these|there|then|also|more|previous|earlier|above)\\b).*"
        );
    }
}
