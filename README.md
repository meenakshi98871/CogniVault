# CogniVault
### Agentic RAG & Hierarchical Memory System

CogniVault is an AI-powered knowledge management system that combines Retrieval-Augmented Generation (RAG), agent-based orchestration, and hierarchical memory to deliver context-aware responses from documents and conversation history.

Built using Java Spring Boot, React, PostgreSQL, Python, and Ollama.

## Features

- **Document Q&A:** Retrieve relevant information from uploaded documents.
- **Semantic Search:** Find relevant content using vector embeddings and similarity search.
- **Agentic RAG:** Coordinate specialized AI agents for retrieval and response generation.
- **Hierarchical Memory:** Organize information into working, episodic, and semantic memory.
- **Conversation Summarization:** Manage longer conversations using transformer-based summarization.
- **Local LLM Integration:** Run language and embedding models through Ollama.

## Architecture

```mermaid
flowchart TD
    A[React Frontend] --> B[Spring Boot Backend]
    B --> C[Document Processing]
    B --> D[Agentic RAG]
    B --> E[Conversation Memory]
    C --> F[Embeddings]
    D --> G[AI Agents]
    E --> H[Summarization]
    F --> I[(PostgreSQL + pgvector)]
    G --> I
    H --> I
    B --> J[Python Transformer Service]
    J --> K[Ollama]
```

## Tech Stack

| Category | Technologies |
|---|---|
| Backend | Java 17, Spring Boot |
| Frontend | React, Vite |
| Database | PostgreSQL, pgvector |
| AI/ML | RAG, Embeddings, Agentic AI |
| Models | Llama 3.2, Nomic Embed Text |
| Processing | Python, FastAPI |
| Tools | Git, GitHub, Maven, Ollama |

## Getting Started

### Prerequisites
- Java 17
- Python
- Node.js and npm
- PostgreSQL with pgvector
- Ollama

### Clone Repository

```bash
git clone https://github.com/meenakshi98871/CogniVault.git
cd CogniVault
```

### Start Backend

```powershell
.\mvnw.cmd spring-boot:run
```

### Start Frontend

```bash
cd frontend
npm install
npm run dev
```

Start PostgreSQL, Ollama, and the Python transformer service using their respective project configurations.

## Development Status

CogniVault is an actively evolving project. Current development focuses on improving:

- Agent orchestration and retrieval.
- Hierarchical conversational memory.
- Summarization quality.
- Integration testing and reliability.

## Author

**Meenakshi Kumawat**
