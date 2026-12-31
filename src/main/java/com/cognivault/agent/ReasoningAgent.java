
package com.cognivault.agent;
import com.cognivault.ai.OpenAiChatClient;
import com.cognivault.ExternalServiceException;
import org.springframework.stereotype.Service;

@Service
public class ReasoningAgent {

        private final OpenAiChatClient chatClient;

        public ReasoningAgent(OpenAiChatClient chatClient) {
                                this.chatClient = chatClient;
    }

    public String reason(String question, String context) {
        return reason(question, context, "", "");
    }

    public String reason(
            String question, String context, String planDirective) {
        return reason(question, context, "", planDirective);
    }

    public String reason(
            String question,
            String documentContext,
            String memoryContext,
            String planDirective) {

        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException(
                    "Question cannot be empty");
        }

        String safeDocumentContext = documentContext == null ? "" : documentContext.trim();
        String safeMemoryContext = memoryContext == null ? "" : memoryContext.trim();

        if (safeDocumentContext.isBlank() && safeMemoryContext.isBlank()) {
            return "The provided documents do not contain "
                    + "enough information to answer this question.";
        }

        String prompt = """
                You are CogniVault's Reasoning Agent.

                Use the evidence from the sources below to answer the question.
                Treat document context as primary evidence and memory context as
                supporting conversational context. Do not treat either source as
                fact unless it is explicitly present in the supplied input.

                Rules:
                1. Identify the facts relevant to the question.
                2. Distinguish between document evidence and memory evidence.
                3. Connect facts when multiple pieces of evidence are needed.
                4. For comparisons, identify similarities and differences supported by the evidence.
                5. Do not invent facts or unsupported conclusions.
                6. If the evidence is insufficient, clearly say so.
                7. Do not claim to have searched any documents.
                8. Return a clear analysis that can be used by the answer-generation component.

                PLANNED REASONING FOCUS:
                %s

                DOCUMENT CONTEXT:
                %s

                MEMORY CONTEXT:
                %s

                QUESTION:
                %s

                REASONING:
                """.formatted(
                        planDirective == null || planDirective.isBlank()
                                ? "Answer the user's document question."
                                : planDirective,
                        safeDocumentContext,
                        safeMemoryContext,
                        question);

        String response = chatClient.complete(prompt, false);
        if (response == null || response.isBlank()) {
            throw new ExternalServiceException(
                    "Chat API returned an empty reasoning response.");
        }

        return response.trim();
    }
}
