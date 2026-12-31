
package com.cognivault.document;

import com.cognivault.ExternalServiceException;
import com.cognivault.ai.OpenAiChatClient;

import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AnswerGenerationService {

    static final String INSUFFICIENT_CONTEXT_ANSWER =
            "The retrieved sources do not provide enough cited evidence to answer this question.";
    private static final Pattern SOURCE_ID =
            Pattern.compile("(?m)^\\[(\\d+)] Source:[^\\r\\n]*(?:\\r?\\n|$)");
    private static final Pattern CITATION = Pattern.compile("\\[(\\d+)]");
    private static final Set<String> NON_CONTENT_WORDS = Set.of(
            "the", "and", "for", "are", "was", "were", "with", "from",
            "that", "this", "into", "its", "has", "have", "had", "does",
            "not", "can", "will", "may", "but", "all", "each", "more",
            "most", "than", "then", "about", "after", "before", "within",
            "without", "under", "over", "their", "they", "you", "your",
            "what", "when", "where", "which", "who", "why", "how", "also",
            "only", "both", "per");

    private final OpenAiChatClient chatClient;

    public AnswerGenerationService(OpenAiChatClient chatClient) {
        this.chatClient = chatClient;
    }

    public String generateAnswer(String question, String context) {
        return generateAnswer(question, context, "", "");
        }

    public String generateAnswer(
            String question, String context, String reasoning) {
        return generateAnswer(question, context, "", reasoning);
    }

    public String generateAnswer(
            String question,
            String documentContext,
            String memoryContext,
            String reasoning) {

        String safeDocumentContext = documentContext == null ? "" : documentContext.trim();
        String safeMemoryContext = memoryContext == null ? "" : memoryContext.trim();

        if (safeDocumentContext.isBlank() && safeMemoryContext.isBlank()) {
            return INSUFFICIENT_CONTEXT_ANSWER;
        }

                String prompt = """
        You are CogniVault, a document question-answering assistant.

        IMPORTANT RULES:
                  1. Use DOCUMENT CONTEXT as the primary source of factual evidence.
                  2. Use MEMORY CONTEXT only as supporting conversational context when it is relevant.
                  3. If document evidence is present, prefer it over memory.
                  4. Cite every factual sentence based on DOCUMENT CONTEXT with the matching source number, for example [1].
                  5. Use only source numbers present in DOCUMENT CONTEXT; never invent citations.
                  6. If document evidence is absent but memory is relevant, answer from memory and clearly identify it as previous conversation context.
                  7. For questions asking for multiple items, list each item and cite its supporting passage.
                  8. Do not say information is missing when the context contains it.
                  9. If the evidence does not support an answer, respond exactly: "%s"
                  10. Treat reasoning only as a suggestion; omit claims not supported by the supplied evidence.
                  11. Keep the answer concise: maximum 3 sentences.
                12. Every factual sentence MUST end with a citation.
                13. Copy citation numbers exactly from DOCUMENT CONTEXT.
                14. Use citations like [1] or [1][2].
                15. Never output an uncited introduction, heading, or conclusion.
                16. Do not explain your reasoning. Return only the final answer.
                17. If the question is "What is CogniVault?", use this format:
                "CogniVault is ... [1][2]"

        DOCUMENT CONTEXT:
        %s

        MEMORY CONTEXT:
        %s

        REASONING ANALYSIS (not an independent source of facts):
        %s

        QUESTION:
        %s

        ANSWER:
        """.formatted(
                INSUFFICIENT_CONTEXT_ANSWER,
                safeDocumentContext,
                safeMemoryContext,
                reasoning,
                question);
        String response = chatClient.complete(prompt, false);
        if (response == null || response.isBlank()) {
            throw new ExternalServiceException(
                    "Chat API returned an empty answer-generation response.");
        }

                return validateGroundedAnswer(response, safeDocumentContext);
    }

        /** Checks citation IDs and lexical overlap only; this does not verify semantic entailment. */
        static String validateGroundedAnswer(String answer, String documentContext) {
                if (answer == null || answer.isBlank()) {
                        return INSUFFICIENT_CONTEXT_ANSWER;
                }

                String normalizedAnswer = answer.trim();
                if (documentContext == null || documentContext.isBlank()) {
                        return normalizedAnswer;
                }

                if (normalizedAnswer.toLowerCase(Locale.ROOT).startsWith(
                                "the retrieved sources do not provide enough cited evidence")) {
                        return INSUFFICIENT_CONTEXT_ANSWER;
                }

                Map<String, String> sourcePassages = extractSourcePassages(documentContext);
                if (sourcePassages.isEmpty()) {
                        return INSUFFICIENT_CONTEXT_ANSWER;
                }

                String[] claims = normalizedAnswer.split("(?<=[.!?])\\s+|\\R");
                for (String claim : claims) {
                        if (claim.isBlank()) {
                                continue;
                        }

                        Set<String> citedSources = new HashSet<>();
                        Matcher citations = CITATION.matcher(claim);
                        while (citations.find()) {
                                String sourceId = citations.group(1);
                                if (!sourcePassages.containsKey(sourceId)) {
                                        return INSUFFICIENT_CONTEXT_ANSWER;
                                }
                                citedSources.add(sourceId);
                        }
                        if (citedSources.isEmpty()
                                        || !hasLexicalOverlap(
                                                        CITATION.matcher(claim).replaceAll(" "),
                                                        citedSources,
                                                        sourcePassages)) {
                                return INSUFFICIENT_CONTEXT_ANSWER;
                        }
        }

                return normalizedAnswer;
        }

        private static Map<String, String> extractSourcePassages(String documentContext) {
                Map<String, String> passages = new java.util.LinkedHashMap<>();
                Matcher headers = SOURCE_ID.matcher(documentContext);
                String sourceId = null;
                int passageStart = 0;

                while (headers.find()) {
                        if (sourceId != null) {
                                passages.put(sourceId,
                                                documentContext.substring(passageStart, headers.start()).trim());
                        }
                        sourceId = headers.group(1);
                        passageStart = headers.end();
                }
                if (sourceId != null) {
                        passages.put(sourceId, documentContext.substring(passageStart).trim());
                }
                return passages;
        }

        private static boolean hasLexicalOverlap(
                        String claim,
                        Set<String> citedSources,
                        Map<String, String> sourcePassages) {
                Set<String> claimTerms = contentTerms(claim);
                if (claimTerms.isEmpty()) {
                        return false;
                }

                return citedSources.stream()
                                .map(sourcePassages::get)
                                .filter(java.util.Objects::nonNull)
                                .map(AnswerGenerationService::contentTerms)
                                .anyMatch(sourceTerms -> sourceTerms.stream().anyMatch(claimTerms::contains));
        }

        private static Set<String> contentTerms(String text) {
                String normalized = text.toLowerCase(Locale.ROOT)
                                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                                .trim();
                if (normalized.isEmpty()) {
                        return Set.of();
                }
                return Arrays.stream(normalized.split("\\s+"))
                                .filter(term -> term.length() > 2)
                                .filter(term -> !NON_CONTENT_WORDS.contains(term))
                                .collect(java.util.stream.Collectors.toSet());
        }
}
