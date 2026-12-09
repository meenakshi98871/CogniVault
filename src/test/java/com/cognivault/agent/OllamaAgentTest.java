package com.cognivault.agent;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OllamaAgentTest {

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void queryUnderstandingAgentParsesOllamaJson() throws IOException {
        startServer(200, "{\"response\":\"{\\\"intent\\\":\\\"find refund period\\\","
                + "\\\"reformulatedQuery\\\":\\\"refund period\\\"}\"}");

        Map<String, Object> analysis = new QueryUnderstandingAgent(restClient())
                .understandQuery("When can I get a refund?");

        assertEquals("find refund period", analysis.get("intent"));
        assertEquals("refund period", analysis.get("reformulatedQuery"));
    }

    @Test
    void planningAgentValidatesAndReturnsAnExecutionPlan() throws IOException {
        startServer(200, "{\"response\":\"{\\\"goal\\\":\\\"Answer refund question\\\","
                + "\\\"steps\\\":[{\\\"step\\\":1,\\\"agent\\\":\\\"Retrieval Agent\\\","
                + "\\\"action\\\":\\\"Find refund terms\\\",\\\"dependsOn\\\":[]}]}\"}");
        Map<String, Object> analysis = Map.of("intent", "refund", "entities", List.of("policy"));

        Map<String, Object> plan = new PlanningAgent(restClient()).createPlan(analysis);

        assertEquals("Answer refund question", plan.get("goal"));
        assertTrue(plan.get("steps") instanceof List<?>);
    }

    @Test
    void reasoningAgentReturnsOllamaAnalysisAndSurfacesHttpFailures() throws IOException {
        startServer(200, "{\"response\":\"The policy supports refunds for 30 days.\"}");
        String reasoning = new ReasoningAgent(restClient())
                .reason("What is the refund period?", "Refunds are allowed within 30 days.");
        assertEquals("The policy supports refunds for 30 days.", reasoning);

        server.stop(0);
        server = null;
        startServer(503, "unavailable");
        assertThrows(RestClientException.class, () -> new ReasoningAgent(restClient())
                .reason("What is the refund period?", "Refunds are allowed within 30 days."));
    }

    private RestClient restClient() {
        return RestClient.builder()
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
                .build();
    }

    private void startServer(int status, String body) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        byte[] response = body.getBytes(StandardCharsets.UTF_8);
        server.createContext("/api/generate", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
    }
}
