package com.cognivault.document;

import com.cognivault.ExternalServiceException;
import com.cognivault.ai.EmbeddingApiProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConversionException;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class EmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingService.class);

    private final RestClient restClient;
    private final EmbeddingApiProperties properties;

    public EmbeddingService(
            RestClient.Builder restClientBuilder,
            EmbeddingApiProperties properties) {
        this.restClient = restClientBuilder.build();
        this.properties = properties;
    }

    public List<Double> generateEmbedding(String text) {
        validateConfiguration();

        Map<String, Object> request = Map.of(
                "model", properties.getModel(),
                "input", text,
                "dimensions", 768
        );

        long startTime = System.nanoTime();
        try {
            Map<?, ?> response = restClient.post()
                    .uri(endpoint(properties.getBaseUrl()))
                    .header(HttpHeaders.AUTHORIZATION,
                            "Bearer " + properties.getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                        .body(Map.class);

                    Object dataValue = response == null ? null : response.get("data");
                    if (!(dataValue instanceof List<?> data)
                        || data.isEmpty()
                        || !(data.get(0) instanceof Map<?, ?> firstResult)
                        || !(firstResult.get("embedding") instanceof List<?> embedding)
                        || embedding.isEmpty()) {
                throw new ExternalServiceException(
                        "Embedding API returned missing or invalid embedding data.");
            }

                    List<Double> values = new ArrayList<>(embedding.size());
                    for (Object component : embedding) {
                    if (!(component instanceof Number number)) {
                    throw new ExternalServiceException(
                            "Embedding API returned a non-numeric embedding value.");
                }
                    values.add(number.doubleValue());
            }
                    if (values.size() != 768) {
                    throw new ExternalServiceException(
                        "Embedding API returned " + values.size()
                            + " dimensions; expected exactly 768.");
                    }
            return List.copyOf(values);
        } catch (RestClientResponseException exception) {
            throw new ExternalServiceException(
                    "Embedding API returned HTTP " + exception.getStatusCode().value() + ".",
                    exception);
        } catch (HttpMessageConversionException exception) {
            throw new ExternalServiceException(
                    "Embedding API returned malformed JSON.", exception);
        } catch (RestClientException exception) {
            throw new ExternalServiceException(
                    "Embedding API request failed or returned an unreadable response. "
                            + "Check the configured endpoint and credentials.",
                    exception);
        } finally {
            log.info("AI embedding request completed durationMs={}",
                    (System.nanoTime() - startTime) / 1_000_000);
        }
    }

    private void validateConfiguration() {
        if (properties.getApiKey() == null || properties.getApiKey().isBlank()) {
            throw new ExternalServiceException(
                    "Embedding API credentials are missing. Set AI_EMBEDDING_API_KEY.");
        }
        if (properties.getBaseUrl() == null || properties.getBaseUrl().isBlank()
                || properties.getModel() == null || properties.getModel().isBlank()) {
            throw new ExternalServiceException(
                    "Embedding API is not configured. Set AI_EMBEDDING_BASE_URL and AI_EMBEDDING_MODEL.");
        }
    }

    private String endpoint(String baseUrl) {
        return baseUrl.replaceAll("/+$", "") + "/embeddings";
    }
}
