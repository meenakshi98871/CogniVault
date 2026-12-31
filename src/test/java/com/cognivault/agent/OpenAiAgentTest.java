package com.cognivault.agent;

import com.cognivault.ExternalServiceException;
import com.cognivault.ai.ChatApiProperties;
import com.cognivault.ai.OpenAiChatClient;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenAiAgentTest {

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void queryUnderstandingAgentParsesChatCompletionJson() throws IOException {
        startServer(200, "{\"choices\":[{\"message\":{\"content\":"
                + "\"{\\\"intent\\\":\\\"find refund period\\\","
                + "\\\"reformulatedQuery\\\":\\\"refund period\\\"}\"}}]}");

        Map<String, Object> analysis = new QueryUnderstandingAgent(chatClient())
                .understandQuery("When can I get a refund?");

        assertEquals("find refund period", analysis.get("intent"));
        assertEquals("refund period", analysis.get("reformulatedQuery"));
    }

    @Test
    void planningAgentValidatesAndReturnsAnExecutionPlan() throws IOException {
        startServer(200, "{\"choices\":[{\"message\":{\"content\":"
                + "\"{\\\"goal\\\":\\\"Answer refund question\\\","
                + "\\\"steps\\\":[{\\\"step\\\":1,\\\"agent\\\":\\\"Retrieval Agent\\\","
                + "\\\"action\\\":\\\"Find refund terms\\\",\\\"dependsOn\\\":[]}]}\"}}]}");
        Map<String, Object> analysis = Map.of(
                "intent", "refund",
                "entities", List.of("policy"));

        Map<String, Object> plan = new PlanningAgent(chatClient()).createPlan(analysis);

        assertEquals("Answer refund question", plan.get("goal"));
        assertTrue(plan.get("steps") instanceof List<?>);
    }

    @Test
    void planningAgentNormalizesContradictoryRetrievalDecision() throws IOException {
        startServer(200, "{\"choices\":[{\"message\":{\"content\":"
                + "\"{\\\"goal\\\":\\\"Find refund policy\\\","
                + "\\\"steps\\\":[{\\\"step\\\":1,"
                + "\\\"agent\\\":\\\"Retrieval Agent\\\","
                + "\\\"action\\\":\\\"Search policy\\\","
                + "\\\"dependsOn\\\":[]}],"
                + "\\\"requiresRetrieval\\\":false,"
                + "\\\"retrievalStrategy\\\":\\\"semantic\\\","
                + "\\\"requiresMemory\\\":false}\"}}]}");

        Map<String, Object> plan = new PlanningAgent(chatClient())
                .createPlan(Map.of("intent", "refund"));

        assertEquals(true, plan.get("requiresRetrieval"));
        assertEquals("semantic", plan.get("retrievalStrategy"));
    }

    @Test
    void planningAgentCannotDisableDocumentRetrievalWithMemoryMetadata() throws IOException {
        startServer(200, "{\"choices\":[{\"message\":{\"content\":"
                + "\"{\\\"goal\\\":\\\"Use recent memory\\\","
                + "\\\"steps\\\":[{\\\"step\\\":1,"
                + "\\\"agent\\\":\\\"Memory Agent\\\","
                + "\\\"action\\\":\\\"Use prior context\\\","
                + "\\\"dependsOn\\\":[]}],"
                + "\\\"requiresRetrieval\\\":false,"
                + "\\\"retrievalStrategy\\\":\\\"memory\\\","
                + "\\\"requiresMemory\\\":true}\"}}]}");

        Map<String, Object> plan = new PlanningAgent(chatClient())
                .createPlan(Map.of("intent", "refund"));

        assertEquals(true, plan.get("requiresRetrieval"));
        assertEquals("semantic", plan.get("retrievalStrategy"));
    }

    @Test
    void reasoningAgentReturnsCompletionAndSurfacesHttpFailures() throws IOException {
        startServer(200, "{\"choices\":[{\"message\":{\"content\":"
                + "\"The policy supports refunds for 30 days.\"}}]}");
        String reasoning = new ReasoningAgent(chatClient())
                .reason("What is the refund period?", "Refunds are allowed within 30 days.");
        assertEquals("The policy supports refunds for 30 days.", reasoning);

        server.stop(0);
        server = null;
        startServer(503, "unavailable");
        assertThrows(ExternalServiceException.class, () -> new ReasoningAgent(chatClient())
                .reason("What is the refund period?", "Refunds are allowed within 30 days."));
    }

    private OpenAiChatClient chatClient() {
        ChatApiProperties properties = new ChatApiProperties();
        properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.setApiKey("test-key");
        properties.setModel("test-model");
        return new OpenAiChatClient(RestClient.builder(), properties);
    }

    private void startServer(int status, String body) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        byte[] response = body.getBytes(StandardCharsets.UTF_8);
        server.createContext("/chat/completions", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
    }
}
