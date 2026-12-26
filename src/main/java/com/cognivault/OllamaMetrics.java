
package com.cognivault;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/** Logs Ollama's timing and token metadata. Never logs prompt or response text. */
public final class OllamaMetrics {

    private static final Logger log = LoggerFactory.getLogger(OllamaMetrics.class);

    private OllamaMetrics() {
    }

    public static void log(String stage, Map<?, ?> response) {
        if (response == null) {
            log.info("ollama stage=\"{}\" metrics=unavailable", stage);
            return;
        }

        log.info("ollama stage=\"{}\" model={} totalMs={} loadMs={} promptTokens={} "
                        + "cachedPromptTokens={} promptEvalMs={} outputTokens={} evalMs={} doneReason={}",
                stage,
                value(response, "model"),
                millis(response, "total_duration"),
                millis(response, "load_duration"),
                value(response, "prompt_eval_count"),
                value(response, "prompt_eval_cached_count"),
                millis(response, "prompt_eval_duration"),
                value(response, "eval_count"),
                millis(response, "eval_duration"),
                value(response, "done_reason"));
    }

    private static Object value(Map<?, ?> response, String key) {
        Object value = response.get(key);
        return value == null ? "-" : value;
    }

    // Ollama reports durations in nanoseconds
    private static Object millis(Map<?, ?> response, String key) {
        return response.get(key) instanceof Number number
                ? number.longValue() / 1_000_000
                : "-";
    }
}
