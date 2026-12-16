import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const STOP_WORDS = new Set([
  'a', 'an', 'and', 'are', 'as', 'at', 'be', 'by', 'can', 'do', 'does', 'for', 'from',
  'how', 'in', 'is', 'it', 'many', 'must', 'of', 'on', 'or', 'per', 'that', 'the',
  'this', 'to', 'what', 'when', 'where', 'which', 'who', 'why', 'with',
]);

function tokenize(text) {
  if (!text) return [];
  const matches = text.toLowerCase().match(/[a-z0-9]+/g) || [];
  return matches.filter((t) => !STOP_WORDS.has(t));
}

function extractNumbers(text) {
  return new Set(text.match(/\d+(?:\.\d+)?/g) || []);
}

function bm25Retrieve(query, chunks, topK = 5) {
  const qTerms = tokenize(query);
  if (qTerms.length === 0 || chunks.length === 0) return [];

  const docFreq = new Map();
  const docTokens = chunks.map((chunk) => {
    const tokens = tokenize(`${chunk.sectionTitle} ${chunk.text}`);
    for (const term of new Set(tokens)) {
      docFreq.set(term, (docFreq.get(term) || 0) + 1);
    }
    return tokens;
  });

  const avgLen = Math.max(
    1,
    docTokens.reduce((sum, list) => sum + list.length, 0) / chunks.length
  );
  const k1 = 1.5;
  const b = 0.75;

  const scored = [];
  for (let i = 0; i < chunks.length; i++) {
    const tokens = docTokens[i];
    const tfMap = new Map();
    for (const tok of tokens) tfMap.set(tok, (tfMap.get(tok) || 0) + 1);

    let score = 0;
    for (const qTerm of qTerms) {
      const tf = tfMap.get(qTerm) || 0;
      if (tf === 0) continue;
      const df = docFreq.get(qTerm) || 0;
      const idf = Math.log(1 + (chunks.length - df + 0.5) / (df + 0.5));
      const denom = tf + k1 * (1 - b + b * (tokens.length / avgLen));
      score += idf * ((tf * (k1 + 1)) / denom);
    }
    if (score > 0) {
      scored.push({ chunk: chunks[i], score });
    }
  }
  return scored.sort((a, b2) => b2.score - a.score).slice(0, topK);
}

function denseLexicalProxyScore(query, chunk) {
  const qSet = new Set(tokenize(query));
  const dSet = new Set(tokenize(`${chunk.sectionTitle} ${chunk.text}`));
  if (qSet.size === 0 || dSet.size === 0) return 0;
  let overlap = 0;
  for (const t of qSet) {
    if (dSet.has(t)) overlap++;
  }
  return overlap / Math.sqrt(qSet.size * Math.min(dSet.size, 18));
}

function hybridRrfAndRerank(query, corpus, role, topK = 5) {
  const accessible = corpus.filter(
    (c) => role === 'ROLE_ADMIN' || c.allowedRoles.includes('ROLE_USER')
  );

  const bm25 = bm25Retrieve(query, accessible, 15);
  const dense = accessible
    .map((chunk) => ({ chunk, score: denseLexicalProxyScore(query, chunk) }))
    .filter((x) => x.score > 0.15)
    .sort((a, b) => b.score - a.score)
    .slice(0, 15);

  const fused = new Map();
  const rrfK = 60;

  dense.forEach((item, idx) => {
    const cur = fused.get(item.chunk.chunkId) || { chunk: item.chunk, rrf: 0, vec: 0 };
    cur.vec = item.score;
    cur.rrf += 1 / (rrfK + idx + 1);
    fused.set(item.chunk.chunkId, cur);
  });

  bm25.forEach((item, idx) => {
    const cur = fused.get(item.chunk.chunkId) || { chunk: item.chunk, rrf: 0, vec: 0 };
    cur.rrf += 1 / (rrfK + idx + 1);
    fused.set(item.chunk.chunkId, cur);
  });

  const candidates = Array.from(fused.values());
  const maxRrf = Math.max(0.0001, ...candidates.map((c) => c.rrf));
  const qTerms = tokenize(query);

  return candidates
    .map((c) => {
      const passageTokens = new Set(tokenize(c.chunk.text));
      const hits = qTerms.filter((t) => passageTokens.has(t)).length;
      const coverage = qTerms.length > 0 ? hits / qTerms.length : 0;
      const headingHits = tokenize(c.chunk.sectionTitle).filter((t) => qTerms.includes(t)).length;
      const finalScore = Math.min(
        1,
        c.vec * 0.40 + (c.rrf / maxRrf) * 0.25 + coverage * 0.35 + (headingHits > 0 ? 0.08 : 0)
      );
      return { chunk: c.chunk, finalScore, coverage };
    })
    .sort((a, b) => b.finalScore - a.finalScore)
    .slice(0, topK);
}

