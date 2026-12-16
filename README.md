# Enterprise Knowledge Retrieval System (RAG Architecture)

A full-stack Retrieval-Augmented Generation (RAG) platform built with **Spring Boot 3.4**, **Spring AI 1.0**, **Pinecone**, **PostgreSQL**, and **React + Vite + Tailwind CSS**.

## Monorepo Structure

```text
.
├── backend/     # Spring Boot 3.4 + Java 17 + Spring AI + PostgreSQL + Pinecone
├── frontend/    # React + Vite + Tailwind CSS dashboard
├── .env.example # Backend environment variables template
└── README.md
```

## Architecture Highlights

1. **Auth & RBAC:** Stateless JWT authentication (`ROLE_ADMIN` for PDF upload/deletion, `ROLE_USER` for knowledge base querying).
2. **Ingestion Pipeline:** Admin PDF upload -> Apache Tika extraction -> `TokenTextSplitter` (~500 tokens + overlap) -> OpenAI `text-embedding-3-small` embeddings -> Pinecone vector upsert with `documentId`, `fileName`, and `pageNumber` metadata -> Status tracked in PostgreSQL.
3. **RAG Query Pipeline:** Natural language query -> Pinecone cosine similarity search (top-5 chunks) -> Spring AI `ChatClient` (`gpt-4o-mini`) grounded synthesis -> Verified answer with exact clickable document citations & audit history.

## Running Locally

### 1. Backend (`/backend`)
Set the environment variables from `.env.example` (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `OPENAI_API_KEY`, `PINECONE_API_KEY`, `PINECONE_INDEX_NAME`, `JWT_SECRET`), then run:

```bash
cd backend
./mvnw.cmd spring-boot:run   # Windows (or ./mvnw spring-boot:run on macOS/Linux)
```

To run backend unit and security tests:

```bash
cd backend
./mvnw.cmd test
```

### 2. Frontend (`/frontend`)
Requires **Node.js 18+** and **npm**:

```bash
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173`. Vite proxies `/api` requests to `http://localhost:8080`.
