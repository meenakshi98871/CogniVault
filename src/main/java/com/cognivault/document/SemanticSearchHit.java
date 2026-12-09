package com.cognivault.document;

public record SemanticSearchHit(
        DocumentChunk chunk,
        double cosineDistance) {
}