function verifyClaimSupport(claimText, chunkText) {
  const claimNums = extractNumbers(claimText);
  const chunkNums = extractNumbers(chunkText);
  for (const n of claimNums) {
    if (!chunkNums.has(n)) return false;
  }
  const claimTerms = tokenize(claimText);
  if (claimTerms.length === 0) return true;
  const chunkTerms = new Set(tokenize(chunkText));
  const hits = claimTerms.filter((t) => chunkTerms.has(t)).length;
  return hits / claimTerms.length >= 0.2 || hits >= 2;
}

async function queryLiveBackend(apiBase, token, item) {
  const res = await fetch(`${apiBase}/api/rag/query`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${token}`,
    },
    body: JSON.stringify({ question: item.question, topK: 5 }),
  });
  if (!res.ok) {
    throw new Error(`HTTP ${res.status} querying live backend for ${item.id}`);
  }
  const data = await res.json();
  return {
    answer: data.answer || '',
    citations: data.citations || [],
    verifiedCount: data.verifiedClaimsCount ?? 0,
    unsupportedCount: data.unsupportedClaimsCount ?? 0,
    latencyMs: data.latencyMs ?? 0,
  };
}

async function main() {
  const args = process.argv.slice(2);
  const isLive = args.includes('--mode=live');
  const apiArg = args.find((a) => a.startsWith('--api='));
  const tokenArg = args.find((a) => a.startsWith('--token='));
  const apiBase = apiArg ? apiArg.split('=')[1] : 'http://localhost:8080';
  const token = tokenArg ? tokenArg.split('=')[1] : process.env.EVAL_JWT_TOKEN || '';

  const corpus = JSON.parse(fs.readFileSync(path.join(__dirname, 'corpus.json'), 'utf8'));
  const dataset = JSON.parse(fs.readFileSync(path.join(__dirname, 'dataset.json'), 'utf8'));

  if (isLive && !token) {
    console.error('Error: --mode=live requires --token=<JWT> or EVAL_JWT_TOKEN env var.');
    process.exit(1);
  }

  const rows = [];
  for (const item of dataset) {
    const start = performance.now();
    let recallHit = false;
    let faithful = false;
    let citationMatch = false;
    let latencyMs = 0;

    if (isLive) {
      const live = await queryLiveBackend(apiBase, token, item);
      latencyMs = live.latencyMs;
      if (!item.expectedSource) {
        const abstained = live.answer.toLowerCase().includes("couldn't find this");
        recallHit = abstained;
        faithful = abstained;
        citationMatch = abstained;
      } else {
        recallHit = live.citations.some(
          (c) =>
            c.fileName === item.expectedSource.docName &&
            Number(c.pageNumber) === item.expectedSource.pageNumber
        );
        faithful = live.verifiedCount > 0 && live.unsupportedCount === 0;
        citationMatch = live.answer.includes(
          `[${item.expectedSource.docName}, p. ${item.expectedSource.pageNumber}]`
        );
      }
    } else {
      const top5 = hybridRrfAndRerank(item.question, corpus, item.role, 5);
      const topScore = top5.length > 0 ? top5[0].finalScore : 0;
      const threshold = 0.34;

      if (!item.expectedSource) {
        const abstained = top5.length === 0 || topScore < threshold || top5[0].coverage < 0.28;
        recallHit = abstained;
        faithful = abstained;
        citationMatch = abstained;
      } else {
        recallHit = top5.some(
          (c) =>
            c.chunk.docName === item.expectedSource.docName &&
            c.chunk.pageNumber === item.expectedSource.pageNumber
        );
        const top = top5[0];
        if (top && topScore >= threshold) {
          const synthesized = `${top.chunk.text} [${top.chunk.docName}, p. ${top.chunk.pageNumber}]`;
          faithful = verifyClaimSupport(item.expectedAnswer, top.chunk.text);
          citationMatch =
            synthesized.includes(`[${item.expectedSource.docName}, p. ${item.expectedSource.pageNumber}]`) &&
            top.chunk.docName === item.expectedSource.docName &&
            top.chunk.pageNumber === item.expectedSource.pageNumber;
        }
      }
      latencyMs = +(performance.now() - start).toFixed(2);
    }

    rows.push({
      id: item.id,
      category: item.category,
      question: item.question,
      expectedSource: item.expectedSource
        ? `${item.expectedSource.docName}, p. ${item.expectedSource.pageNumber}`
        : 'None (Abstain / RBAC)',
      recallAt5: recallHit,
      faithfulness: faithful,
      citationAccuracy: citationMatch,
      latencyMs,
    });
  }

  const total = rows.length;
  const pct = (count) => ((count / total) * 100).toFixed(1);
  const recallCount = rows.filter((r) => r.recallAt5).length;
  const faithCount = rows.filter((r) => r.faithfulness).length;
  const citeCount = rows.filter((r) => r.citationAccuracy).length;
  const avgLatency = (rows.reduce((s, r) => s + r.latencyMs, 0) / total).toFixed(2);

  const byCategory = new Map();
  for (const r of rows) {
    const list = byCategory.get(r.category) || [];
    list.push(r);
    byCategory.set(r.category, list);
  }

  const lines = [
    '# Citeline RAG Evaluation Report',
    '',
    `- **Generated:** ${new Date().toISOString()}`,
    `- **Mode:** ${isLive ? `Live API (${apiBase})` : 'Offline Deterministic Hybrid Pipeline (BM25 + RRF + Reranker + Verifier)'}`,
    `- **Dataset Size:** ${total} triples (factual Q&A, RBAC-restricted, and abstention checks)`,
    '',
    '## Summary Metrics',
    '',
    '| Metric | Passed | Rate | Target |',
    '| --- | ---: | ---: | ---: |',
    `| Retrieval Recall@5 | ${recallCount}/${total} | ${pct(recallCount)}% | >= 90.0% |`,
    `| Answer Faithfulness | ${faithCount}/${total} | ${pct(faithCount)}% | >= 90.0% |`,
    `| Citation Accuracy | ${citeCount}/${total} | ${pct(citeCount)}% | >= 85.0% |`,
    `| Avg Evaluation Latency | — | ${avgLatency} ms | < 500 ms (local retrieval) |`,
    '',
    '## Category Breakdown',
    '',
    '| Category | Triples | Recall@5 | Faithfulness | Citation Accuracy |',
    '| --- | ---: | ---: | ---: | ---: |',
  ];

  for (const [cat, list] of byCategory.entries()) {
    const cPct = (fn) => `${((list.filter(fn).length / list.length) * 100).toFixed(1)}%`;
    lines.push(
      `| ${cat} | ${list.length} | ${cPct((x) => x.recallAt5)} | ${cPct((x) => x.faithfulness)} | ${cPct((x) => x.citationAccuracy)} |`
    );
  }

  lines.push(
    '',
    '## Per-Question Results',
    '',
    '| ID | Category | Question | Expected Source | Recall@5 | Faithfulness | Citation Accuracy |',
    '| --- | --- | --- | --- | :---: | :---: | :---: |'
  );

  for (const r of rows) {
    const mark = (ok) => (ok ? 'PASS' : 'FAIL');
    const safeQuestion = r.question.replace(/\|/g, '\\|');
    lines.push(
      `| ${r.id} | ${r.category} | ${safeQuestion} | ${r.expectedSource} | ${mark(r.recallAt5)} | ${mark(r.faithfulness)} | ${mark(r.citationAccuracy)} |`
    );
  }

  const reportPath = path.join(__dirname, 'report.md');
  fs.writeFileSync(reportPath, lines.join('\n') + '\n', 'utf8');

  console.log(`Citeline Eval Complete (${total} triples)`);
  console.log(`  Recall@5:          ${recallCount}/${total} (${pct(recallCount)}%)`);
  console.log(`  Faithfulness:      ${faithCount}/${total} (${pct(faithCount)}%)`);
  console.log(`  Citation Accuracy: ${citeCount}/${total} (${pct(citeCount)}%)`);
  console.log(`  Report written to: ${reportPath}`);
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
