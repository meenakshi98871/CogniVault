
package com.cognivault.document;

import com.cognivault.ExternalServiceException;
import com.cognivault.OllamaMetrics;

import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.http.MediaType;

import java.util.Map;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AnswerGenerationService {

    static final String INSUFFICIENT_CONTEXT_ANSWER =
            "The retrieved sources do not provide enough cited evidence to answer this question.";
    private static final Pattern SOURCE_ID =
            Pattern.compile("(?m)^\\[(\\d+)] Source:");
    private static final Pattern CITATION = Pattern.compile("\\[(\\d+)]");

    private final RestClient restClient;

    public AnswerGenerationService() {
        this.restClient = RestClient.builder()
                .baseUrl("http://localhost:11434")
                .build();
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


        Map<String, Object> request = Map.of(
                "model", "llama3.2:3b",
                "prompt", prompt,
                "stream", false
        );

        Map<?, ?> response = restClient.post()
                .uri("/api/generate")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(Map.class);
        OllamaMetrics.log("Answer Generation", response);
        if (response == null || response.get("response") == null) {
            throw new ExternalServiceException(
                    "Ollama returned an empty answer-generation response.");
        }

                return validateGroundedAnswer(
                                response.get("response").toString(), safeDocumentContext);
    }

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

                Set<String> sourceIds = new HashSet<>();
                Matcher sourceMatcher = SOURCE_ID.matcher(documentContext);
                while (sourceMatcher.find()) {
                        sourceIds.add(sourceMatcher.group(1));
                }
                if (sourceIds.isEmpty()) {
                        return INSUFFICIENT_CONTEXT_ANSWER;
                }

                String[] claims = normalizedAnswer.split("(?<=[.!?])\\s+|\\R");
                for (String claim : claims) {
                        if (claim.isBlank()) {
                                continue;
                        }
                        Matcher citations = CITATION.matcher(claim);
                        boolean hasCitation = false;
                        while (citations.find()) {
                                hasCitation = true;
                                if (!sourceIds.contains(citations.group(1))) {
                                        return INSUFFICIENT_CONTEXT_ANSWER;
                                }
                        }
                        if (!hasCitation) {
                                return INSUFFICIENT_CONTEXT_ANSWER;
                        }
                }

                return normalizedAnswer;
        }
}
