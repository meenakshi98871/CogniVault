import { useState, useEffect, useCallback } from "react";
import "./App.css";

async function fetchDocumentCounts(signal) {
  const [documentsResponse, chunksResponse] = await Promise.all([
    fetch("http://localhost:8080/api/documents", { signal }),
    fetch("http://localhost:8080/api/documents/count", { signal }),
  ]);

  if (!documentsResponse.ok || !chunksResponse.ok) {
    throw new Error("Failed to load counts");
  }

  return {
    chunks: await documentsResponse.json(),
    totalChunks: await chunksResponse.json(),
  };
}

function App() {
  const [question, setQuestion] = useState("");
  const [answer, setAnswer] = useState("");
  const [executionLog, setExecutionLog] = useState([]);
  const [citations, setCitations] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [uploading, setUploading] = useState(false);
  const [uploadMessage, setUploadMessage] = useState("");
  const [documentCount, setDocumentCount] = useState(0);
  const [chunkCount, setChunkCount] = useState(0);

  const applyCounts = useCallback(({ chunks, totalChunks }) => {
    setChunkCount(Number(totalChunks));
    setDocumentCount(
      new Set(chunks.map((chunk) => chunk.documentName)).size
    );
  }, []);

  const loadCounts = async (signal) => {
    try {
      const counts = await fetchDocumentCounts(signal);
      if (signal?.aborted) return;
      applyCounts(counts);
    } catch (err) {
      if (!signal?.aborted) {
        console.error("Could not load document counts:", err);
      }
    }
  };

  useEffect(() => {
    const controller = new AbortController();
    fetchDocumentCounts(controller.signal)
      .then((counts) => {
        if (!controller.signal.aborted) {
          applyCounts(counts);
        }
      })
      .catch((err) => {
        if (!controller.signal.aborted) {
          console.error("Could not load document counts:", err);
        }
      });

    return () => controller.abort();
  }, [applyCounts]);
  const handleUpload = async (event) => {
  const file = event.target.files[0];

  if (!file) return;

  if (!file.name.toLowerCase().endsWith(".txt")) {
    setUploadMessage("Please select a .txt file.");
    return;
  }

  setUploading(true);
  setUploadMessage("");

  try {
    const formData = new FormData();
    formData.append("file", file);

    const response = await fetch(
      "http://localhost:8080/api/documents/upload",
      {
        method: "POST",
        body: formData,
      }
    );

    const result = await response.text();

    if (!response.ok) {
      throw new Error(result || "Upload failed.");
    }

    setUploadMessage(`Successfully uploaded ${file.name}!`);
    await loadCounts();
  } catch (error) {
    setUploadMessage(`Upload failed: ${error.message}`);
  } finally {
    setUploading(false);
    event.target.value = "";
  }
};

  const handleSubmit = async (event) => {
    event.preventDefault();

    if (!question.trim() || loading) return;

    setLoading(true);
    setAnswer("");
    setExecutionLog([]);
    setCitations([]);
    setError("");

    try {
      const response = await fetch(
        `http://localhost:8080/api/documents/ask/workflow?q=${encodeURIComponent(
          question
        )}`
      );

      const responseBody = await response.text();
      let result;
      try {
        result = responseBody ? JSON.parse(responseBody) : null;
      } catch {
        result = { message: responseBody };
      }

      if (!response.ok) {
        const backendMessage = typeof result === "string"
          ? result
          : result?.message;
        const isSafeMessage = typeof backendMessage === "string"
          && backendMessage.trim()
          && !/<\/?[a-z][^>]*>/i.test(backendMessage)
          && !/(^\s*at\s|Exception|Traceback|Caused by:)/mi.test(backendMessage);

        throw new Error(
          isSafeMessage
            ? backendMessage
            : `Request failed (HTTP ${response.status}). Please try again.`
        );
      }

      if (!result || typeof result !== "object") {
        throw new Error("Failed to get an answer.");
      }

      setAnswer(result.answer);
      setExecutionLog(result.executionLog || []);
      setCitations(result.retrievedChunks || []);
    } catch (err) {
      setError(
        err.message === "Failed to fetch"
          ? "Could not connect to CogniVault. Check that Spring Boot is running."
          : err.message || "Something went wrong. Please try again."
      );
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="app">
      <aside className="sidebar">
        <h2>🧠 CogniVault</h2>
        <p className="subtitle">AI Document Intelligence</p>

        <nav>
          <div className="nav-item active">▦ Dashboard</div>
          <div className="nav-item">▤ Documents</div>
          <div className="nav-item">⌕ Semantic Search</div>
          <div className="nav-item">✧ AI Assistant</div>
        </nav>

        <div className="sidebar-bottom">
          <span className="status-dot"></span> AI Provider
        </div>
      </aside>

      <main className="main">
        <header className="topbar">
          <div>
            <h1>Dashboard</h1>
            <p>Your personal knowledge workspace</p>
          </div>
          <span className="badge">● System Online</span>
        </header>

        <section className="welcome">
          <p className="eyebrow">YOUR KNOWLEDGE, CONNECTED</p>
          <h2>Welcome to CogniVault</h2>
          <p>
            Upload documents, explore their meaning, and get AI-powered
            answers from your own knowledge base.
          </p>
        </section>

        <section className="stats">
          <article className="stat-card">
            <span>Documents</span>
            <h2>{documentCount}</h2>
            <p>Uploaded to your vault</p>
          </article>

          <article className="stat-card">
            <span>Text chunks</span>
            <h2>{chunkCount}</h2>
            <p>Processed for retrieval</p>
          </article>

          <article className="stat-card">
            <span>AI model</span>
            <h2 className="model">Configured AI Model</h2>
            <p>Configured through backend environment variables</p>
          </article>
        </section>

        <section className="workspace">
          <article className="panel">
            <div className="panel-heading">
              <div>
                <h3>Upload documents</h3>
                <p>Add files to your knowledge base</p>
              </div>
              <span className="panel-icon">↑</span>
            </div>

            <label className="upload-area">
              <span className="upload-icon">⇧</span>
              <strong>Choose a document</strong>
              <span>TXT files supported by the current backend</span>
              <input
                type="file"
                accept=".txt,text/plain"
                onChange={handleUpload}
                disabled={uploading}
              />
            </label>

            {uploadMessage && (
              <p className={`hint ${uploadMessage.includes("failed") ? "error" : "success"}`}>
                {uploadMessage}
              </p>
            )}
          </article>

          <article className="panel">
            <div className="panel-heading">
              <div>
                <h3>Ask your documents</h3>
                <p>Explore your knowledge with AI</p>
              </div>
              <span className="panel-icon">✧</span>
            </div>

            {!answer && !loading && !error && (
              <div className="chat-placeholder">
                <div className="assistant-icon">✧</div>
                <strong>What would you like to know?</strong>
                <p>Ask a question about your uploaded documents.</p>
              </div>
            )}

            {loading && (
              <div className="chat-placeholder">
                <div className="assistant-icon">✧</div>
                <strong>Thinking...</strong>
                <p>Searching your documents and generating an answer.</p>
              </div>
            )}

            {answer && (
              <div className="answer-box" aria-live="polite">
                <strong>✧ CogniVault's Answer</strong>
                <p>{answer}</p>
                {citations.length > 0 && (
                  <section className="answer-citations" aria-label="Sources">
                    <h4>Sources</h4>
                    <ol>
                      {citations.map((citation, index) => (
                        <li key={citation.id}>
                          <strong>[{index + 1}] {citation.documentName}</strong>
                          <span>Chunk {citation.chunkIndex + 1}</span>
                          <blockquote>{citation.content}</blockquote>
                        </li>
                      ))}
                    </ol>
                  </section>
                )}
                {executionLog.length > 0 && (
                  <details className="execution-log">
                    <summary>Agent execution log</summary>
                    <ol>
                      {executionLog.map((step) => (
                        <li key={`${step.step}-${step.agent}`}>
                          <strong>{step.agent}</strong>
                          <span>{step.status}</span>
                          <pre>{step.output}</pre>
                        </li>
                      ))}
                    </ol>
                  </details>
                )}
              </div>
            )}

            {error && (
              <div className="answer-box error-box" role="alert">
                <strong>Something went wrong</strong>
                <p>{error}</p>
              </div>
            )}

            <form className="question-form" onSubmit={handleSubmit}>
              <input
                value={question}
                onChange={(event) => setQuestion(event.target.value)}
                placeholder="Ask something about your documents..."
                aria-label="Your question"
                disabled={loading}
              />

              <button
                type="submit"
                aria-label="Send question"
                disabled={loading || !question.trim()}
              >
                {loading ? "…" : "➤"}
              </button>
            </form>
          </article>
        </section>

        <footer>CogniVault · Built with React, Spring Boot & configurable AI APIs</footer>
      </main>
    </div>
  );
}

export default App;
