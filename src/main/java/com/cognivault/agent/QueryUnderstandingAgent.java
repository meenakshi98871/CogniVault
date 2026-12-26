
package com.cognivault.agent;
import com.cognivault.OllamaMetrics;
import com.cognivault.ExternalServiceException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.http.MediaType;

import java.util.Map;

@Service
public class QueryUnderstandingAgent {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public QueryUnderstandingAgent() {
        this(RestClient.builder()
                .baseUrl("http://localhost:11434")
                .build());
    }

    QueryUnderstandingAgent(RestClient restClient) {
        this.restClient = restClient;
        this.objectMapper = new ObjectMapper();
    }

    public Map<String, Object> understandQuery(String question) {
                return understandQuery(question, "");
        }

        public Map<String, Object> understandQuery(
                        String question, String memoryContext) {

                String memorySection = memoryContext == null || memoryContext.isBlank()
                                ? "No relevant conversation memory was found."
                                : memoryContext;

        String prompt = """
                You are CogniVault's Query Understanding Agent.

                Analyze the user's question. Do not answer it.

                Perform these tasks:
                1. Identify the user's intent.
                2. Extract important entities and topics.
                3. Analyze the type of task.
                4. Rewrite the question as a clear search query
                   while preserving its original meaning.
                                         5. Use conversation memory only to resolve references
                                                 in a follow-up question. Do not treat memory as
                                                 evidence for the document answer.
                OUTPUT CONSTRAINTS:
                - Keep intent within 4 words.
                - Extract only the 5 most relevant entities.
                - Use exactly one permitted taskType.
                - Keep analysis within 8 words.
                - Keep reformulatedQuery within 12 words.
                - Preserve the original question's meaning.
                - Do not introduce additional information requirements.
                - Avoid explanations, repetition, and unnecessary detail.

                Return only valid JSON with these fields:
                {
                  "intent": "short description",
                  "entities": ["entity1", "entity2"],
                  "taskType": "simple, comparison, multi-part,
                               follow-up, or complex",
                  "analysis": "what information is needed",
                  "reformulatedQuery": "improved search query"
                }

                USER QUESTION:
                %s

                CONVERSATION MEMORY (interpretation only):
                %s
                """.formatted(question, memorySection);

        Map<String, Object> request = Map.of(
                "model", "llama3.2:3b",
                "prompt", prompt,
                "stream", false,
                "format", "json"
        );

        Map<?, ?> response = restClient.post()
                .uri("/api/generate")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(Map.class);
                OllamaMetrics.log("Query Understanding Agent", response);

        if (response == null || response.get("response") == null) {
            throw new ExternalServiceException(
                    "Ollama returned an empty query-analysis response.");
        }

        try {
            return objectMapper.readValue(
                    response.get("response").toString(),
                    new TypeReference<Map<String, Object>>() {}
            );
        } catch (Exception e) {
            throw new ExternalServiceException(
                    "Ollama returned invalid query-analysis JSON.", e);
        }
    }
}
