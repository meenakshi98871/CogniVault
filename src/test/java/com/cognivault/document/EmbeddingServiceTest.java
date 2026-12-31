package com.cognivault.document;

import com.cognivault.ExternalServiceException;
import com.cognivault.ai.EmbeddingApiProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class EmbeddingServiceTest {

    @Test
    void extractsEmbeddingFromOpenAiCompatibleResponse() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://embedding.example/v1/embeddings"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer embedding-secret"))
                .andExpect(content().json("""
                        {"model":"embedding-model","input":"sample text","dimensions":768}
                        """))
                .andRespond(withSuccess(embeddingResponse(768), MediaType.APPLICATION_JSON));

        assertEquals(Collections.nCopies(768, 0.125),
                new EmbeddingService(builder, properties("embedding-secret"))
                        .generateEmbedding("sample text"));
        server.verify();
    }

    @Test
    void rejectsEmbeddingWithIncompatibleDimension() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://embedding.example/v1/embeddings"))
                .andRespond(withSuccess(embeddingResponse(767), MediaType.APPLICATION_JSON));

        ExternalServiceException exception = assertThrows(
                ExternalServiceException.class,
                () -> new EmbeddingService(builder, properties("embedding-secret"))
                        .generateEmbedding("sample text"));

        assertTrue(exception.getMessage().contains("expected exactly 768"));
        server.verify();
    }

    @Test
    void rejectsMissingOrInvalidEmbeddingData() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://embedding.example/v1/embeddings"))
                .andRespond(withSuccess("{\"data\":[]}", MediaType.APPLICATION_JSON));

        ExternalServiceException exception = assertThrows(
                ExternalServiceException.class,
                () -> new EmbeddingService(builder, properties("embedding-secret"))
                        .generateEmbedding("sample text"));

        assertTrue(exception.getMessage().contains("missing or invalid embedding data"));
        server.verify();
    }

    @Test
    void reportsMissingEmbeddingCredentials() {
        ExternalServiceException exception = assertThrows(
                ExternalServiceException.class,
                () -> new EmbeddingService(
                        RestClient.builder(), properties(""))
                        .generateEmbedding("sample text"));

        assertTrue(exception.getMessage().contains("AI_EMBEDDING_API_KEY"));
    }

        @Test
        void reportsMalformedJsonResponse() {
                RestClient.Builder builder = RestClient.builder();
                MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
                server.expect(requestTo("https://embedding.example/v1/embeddings"))
                                .andRespond(withSuccess("{invalid-json", MediaType.APPLICATION_JSON));

                ExternalServiceException exception = assertThrows(
                                ExternalServiceException.class,
                                () -> new EmbeddingService(builder, properties("embedding-secret"))
                                                .generateEmbedding("sample text"));

                assertTrue(exception.getMessage().contains("unreadable response"));
                server.verify();
        }

        private String embeddingResponse(int dimensions) {
                String vector = String.join(",", Collections.nCopies(dimensions, "0.125"));
                return "{\"data\":[{\"embedding\":[" + vector + "]}]}";
        }

    private EmbeddingApiProperties properties(String apiKey) {
        EmbeddingApiProperties properties = new EmbeddingApiProperties();
        properties.setBaseUrl("https://embedding.example/v1/");
        properties.setApiKey(apiKey);
        properties.setModel("embedding-model");
        return properties;
    }
}