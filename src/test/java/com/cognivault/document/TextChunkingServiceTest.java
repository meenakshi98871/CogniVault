package com.cognivault.document;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextChunkingServiceTest {

    private final TextChunkingService service = new TextChunkingService();

    @Test
    void movesChunkEndForwardToKeepSupplementaryCharacterTogether() {
        String text = "a".repeat(499) + "\uD83D\uDE00" + "b".repeat(20);

        List<DocumentChunk> chunks = service.splitIntoChunks(text, "unicode.txt");

        assertEquals(2, chunks.size());
        assertEquals(501, chunks.get(0).getContent().length());
        assertTrue(chunks.get(0).getContent().endsWith("\uD83D\uDE00"));
        assertWellFormedSurrogates(chunks);
    }

    @Test
    void movesOverlapStartBackwardToKeepSupplementaryCharacterTogether() {
        String text = "a".repeat(399) + "\uD83D\uDE00" + "b".repeat(150);

        List<DocumentChunk> chunks = service.splitIntoChunks(text, "unicode.txt");

        assertEquals(2, chunks.size());
        assertTrue(chunks.get(1).getContent().startsWith("\uD83D\uDE00"));
        assertEquals(101, chunks.get(0).getContent().length()
                - (text.length() - chunks.get(1).getContent().length()));
        assertWellFormedSurrogates(chunks);
    }

    private void assertWellFormedSurrogates(List<DocumentChunk> chunks) {
        for (DocumentChunk chunk : chunks) {
            String content = chunk.getContent();
            for (int index = 0; index < content.length(); index++) {
                char character = content.charAt(index);
                if (Character.isHighSurrogate(character)) {
                    assertTrue(index + 1 < content.length());
                    assertTrue(Character.isLowSurrogate(content.charAt(index + 1)));
                    index++;
                } else {
                    assertFalse(Character.isLowSurrogate(character));
                }
            }
        }
    }
}