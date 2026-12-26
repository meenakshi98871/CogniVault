
package com.cognivault;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(OutputCaptureExtension.class)
class OllamaMetricsTest {

    @Test
    void logsEveryMetricFieldWithoutResponseText(CapturedOutput output) {
        OllamaMetrics.log("Planning Agent", Map.of(
                "response", "private answer text",
                "model", "llama3.2:3b",
                "total_duration", 5_000_000_000L,
                "load_duration", 200_000_000L,
                "prompt_eval_count", 310,
                "prompt_eval_cached_count", 120,
                "prompt_eval_duration", 1_500_000_000L,
                "eval_count", 42,
                "eval_duration", 3_000_000_000L,
                "done_reason", "stop"));

        assertLogged(output, "ollama stage=\"Planning Agent\" model=llama3.2:3b "
                + "totalMs=5000 loadMs=200 promptTokens=310 cachedPromptTokens=120 "
                + "promptEvalMs=1500 outputTokens=42 evalMs=3000 doneReason=stop");
        assertFalse(output.getOut().contains("private answer text"));
    }

    @Test
    void logsDashForMissingFields(CapturedOutput output) {
        OllamaMetrics.log("Embedding", Map.of());

        assertLogged(output, "ollama stage=\"Embedding\" model=- "
                + "totalMs=- loadMs=- promptTokens=- cachedPromptTokens=- "
                + "promptEvalMs=- outputTokens=- evalMs=- doneReason=-");
    }

    @Test
    void logsZeroDurationsAsZeroRatherThanMissing(CapturedOutput output) {
        OllamaMetrics.log("Reasoning Agent", Map.of(
                "total_duration", 0,
                "load_duration", 0,
                "prompt_eval_duration", 0,
                "eval_duration", 0));

        assertLogged(output, "ollama stage=\"Reasoning Agent\" model=- "
                + "totalMs=0 loadMs=0 promptTokens=- cachedPromptTokens=- "
                + "promptEvalMs=0 outputTokens=- evalMs=0 doneReason=-");
    }

    @Test
    void toleratesMissingResponse(CapturedOutput output) {
        OllamaMetrics.log("Embedding", null);

        assertLogged(output, "ollama stage=\"Embedding\" metrics=unavailable");
    }

    private static void assertLogged(CapturedOutput output, String expected) {
        assertTrue(output.getOut().contains(expected),
                "Missing log line: " + expected);
    }
}
