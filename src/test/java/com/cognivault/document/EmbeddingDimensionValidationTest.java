package com.cognivault.document;

import com.cognivault.ExternalServiceException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EmbeddingDimensionValidationTest {

    @Test
    void semanticSearchRejectsEmbeddingsThatDoNotMatchTheVectorSchema() {
        EmbeddingService embeddingService = mock(EmbeddingService.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(embeddingService.generateEmbedding("query"))
                .thenReturn(Collections.nCopies(767, 0.1));

        SemanticSearchService service = new SemanticSearchService(
                embeddingService, jdbcTemplate);

        assertThrows(ExternalServiceException.class,
                () -> service.searchWithScores("query", 3));
        verify(jdbcTemplate, never()).query(
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.<org.springframework.jdbc.core.RowMapper<SemanticSearchHit>>any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void documentStoreRejectsEmbeddingsThatDoNotMatchTheVectorSchema() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        DocumentStore store = new DocumentStore(jdbcTemplate);
        DocumentChunk chunk = new DocumentChunk("id", "sample.txt", 0, "content");

        assertThrows(IllegalArgumentException.class,
                () -> store.saveChunkWithEmbedding(
                        chunk, List.of(0.1, 0.2)));
        verifyNoInteractions(jdbcTemplate);
    }
}