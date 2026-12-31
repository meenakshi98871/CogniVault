package com.cognivault.ai;

import com.cognivault.ExternalServiceException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withUnauthorizedRequest;

class OpenAiChatClientTest {

    @Test
    void sendsChatCompletionRequestAndExtractsMessageContent() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://chat.example/v1/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer chat-secret"))
                .andExpect(content().json("""
                        {"model":"chat-model","messages":[{"role":"user","content":"Say hello"}]}
                        """))
                .andRespond(withSuccess("""
                        {"choices":[{"message":{"content":"Hello"}}]}
                        """, MediaType.APPLICATION_JSON));

        assertEquals("Hello", new OpenAiChatClient(builder, properties("chat-secret"))
                .complete("Say hello", false));
        server.verify();
    }

    @Test
    void requestsJsonResponseMode() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://chat.example/v1/chat/completions"))
                .andExpect(jsonPath("$.response_format.type").value("json_object"))
                .andRespond(withSuccess("""
                        {"choices":[{"message":{"content":"{\\"ok\\":true}"}}]}
                        """, MediaType.APPLICATION_JSON));

        assertEquals("{\"ok\":true}",
                new OpenAiChatClient(builder, properties("chat-secret"))
                        .complete("Return JSON", true));
        server.verify();
    }

    @Test
    void reportsMissingCredentialsWithoutMakingARequest() {
        ExternalServiceException exception = assertThrows(
                ExternalServiceException.class,
                () -> new OpenAiChatClient(
                        RestClient.builder(), properties(" "))
                        .complete("private prompt", false));

        assertTrue(exception.getMessage().contains("AI_CHAT_API_KEY"));
    }

    @Test
    void reportsHttpStatusWithoutReturningProviderResponseBody() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://chat.example/v1/chat/completions"))
                .andRespond(withUnauthorizedRequest());

        ExternalServiceException exception = assertThrows(
                ExternalServiceException.class,
                () -> new OpenAiChatClient(builder, properties("chat-secret"))
                        .complete("private prompt", false));

        assertTrue(exception.getMessage().contains("HTTP 401"));
        assertTrue(!exception.getMessage().contains("private prompt"));
    }

        @Test
        void reportsMalformedJsonResponse() {
                RestClient.Builder builder = RestClient.builder();
                MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
                server.expect(requestTo("https://chat.example/v1/chat/completions"))
                                .andRespond(withSuccess("{invalid-json", MediaType.APPLICATION_JSON));

                ExternalServiceException exception = assertThrows(
                                ExternalServiceException.class,
                                () -> new OpenAiChatClient(builder, properties("chat-secret"))
                                                .complete("Return a result", false));

                assertTrue(exception.getMessage().contains("unreadable response"));
                server.verify();
        }

    private ChatApiProperties properties(String apiKey) {
        ChatApiProperties properties = new ChatApiProperties();
        properties.setBaseUrl("https://chat.example/v1/");
        properties.setApiKey(apiKey);
        properties.setModel("chat-model");
        return properties;
    }
}