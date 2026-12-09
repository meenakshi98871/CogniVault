
package com.cognivault.agent;

import com.cognivault.ExternalServiceException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.net.http.HttpTimeoutException;

@Service
public class TransformerSummarizerClient {

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
        private final URI endpoint;

    public TransformerSummarizerClient() {
                this(URI.create("http://127.0.0.1:8000/summarize"));
        }

        TransformerSummarizerClient(URI endpoint) {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        this.objectMapper = new ObjectMapper();
                this.endpoint = endpoint;
    }

    public String summarize(String text) {
        try {
            String jsonBody = objectMapper.writeValueAsString(
                    Map.of("text", text)
            );

                        HttpRequest request = HttpRequest.newBuilder()
                .uri(endpoint)
                .timeout(Duration.ofSeconds(30))
        .version(HttpClient.Version.HTTP_1_1)
        .header("Content-Type", "application/json")
        .header("Accept", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(
                jsonBody,
                java.nio.charset.StandardCharsets.UTF_8
        ))
        .build();

            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );

            if (response.statusCode() < 200
                    || response.statusCode() >= 300) {
                throw new ExternalServiceException(
                        "Python memory summarizer returned HTTP "
                                + response.statusCode() + "."
                );
            }

            Map<?, ?> result = objectMapper.readValue(
                    response.body(),
                    Map.class
            );

            if (result.get("summary") == null) {
                throw new IllegalStateException(
                        "Python summarizer returned no summary."
                );
            }

            return result.get("summary").toString();

                } catch (ExternalServiceException exception) {
                        throw exception;
                } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        throw new ExternalServiceException(
                                        "The Python memory summarizer request was interrupted.", exception);
                } catch (HttpTimeoutException exception) {
                        throw new ExternalServiceException(
                                        "The Python memory summarizer timed out. Check that it is running and ready.", exception);
                } catch (java.net.ConnectException exception) {
                        throw new ExternalServiceException(
                                        "Could not connect to the Python memory summarizer at 127.0.0.1:8000.", exception);
                } catch (Exception exception) {
                        throw new ExternalServiceException(
                                        "The Python memory summarizer failed to process the request.", exception);
        }
    }
}
