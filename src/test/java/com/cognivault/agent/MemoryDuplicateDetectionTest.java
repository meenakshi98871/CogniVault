package com.cognivault.agent;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemoryDuplicateDetectionTest {

    private MemoryRepository memoryRepository;
    private JdbcTemplate jdbcTemplate;
    private Connection connection;

    @BeforeEach
    void createSessionLocalMemoryTable() throws SQLException {
        connection = DriverManager.getConnection(
                requiredSetting("test.postgres.url", "TEST_POSTGRES_URL"),
                requiredSetting("test.postgres.username", "TEST_POSTGRES_USERNAME"),
                optionalSetting("test.postgres.password", "TEST_POSTGRES_PASSWORD"));
        connection.setAutoCommit(false);

        jdbcTemplate = new JdbcTemplate(
                new SingleConnectionDataSource(connection, true));
        memoryRepository = new MemoryRepository(jdbcTemplate);

        jdbcTemplate.execute("""
                CREATE TEMPORARY TABLE cognivault_memories (
                    content TEXT NOT NULL
                ) ON COMMIT DROP
                """);
    }

    @AfterEach
    void closeSession() throws SQLException {
        if (connection != null) {
            connection.rollback();
            connection.close();
        }
    }

    @Test
    void treatsCaseAndWhitespaceDifferencesAsDuplicates() {
        addMemory("  Project\tstatus is\nREADY  ");

        assertTrue(memoryRepository.existsEquivalentMemory(
                "project status is ready"));
    }

    @Test
    void keepsNegativeAndPositiveNumbersDistinct() {
        addMemory("balance is -500");

        assertFalse(memoryRepository.existsEquivalentMemory("balance is 500"));
    }

    @Test
    void keepsDifferentNumericValuesDistinct() {
        addMemory("daily limit is 500");

        assertFalse(memoryRepository.existsEquivalentMemory("daily limit is 600"));
    }

    @Test
    void keepsDifferentDatesAndNamesDistinct() {
        addMemory("Alice approved the plan on 2026-12-01");

        assertFalse(memoryRepository.existsEquivalentMemory(
                "Alice approved the plan on 2026-12-02"));
        assertFalse(memoryRepository.existsEquivalentMemory(
                "Bob approved the plan on 2026-12-01"));
    }

    @Test
    void keepsCppAndCDistinct() {
        addMemory("The service uses C++");

        assertFalse(memoryRepository.existsEquivalentMemory(
                "The service uses C"));
    }

   @Test
void keepsDifferentCurrencySymbolsDistinct() {
    addMemory("budget is $500");

    assertFalse(memoryRepository.existsEquivalentMemory(
            "budget is \u20B9500"));
}

    @Test
void keepsDifferentHindiWordsDistinct() {
    addMemory("\u0909\u092A\u092F\u094B\u0917\u0915\u0930\u094D\u0924\u093E "
            + "\u0915\u093E \u0928\u093E\u092E "
            + "\u0938\u0940\u092E\u093E \u0939\u0948");

    assertFalse(memoryRepository.existsEquivalentMemory(
            "\u0909\u092A\u092F\u094B\u0917\u0915\u0930\u094D\u0924\u093E "
            + "\u0915\u093E \u0928\u093E\u092E "
            + "\u0930\u093E\u0927\u093E \u0939\u0948"));
}

    private void addMemory(String content) {
        jdbcTemplate.update(
                "INSERT INTO cognivault_memories (content) VALUES (?)",
                content);
    }

    private String requiredSetting(String systemProperty, String environmentVariable) {
        String value = optionalSetting(systemProperty, environmentVariable);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    "Set " + systemProperty + " or " + environmentVariable
                            + " to run PostgreSQL duplicate-detection tests.");
        }
        return value;
    }

    private String optionalSetting(String systemProperty, String environmentVariable) {
        String value = System.getProperty(systemProperty);
        if (value == null || value.isBlank()) {
            value = System.getenv(environmentVariable);
        }
        return value == null ? "" : value;
    }
}
