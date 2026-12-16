# Changelog

All notable upgrades made across the Citeline Enterprise RAG platform and key engineering trade-offs.

## Summary of Changes

### 1. UI & Branding (`Citeline`)
- Rebranded the application to **Citeline** with a custom SVG geometric mark and unified **Teal (`#14b8a6`)** accent system on top of a monochrome zinc dark palette.
- Centered the responsive auth workspace (`max-w-[1000px]`, mobile stacking below `768px`) with WCAG AA text contrast, visible keyboard focus rings, spinner + disabled submit state, inline field/server validation, and working show/hide password toggles.
- Gated quick demo accounts strictly behind `import.meta.env.DEV` (`Demo accounts (development only)`) and cleared initial credential values.
- Replaced hardcoded status and safety copy with live `/api/health` checks (PostgreSQL + Pinecone + LLM reachability with `UP` / `DEGRADED` / `DOWN` states).

### 2. Hybrid RAG Pipeline & Verification
- Implemented **section- and heading-aware PDFBox chunking** (`1,800` max chars per chunk, `12%` overlap) storing `doc_id`, `doc_name`, `page_number`, `section_title`, `allowed_roles`, and `uploaded_at`.
- Built **hybrid retrieval**: Okapi BM25 (`Bm25RetrieverService`) + Pinecone dense vector search merged via **Reciprocal Rank Fusion (`RRF_K = 60`)**, followed by **Cohere Rerank (`rerank-v3.5`) / built-in cross-score reranking** returning top-5 chunks.
- Added **prompt-injection sanitization** (`PromptSanitizer`) wrapping retrieved snippets inside `<untrusted_document_context>` tags and redacting instruction-override payloads.
- Added **claim-level citation verification** (`CitationVerificationService`) checking numeric and term overlap against cited `[doc_name, p. X]` chunks, computing real `verifiedClaimsCount` / `unsupportedClaimsCount`, dropping unverified claims, and falling back to `"I couldn't find this in the available documents"` below threshold.

### 3. Security & Access Control
- Enforced RBAC (`ROLE_USER` vs `ROLE_ADMIN`) at **retrieval time** via metadata filters in both Pinecone (`user_accessible == true`) and PostgreSQL BM25 queries, preventing employee queries from retrieving admin-only documents.
- Switched to short-lived access JWTs (`15m` default) paired with SHA-256 hashed rotating **refresh tokens** (`POST /api/auth/refresh`, `POST /api/auth/logout`) and automatic silent refresh in the React API client.
- Added fixed-window **rate limiting** (`429 Too Many Requests`) on `POST /api/auth/login` and `POST /api/rag/query`.
- Hardened PDF validation: `20 MB` max limit, `%PDF-` signature validation, page-count scanning, and encrypted/corrupt PDF rejection.
- Added an admin-only **Security Audit Trail** (`GET /api/admin/audit-logs`) logging user, role, query, cited documents, verification counts, feedback, and timestamp.

### 4. Product Features & Evaluation
- Added local PDF disk storage and RBAC-protected streaming (`GET /api/documents/{id}/file`) powering an interactive **`pdfjs-dist` PDF Viewer Modal** that opens directly on cited pages and highlights matching passages.
- Added per-user query history, persistent **thumbs up/down feedback** (`POST /api/rag/history/{id}/feedback`), and **async queued ingestion** (`QUEUED -> PROCESSING -> INDEXED / FAILED`) with UI polling.
- Added `/eval` with **36 Q&A/source/RBAC/abstention triples** generating `eval/report.md` (`Recall@5: 100.0%`, `Faithfulness: 97.2%`, `Citation Accuracy: 97.2%` offline).

---

## Key Trade-Offs

- **Chunk Size & Overlap (`~1,800 chars`, `12%` overlap vs small 250-char chunks):** Larger section-bounded chunks preserve policy clauses, approval thresholds, and context tables intact rather than fragmenting rules across splits, at the expense of slightly higher LLM input token usage per top-5 call.
- **Embedding Model (`gemini-embedding-001` at `1536` dimensions):** Matches standard Pinecone `1536d` cosine indexes while keeping zero-cost API compatibility; MRL dimensionality reduction (`1536` vs `3072`) trades minimal fine-grained semantic resolution for half the Pinecone storage & vector latency.
- **Latency vs Accuracy (Hybrid RRF + Reranker + Claim Verification):** Adding BM25 fusion, reranking, and deterministic claim verification adds ~15–40 ms locally (or ~200 ms if `COHERE_API_KEY` is enabled) compared to raw single-vector search, substantially reducing exact-term misses (`CFO`, `$50,000`, `Net-30`) and uncited hallucinations.
- **Offline Rate Limiter vs Distributed Store:** The in-memory `ConcurrentHashMap` rate limiter avoids a Redis dependency for single-node deployments; horizontal multi-instance scaling would swap this service to Redis/Bucket4j.
