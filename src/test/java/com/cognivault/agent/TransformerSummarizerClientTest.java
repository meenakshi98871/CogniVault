package com.cognivault.agent;

import com.cognivault.ExternalServiceException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TransformerSummarizerClientTest {

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void returnsSummaryFromPythonService() throws IOException {
        startServer(200, "{\"summary\":\"Decision: ship Friday.\"}");
        TransformerSummarizerClient client = clientForServer();

        assertEquals("Decision: ship Friday.", client.summarize("raw notes"));
    }

    @Test
    void reportsPythonHttpStatusWithoutLeakingResponseBody() throws IOException {
        startServer(503, "private upstream diagnostic");
        TransformerSummarizerClient client = clientForServer();

        ExternalServiceException exception = assertThrows(
                ExternalServiceException.class,
                () -> client.summarize("raw notes"));

        assertEquals("Python memory summarizer returned HTTP 503.",
                exception.getMessage());
    }

    private TransformerSummarizerClient clientForServer() {
        return new TransformerSummarizerClient(URI.create(
                "http://127.0.0.1:" + server.getAddress().getPort() + "/summarize"));
    }

    private void startServer(int status, String body) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        byte[] response = body.getBytes(StandardCharsets.UTF_8);
        server.createContext("/summarize", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
    }
}
