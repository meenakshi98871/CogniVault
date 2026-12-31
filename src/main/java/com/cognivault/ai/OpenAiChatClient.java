package com.cognivault.ai;

import com.cognivault.ExternalServiceException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConversionException;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class OpenAiChatClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiChatClient.class);

    private final RestClient restClient;
    private final ChatApiProperties properties;

    public OpenAiChatClient(
            RestClient.Builder restClientBuilder,
            ChatApiProperties properties) {
        this.restClient = restClientBuilder.build();
        this.properties = properties;
    }

    public String complete(String prompt, boolean jsonMode) {
        validateConfiguration();

        Map<String, Object> request = new LinkedHashMap<>();
        request.put("model", properties.getModel());
        request.put("messages", List.of(Map.of(
                "role", "user",
                "content", prompt)));
        if (jsonMode) {
            request.put("response_format", Map.of("type", "json_object"));
        }

        long startTime = System.nanoTime();
        try {
            Map<?, ?> response = restClient.post()
                    .uri(endpoint(properties.getBaseUrl(), "chat/completions"))
                    .header(HttpHeaders.AUTHORIZATION,
                            "Bearer " + properties.getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                        .body(Map.class);

                    Object choicesValue = response == null ? null : response.get("choices");
                    if (!(choicesValue instanceof List<?> choices)
                        || choices.isEmpty()
                        || !(choices.get(0) instanceof Map<?, ?> choice)
                        || !(choice.get("message") instanceof Map<?, ?> message)
                        || !(message.get("content") instanceof String content)
                        || content.isBlank()) {
                throw new ExternalServiceException(
                        "Chat API returned a malformed or empty completion.");
            }
                    return content;
        } catch (RestClientResponseException exception) {
            throw new ExternalServiceException(
                    "Chat API returned HTTP " + exception.getStatusCode().value() + ".",
                    exception);
        } catch (HttpMessageConversionException exception) {
            throw new ExternalServiceException(
                    "Chat API returned malformed JSON.", exception);
        } catch (RestClientException exception) {
            throw new ExternalServiceException(
                    "Chat API request failed or returned an unreadable response. "
                            + "Check the configured endpoint and credentials.",
                    exception);
        } finally {
            log.info("AI chat request completed mode={} durationMs={}",
                    jsonMode ? "json" : "text",
                    (System.nanoTime() - startTime) / 1_000_000);
        }
    }

    private void validateConfiguration() {
        if (properties.getApiKey() == null || properties.getApiKey().isBlank()) {
            throw new ExternalServiceException(
                    "Chat API credentials are missing. Set AI_CHAT_API_KEY.");
        }
        if (properties.getBaseUrl() == null || properties.getBaseUrl().isBlank()
                || properties.getModel() == null || properties.getModel().isBlank()) {
            throw new ExternalServiceException(
                    "Chat API is not configured. Set AI_CHAT_BASE_URL and AI_CHAT_MODEL.");
        }
    }

    private String endpoint(String baseUrl, String path) {
        return baseUrl.replaceAll("/+$", "") + "/" + path;
    }
}