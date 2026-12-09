package com.cognivault.agent;

import com.cognivault.document.DocumentChunk;
import com.cognivault.document.SemanticSearchHit;
import com.cognivault.document.SemanticSearchService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RetrievalAgentTest {

    @Test
    void excludesDistantResultsAndReturnsCitableSourceChunks() {
        SemanticSearchService searchService =
                mock(SemanticSearchService.class);
        RetrievalAgent agent = new RetrievalAgent(searchService, 0.45);
        DocumentChunk relevant = new DocumentChunk(
                "12", "policy.txt", 2, "Refund requests are accepted for 30 days.");
        DocumentChunk irrelevant = new DocumentChunk(
                "13", "faq.txt", 0, "Office locations and business hours.");
        when(searchService.searchWithScores("refund period", 15))
                .thenReturn(List.of(
                        new SemanticSearchHit(relevant, 0.2),
                        new SemanticSearchHit(irrelevant, 0.8)));

        Map<String, Object> result = agent.retrieve("refund period", 5);

        assertEquals(List.of(relevant), result.get("retrievedChunks"));
        assertEquals(1, result.get("chunkCount"));
        assertEquals("policy.txt", relevant.getDocumentName());
        assertEquals(2, relevant.getChunkIndex());
    }

    @Test
    void overfetchesThenFiltersAndDeduplicatesAcrossDocuments() {
        SemanticSearchService searchService =
                mock(SemanticSearchService.class);
        RetrievalAgent agent = new RetrievalAgent(searchService, 0.45);
        DocumentChunk firstDocument = new DocumentChunk(
                "1", "policy.txt", 0, "Refunds are available within 30 days.");
        DocumentChunk duplicate = new DocumentChunk(
                "2", "copy.txt", 3, " Refunds are available within 30 days. ");
        DocumentChunk secondDocument = new DocumentChunk(
                "3", "returns.txt", 1, "Return shipping is paid by the customer.");
        DocumentChunk irrelevant = new DocumentChunk(
                "4", "office.txt", 0, "Office hours are 9 AM to 5 PM.");
        when(searchService.searchWithScores("refunds and returns", 6))
                .thenReturn(List.of(
                        new SemanticSearchHit(firstDocument, 0.12),
                        new SemanticSearchHit(duplicate, 0.13),
                        new SemanticSearchHit(secondDocument, 0.40),
                        new SemanticSearchHit(irrelevant, 0.72)));

        Map<String, Object> result = agent.retrieve("refunds and returns", 2);

        assertEquals(List.of(firstDocument, secondDocument),
                result.get("retrievedChunks"));
        assertEquals(2, result.get("chunkCount"));
        String context = (String) result.get("context");
        assertTrue(context.contains("[1] Source: policy.txt, chunk 1"));
        assertTrue(context.contains("[1] Source: policy.txt, chunk 1\nRefunds are available within 30 days."));
        assertTrue(context.contains("[2] Source: returns.txt, chunk 2"));
        assertTrue(context.contains("Return shipping is paid by the customer."));
        assertFalse(context.contains("Office hours"));
    }

    @Test
    void acceptsTheConfiguredDistanceBoundaryAndRejectsTheNextScore() {
        SemanticSearchService searchService =
                mock(SemanticSearchService.class);
        RetrievalAgent agent = new RetrievalAgent(searchService, 0.45);
        DocumentChunk boundary = new DocumentChunk(
                "5", "policy.txt", 0, "Refunds are allowed within 30 days.");
        DocumentChunk beyondBoundary = new DocumentChunk(
                "6", "other.txt", 0, "Refunds are allowed within 60 days.");
        when(searchService.searchWithScores("refund limit", 3))
                .thenReturn(List.of(
                        new SemanticSearchHit(boundary, 0.45),
                        new SemanticSearchHit(beyondBoundary, 0.4501)));

        Map<String, Object> result = agent.retrieve("refund limit", 1);

        assertEquals(List.of(boundary), result.get("retrievedChunks"));
    }
}