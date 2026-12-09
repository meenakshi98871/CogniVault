package com.cognivault.agent;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class MemoryRepositoryIntegrationTest {

    @Autowired
    private MemoryRepository memoryRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String testMarker;

    @AfterEach
    void removeTestMemory() {
        if (testMarker != null) {
            jdbcTemplate.update(
                    "DELETE FROM cognivault_memories WHERE content LIKE ?",
                    testMarker + "%");
        }
    }

    @Test
    void savesAndRetrievesRelevantMemoryFromPostgres() {
        testMarker = "cognivaultmemorytest" +
                UUID.randomUUID().toString().replace("-", "");
        String content = testMarker + " refund window is 30 days";

        memoryRepository.saveMemory(content);

        List<Map<String, Object>> results =
                memoryRepository.findRelevantMemories(testMarker, 3);

        assertFalse(results.isEmpty());
        assertEquals(content, results.get(0).get("content"));
    }

    @Test
    void retrievesMemoryAfterRepositoryIsRecreated() {
        testMarker = "cognivaultrestarttest" +
                UUID.randomUUID().toString().replace("-", "");
        String content = testMarker + " release decision is ship Friday";
        memoryRepository.saveMemory(content);

        MemoryRepository recreatedRepository = new MemoryRepository(jdbcTemplate);
        MemoryAgent recreatedAgent = new MemoryAgent(
            org.mockito.Mockito.mock(TransformerSummarizerClient.class),
            recreatedRepository);
        List<Map<String, Object>> results =
            recreatedAgent.retrieveRelevantMemories(testMarker);

        assertFalse(results.isEmpty());
        assertEquals(content, results.get(0).get("content"));
        assertTrue(recreatedRepository.existsEquivalentMemory(
            testMarker.toUpperCase() + " release  decision is ship Friday!"));
    }
}