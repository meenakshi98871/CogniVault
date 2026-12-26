package com.cognivault.document;
import com.cognivault.OllamaMetrics;
import com.cognivault.ExternalServiceException;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.Map;

@Service
public class EmbeddingService {

    private final RestClient restClient;

    public EmbeddingService() {
        this.restClient = RestClient.builder()
                .baseUrl("http://localhost:11434")
                .build();
    }

    public List<Double> generateEmbedding(String text) {
        Map<String, Object> request = Map.of(
                "model", "nomic-embed-text",
                "input", text
        );

        Map<?, ?> response = restClient.post()
                .uri("/api/embed")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(Map.class);
        OllamaMetrics.log("Embedding", response);
        Object value = response == null ? null : response.get("embeddings");
        if (!(value instanceof List<?> embeddings)
                || embeddings.isEmpty()
                || !(embeddings.get(0) instanceof List<?> firstEmbedding)
                || firstEmbedding.isEmpty()
                || firstEmbedding.stream().anyMatch(
                        component -> !(component instanceof Number))) {
            throw new ExternalServiceException(
                    "Ollama returned an invalid embedding response.");
        }

        return firstEmbedding.stream()
                .map(component -> ((Number) component).doubleValue())
                .toList();
    }
}
