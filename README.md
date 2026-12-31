# CogniVault

## What Is CogniVault?

CogniVault helps people find answers in their documents. Upload a text file, ask a question, and get an answer with references to the retrieved document chunks.

## Problem We Faced

Large documents are slow to review by hand. Ordinary keyword search can miss relevant passages when a question uses different words from the document, and it does not combine information from related passages.

## Our Solution

CogniVault turns uploaded text into searchable document chunks. It creates an embedding for each chunk and stores the vectors in PostgreSQL with pgvector.

When someone asks a question, the backend analyzes the question and creates a plan. It embeds the search query, retrieves nearby document chunks, and uses the configured AI chat API to reason over the retrieved text and draft an answer. The response includes source citations for the retrieved chunks. The application checks that citation IDs exist and have some lexical overlap with cited passages; this check does not prove that a passage semantically supports a claim.

## Technology Stack

- Java 17 and Spring Boot
- Python and FastAPI
- PostgreSQL and pgvector
- React and Vite
- Transformer-based summarization where applicable
- Configurable OpenAI-compatible AI chat and embedding APIs

## Results and Performance

The following are historical benchmarks from the local Ollama runtime. They do not measure the current configurable API providers, and should not be used to predict their latency.

| Historical measurement | Runs and scope | Before | After | Change |
|---|---|---:|---:|---:|
| Planning endpoint | 3 measured requests per condition, plus one warm-up each; `GET /api/documents/plan` | 15,658 ms average | 14,347 ms average | 8.4% lower; 1.09x speedup |
| Planning Agent stage | Same 3 measured requests per condition | 11,911 ms average | 9,144 ms average | 23.2% lower; 1.30x speedup |
| Query Understanding warm inference | 2 runs per condition; compares the second warm run only | 4,889 ms | 3,771 ms | 22.9% lower; 1.30x speedup |

The Query Understanding two-run averages did not improve: 4,597.5 ms before versus 5,096 ms after. The reported 22.9% is only the selected second-run comparison. Neither benchmark establishes end-to-end semantic retrieval performance.

Sources: [Day 3 report](src/main/Docs/2026-12-26.md), [Day 5 report](src/main/Docs/2026-12-29.md).

## Current Capabilities and Limitations

- Text document upload, chunking, embedding, semantic retrieval, multi-agent answering, and source citations have focused automated tests.
- Chat and embedding clients have mocked HTTP tests; the production AI providers and PostgreSQL have not been verified together end to end in the current environment.
- CogniVault requires exactly 768 embedding dimensions. A provider and model must support that output.
- Stored vectors are tied to the model that created them. Re-embed all existing chunks before switching embedding models; matching dimensions do not make different models' vectors compatible.
- Citation checks validate source IDs and basic word overlap only. They cannot establish semantic entailment, and may reject valid paraphrases or accept claims that share words but are unsupported.

## Setup

Start PostgreSQL with pgvector, then copy `.env.example` to `.env` and set:

- `AI_CHAT_BASE_URL`, `AI_CHAT_API_KEY`, `AI_CHAT_MODEL`
- `AI_EMBEDDING_BASE_URL`, `AI_EMBEDDING_API_KEY`, `AI_EMBEDDING_MODEL`

Use separate credentials when the providers require them. The base URLs should point to the compatible API base; CogniVault appends `/chat/completions` and `/embeddings`. Choose an embedding model that returns exactly 768 dimensions. Keep `.env` local and do not commit credentials.

Set `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, and `SPRING_DATASOURCE_PASSWORD` separately for PostgreSQL; these database settings are not included in `.env.example`.

Run the backend with `./mvnw spring-boot:run` (Windows: `mvnw.cmd spring-boot:run`) and the frontend with `npm run dev` from `frontend/`.
