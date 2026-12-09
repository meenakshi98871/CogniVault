
package com.cognivault.agent;

import com.cognivault.document.DocumentChunk;
import com.cognivault.document.SemanticSearchHit;
import com.cognivault.document.SemanticSearchService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Service
public class RetrievalAgent {

        private static final int MAX_RESULTS = 10;
        private static final int OVERFETCH_MULTIPLIER = 3;
        private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private final SemanticSearchService semanticSearchService;
        private final double maxCosineDistance;

    public RetrievalAgent(
            SemanticSearchService semanticSearchService,
            @Value("${cognivault.retrieval.max-cosine-distance:0.45}")
            double maxCosineDistance) {
        if (!Double.isFinite(maxCosineDistance)
                || maxCosineDistance < 0
                || maxCosineDistance > 2) {
            throw new IllegalArgumentException(
                    "Cosine distance threshold must be between 0 and 2.");
        }
        this.semanticSearchService = semanticSearchService;
        this.maxCosineDistance = maxCosineDistance;
    }

    public Map<String, Object> retrieve(
            String query, int topK) {

        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException(
                    "Search query cannot be empty");
        }

                int resultLimit = Math.max(1, Math.min(topK, MAX_RESULTS));
                int candidateLimit = Math.min(
                                resultLimit * OVERFETCH_MULTIPLIER,
                                MAX_RESULTS * OVERFETCH_MULTIPLIER);
                Map<String, SemanticSearchHit> uniqueHits = new LinkedHashMap<>();
                for (SemanticSearchHit hit : semanticSearchService
                                .searchWithScores(query, candidateLimit)) {
                        if (hit == null || hit.chunk() == null
                                        || !Double.isFinite(hit.cosineDistance())
                                        || hit.cosineDistance() > maxCosineDistance) {
                                continue;
                        }

                        String contentKey = normalizeContent(hit.chunk().getContent());
                        if (!contentKey.isBlank()) {
                                uniqueHits.putIfAbsent(contentKey, hit);
                        }
                        if (uniqueHits.size() == resultLimit) {
                                break;
                        }
                }
                List<SemanticSearchHit> relevantHits = List.copyOf(uniqueHits.values());

        List<DocumentChunk> chunks = relevantHits.stream()
                .map(SemanticSearchHit::chunk)
                .toList();

        String context = IntStream.range(0, chunks.size())
                .mapToObj(index -> "[" + (index + 1) + "] Source: "
                        + chunks.get(index).getDocumentName()
                        + ", chunk " + (chunks.get(index).getChunkIndex() + 1)
                        + "\n" + chunks.get(index).getContent())
                .collect(Collectors.joining("\n\n"));

        return Map.of(
                "query", query,
                "retrievedChunks", chunks,
                "rankedChunks", relevantHits,
                "chunkCount", chunks.size(),
                "context", context
        );
    }

        private String normalizeContent(String content) {
                if (content == null) {
                        return "";
                }
                return WHITESPACE.matcher(content.trim().toLowerCase())
                                .replaceAll(" ");
        }
}
