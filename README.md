# Citeline — Enterprise Knowledge Retrieval System (RAG)

A full-stack **Retrieval-Augmented Generation (RAG)** platform for enterprise PDFs, built with **Spring Boot 3.4**, **Spring AI 1.0**, **Pinecone**, **PostgreSQL**, **Apache PDFBox**, and **React + Vite + Tailwind CSS + pdfjs-dist**.

Citeline enforces retrieval-time role-based access control (RBAC), hybrid **Okapi BM25 + Pinecone vector search (RRF + reranking)**, prompt-injection neutralization, claim-level citation verification, and an inline PDF page & passage highlighter.

---

## Architecture Diagram

```mermaid
flowchart LR
    A["PDF Upload (20 MB max, RBAC tag)"] --> B["Section-Aware Chunking (PDFBox + 12% overlap)"]
    B --> C["Embedding Generation (1536-dim)"]
    C --> D["Pinecone Vector DB (Dense Cosine Index)"]
    B --> E["PostgreSQL BM25 Lexical Chunk Store"]
    Q["User Query (JWT + Rate Limiter)"] --> F["Hybrid Retriever (BM25 + Vector RRF + RBAC Filter)"]
    D --> F
    E --> F
    F --> G["Reranker (Cohere Rerank / Local Cross-Scorer Top-5)"]
    G --> H["Prompt-Sanitized LLM Grounded Synthesis"]
    H --> I["Citation Verification + Claim Filter"]
    I --> J["Cited Answer ([doc_name, p. X] + PDF Viewer)"]
```

---

## Monorepo Structure

```text
.
├── backend/       # Spring Boot 3.4 + Java 17 + Spring Security + Spring AI + PDFBox
├── frontend/      # React + Vite + Tailwind CSS + pdfjs-dist inline PDF viewer
├── eval/          # 36-triple benchmark dataset, runner script, and Markdown report
├── .env.example   # Environment variable template
├── CHANGELOG.md   # Upgrade summary and engineering trade-offs
└── README.md
```

---

## Environment Variables

Copy `.env.example` to `.env` in the repository root and configure the required values:

| Variable | Default / Required | Purpose |
| --- | --- | --- |
| `DB_URL` | `jdbc:postgresql://localhost:5432/enterprise_rag` | PostgreSQL JDBC URL |
| `DB_USERNAME` | `postgres` | PostgreSQL username |
| `DB_PASSWORD` | `postgres` | PostgreSQL password |
| `GEMINI_API_KEY` | Required (or `OPENAI_API_KEY`) | LLM chat & embedding API key |
| `AI_BASE_URL` | `https://generativelanguage.googleapis.com/v1beta/openai` | OpenAI-compatible inference base URL |
| `AI_CHAT_MODEL` | `gemini-3.5-flash-lite` | Grounded answer synthesis model |
| `AI_EMBEDDING_MODEL` | `gemini-embedding-001` | Embedding model (`1536` dimensions) |
| `PINECONE_API_KEY` | Required | Pinecone API key |
| `PINECONE_INDEX_NAME` | `enterprise-rag` | Pinecone index (`1536` dims, `cosine`) |
| `COHERE_API_KEY` | Optional | Enables Cohere `rerank-v3.5` API (falls back to built-in cross-scorer) |
| `JWT_SECRET` | Required (32+ chars) | HMAC-SHA256 signing secret |
| `JWT_EXPIRATION_MS` | `900000` (15 min) | Short-lived access JWT TTL |
| `JWT_REFRESH_EXPIRATION_MS` | `604800000` (7 days) | Rotating refresh token TTL |
| `UPLOADS_DIR` | `uploads` | Local PDF storage directory for in-app page viewing |
| `RATE_LIMIT_LOGIN_MAX` / `RATE_LIMIT_QUERY_MAX` | `15` / `30` per `60s` | Per-client login & query rate limits |

---

## Setup & Running Locally

### 1. Database & Vector Index Prerequisites
1. Create a PostgreSQL database named `enterprise_rag` (Hibernate `ddl-auto: update` creates `users`, `document_metadata`, `document_chunks`, `query_history`, and `refresh_tokens`).
2. Create a Pinecone index named `enterprise-rag` with `1536` dimensions and `cosine` metric.
3. Configure `.env` from `.env.example`.

### 2. Start Backend (`/backend`, Java 17+)
```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

Run backend unit & security tests:
```powershell
cd backend
.\mvnw.cmd clean test
```

### 3. Start Frontend (`/frontend`, Node.js 20+)
```powershell
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173`. Vite proxies `/api/*` requests to `VITE_API_BASE_URL` (default `http://localhost:8080`).

---

## Cloud Deployment (Render + Vercel)

1. **Backend + PostgreSQL (`Render`):**
   - Connect your GitHub repository to Render using the included [render.yaml](render.yaml) Blueprint (uses [backend/Dockerfile](backend/Dockerfile) + managed PostgreSQL `citeline-db`).
   - Add `GEMINI_API_KEY` and `PINECONE_API_KEY` in Render Environment settings; `$PORT` and `DB_*` are wired automatically.
2. **Frontend (`Vercel`):**
   - Import the `/frontend` directory into Vercel (`vercel.json` is preconfigured).
   - Set `VITE_API_BASE_URL` to your deployed Render backend URL (e.g., `https://citeline-backend.onrender.com`) and include your Vercel domain in `CORS_ALLOWED_ORIGINS`.

### 4. Run RAG Evaluation (`/eval`)
Offline deterministic hybrid retrieval + verification benchmark (36 triples):
```powershell
node eval/evaluate.mjs
```

Live end-to-end API benchmark (against a running backend):
```powershell
node eval/evaluate.mjs --mode=live --api=http://localhost:8080 --token=<JWT_ACCESS_TOKEN>
```

Results are written to [eval/report.md](eval/report.md).
