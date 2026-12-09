
# Agentic RAG

An AI-powered document question-answering system, built with Java, Spring Boot, and a locally running LLM using Ollama.

## Planned Features

- Document ingestion and text extraction
- Text chunking and embedding generation
- Semantic retrieval using a vector database
- Local LLM-based answer generation
- Web-based chat interface
- Future extension to Agentic RAG with planning, validation, and memory

## Testing

Run the default unit and database integration tests with:

```powershell
mvn test
```

The live Ollama and Python summarizer tests are opt-in. Start PostgreSQL, Ollama
with the `llama3.2:3b` and `nomic-embed-text` models, and the Python summarizer
on `127.0.0.1:8000`, then run in PowerShell:

```powershell
$env:COGNIVAULT_REAL_SERVICES = "true"
mvn -Dtest=AgentServicesIntegrationTest test
```

The live suite exercises individual LLM-backed agents, embeddings and memory
summarization, plus end-to-end orchestration across multiple documents. Its
answer checks require citations for document-supported responses.
