package com.cognivault.document;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AnswerGenerationServiceTest {

    @Test
    void acceptsClaimsCitingAvailableRetrievedPassages() {
        String documentContext = """
                [1] Source: policy.txt, chunk 1
                Refunds are available within 30 days.

                [2] Source: returns.txt, chunk 2
                Return shipping is paid by the customer.
                """;

        String answer = AnswerGenerationService.validateGroundedAnswer(
                "Refunds are available within 30 days [1].\n"
                        + "Customers pay return shipping [2].",
                documentContext);

        assertEquals("Refunds are available within 30 days [1].\n"
                        + "Customers pay return shipping [2].", answer);
    }

    @Test
    void fallsBackWhenDocumentClaimsAreUncitedOrUseUnknownSources() {
        String documentContext = "[1] Source: policy.txt, chunk 1\nRefunds last 30 days.";

        assertEquals(AnswerGenerationService.INSUFFICIENT_CONTEXT_ANSWER,
                AnswerGenerationService.validateGroundedAnswer(
                        "Refunds last 30 days.", documentContext));
        assertEquals(AnswerGenerationService.INSUFFICIENT_CONTEXT_ANSWER,
                AnswerGenerationService.validateGroundedAnswer(
                        "Refunds last 30 days [2].", documentContext));
        assertEquals(AnswerGenerationService.INSUFFICIENT_CONTEXT_ANSWER,
                AnswerGenerationService.validateGroundedAnswer(
                        "Refunds last 30 days [1].\n"
                                + "Returns are accepted indefinitely.",
                        documentContext));
    }

    @Test
    void preservesAnExplicitInsufficientContextResponse() {
        assertEquals(AnswerGenerationService.INSUFFICIENT_CONTEXT_ANSWER,
                AnswerGenerationService.validateGroundedAnswer(
                        "The provided documents do not contain enough information.",
                        "[1] Source: policy.txt, chunk 1\nRefunds last 30 days."));
    }
}