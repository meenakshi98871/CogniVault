
package com.cognivault.agent;

import com.cognivault.ExternalServiceException;
import com.cognivault.conversation.ConversationManager;
import com.cognivault.conversation.ConversationMemoryService;
import com.cognivault.conversation.SlidingWindowManager;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MemorySummaryFailureTest {

    private HttpServer server;
    private AtomicReference<StubResponse> response;
    private MemoryRepository repository;
    private ConversationManager manager;
    private ConversationMemoryService service;

    record StubResponse(int status, String body) {}

    @BeforeEach
    void setUp() throws Exception {
        response = new AtomicReference<>(
                new StubResponse(200, "{\"summary\":\"Valid memory summary\"}")
        );

        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0), 0
        );

        server.createContext("/summarize", exchange -> {
            // Consume the request body.
            exchange.getRequestBody().readAllBytes();

            StubResponse current = response.get();
            byte[] body = current.body().getBytes(StandardCharsets.UTF_8);

            exchange.getResponseHeaders().set(
                    "Content-Type", "application/json"
            );
            exchange.sendResponseHeaders(current.status(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });

        server.start();

        TransformerSummarizerClient client =
                new TransformerSummarizerClient(
                        new java.net.URI(
                                "http://127.0.0.1:"
                                        + server.getAddress().getPort()
                                        + "/summarize"
                        )
                );

        repository = mock(MemoryRepository.class);
        when(repository.existsEquivalentMemory(anyString()))
                .thenReturn(false);

        MemoryAgent memoryAgent = new MemoryAgent(client, repository);

        manager = new ConversationManager();

        service = new ConversationMemoryService(
                manager,
                new SlidingWindowManager(),
                memoryAgent
        );

        addTwentyMessages();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    private void addTwentyMessages() {
        for (int i = 0; i < 20; i++) {
            manager.addMessage(
                    i % 2 == 0 ? "user" : "assistant",
                    "conversation message " + i
            );
        }
    }

    private void assertConversationRemainsPending() {
        assertEquals(20, manager.getAllMessages().size());
        assertEquals(20, manager.getPendingMessages().size());
        assertEquals(
                "conversation message 0",
                manager.getPendingMessages().get(0).getContent()
        );
    }

    @Test
    void http413LeavesOriginalMessagesPending() {
        response.set(new StubResponse(
                413, "{\"detail\":\"Input too long\"}"
        ));

        assertThrows(
                ExternalServiceException.class,
                service::processWindowIfNeeded
        );

        assertConversationRemainsPending();
        verify(repository, never()).saveMemory(anyString());
    }

    @Test
    void http422LeavesOriginalMessagesPending() {
        response.set(new StubResponse(
                422, "{\"detail\":\"Summary output incomplete\"}"
        ));

        assertThrows(
                ExternalServiceException.class,
                service::processWindowIfNeeded
        );

        assertConversationRemainsPending();
        verify(repository, never()).saveMemory(anyString());
    }

    @Test
    void http500LeavesOriginalMessagesPending() {
        response.set(new StubResponse(
                500, "{\"detail\":\"Internal server error\"}"
        ));

        assertThrows(
                ExternalServiceException.class,
                service::processWindowIfNeeded
        );

        assertConversationRemainsPending();
        verify(repository, never()).saveMemory(anyString());
    }

    @Test
    void blankSummaryIsRejectedWithoutPersistence() {
        response.set(new StubResponse(
                200, "{\"summary\":\"   \"}"
        ));

        assertThrows(
                IllegalArgumentException.class,
                service::processWindowIfNeeded
        );

        assertConversationRemainsPending();
        verify(repository, never()).existsEquivalentMemory(anyString());
        verify(repository, never()).saveMemory(anyString());
    }

    @Test
    void databaseFailureLeavesMessagesPendingAndSuccessfulRetryCommits()
            throws Exception {

        doThrow(new RuntimeException("Database unavailable"))
                .doNothing()
                .when(repository).saveMemory("Valid memory summary");

        // First attempt: summarization succeeds, persistence fails.
        assertThrows(
                RuntimeException.class,
                service::processWindowIfNeeded
        );

        assertConversationRemainsPending();

        // Second attempt: persistence succeeds.
        assertTrue(service.processWindowIfNeeded());

        assertEquals(20, manager.getAllMessages().size());
        assertEquals(10, manager.getPendingMessages().size());
        assertEquals(
                "conversation message 10",
                manager.getPendingMessages().get(0).getContent()
        );

        verify(repository, times(2))
                .existsEquivalentMemory("Valid memory summary");

        verify(repository, times(2))
                .saveMemory("Valid memory summary");
    }
}
