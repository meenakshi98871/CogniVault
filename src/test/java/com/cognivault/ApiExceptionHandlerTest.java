
package com.cognivault;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.ResourceAccessException;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ApiExceptionHandlerTest {

    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test
    void returnsActionableMessageForKnownServiceFailure() {
        var response = handler.handleExternalServiceFailure(
                new ExternalServiceException(
                        "Ollama returned an empty answer-generation response."));

        assertEquals(HttpStatus.BAD_GATEWAY, response.getStatusCode());
        assertEquals(
                "Ollama returned an empty answer-generation response.",
                response.getBody().get("message"));
    }

    @Test
    void hidesTransportDetailsButExplainsHowToRecover() {
        var response = handler.handleExternalServiceFailure(
                new ResourceAccessException("private socket detail"));

        assertEquals(HttpStatus.BAD_GATEWAY, response.getStatusCode());
        assertEquals(
                "An AI service could not be reached. Check that Ollama and the memory summarizer are running.",
                response.getBody().get("message"));
    }
}
