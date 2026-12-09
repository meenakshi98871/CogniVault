
package com.cognivault.agent;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public class MemoryRepository {

    private final JdbcTemplate jdbcTemplate;

    public MemoryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void saveMemory(String summary) {
        String sql = """
                INSERT INTO cognivault_memories (content)
                VALUES (?)
                """;

        jdbcTemplate.update(sql, summary);
    }

    public boolean existsEquivalentMemory(String summary) {
        Boolean exists = jdbcTemplate.queryForObject(
                """
                SELECT EXISTS (
                    SELECT 1
                    FROM cognivault_memories
                    WHERE LOWER(TRIM(REGEXP_REPLACE(
                        REGEXP_REPLACE(content, '[^a-zA-Z0-9]+', ' ', 'g'),
                        '[[:space:]]+', ' ', 'g')))
                        = LOWER(TRIM(REGEXP_REPLACE(
                            REGEXP_REPLACE(?, '[^a-zA-Z0-9]+', ' ', 'g'),
                            '[[:space:]]+', ' ', 'g')))
                )
                """,
                Boolean.class,
                summary);
        return Boolean.TRUE.equals(exists);
    }

    public List<Map<String, Object>> findRelevantMemories(
            String query, int limit) {
        return jdbcTemplate.queryForList(
                """
                SELECT id, content, created_at,
                       ts_rank(
                           to_tsvector('simple', content),
                           plainto_tsquery('simple', ?)
                       ) AS relevance
                FROM cognivault_memories
                WHERE to_tsvector('simple', content)
                      @@ plainto_tsquery('simple', ?)
                ORDER BY relevance DESC, created_at DESC
                LIMIT ?
                """,
                query,
                query,
                limit
        );
    }

    public List<Map<String, Object>> findRecentMemories(int limit) {
        return jdbcTemplate.queryForList(
                """
                SELECT id, content, created_at
                FROM cognivault_memories
                ORDER BY created_at DESC
                LIMIT ?
                """,
                limit
        );
    }
    
    public java.util.List<java.util.Map<String, Object>> getAllMemories() {
        String sql = """
                SELECT id, content, created_at
                FROM cognivault_memories
                ORDER BY created_at DESC
                """;

        return jdbcTemplate.queryForList(sql);
    }

}
