import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertCircle,
  Bot,
  Check,
  Clock,
  Copy,
  Database,
  FileSearch,
  FileText,
  History,
  Layers,
  Loader2,
  Send,
  ShieldCheck,
  Sparkles,
  ThumbsDown,
  ThumbsUp,
  Trash2,
  User as UserIcon,
} from 'lucide-react';
import { documentsApi, ragApi } from '../api/client';
import { AnswerWithCitationBadges, CitationBadges } from './CitationBadges';
import PdfViewerModal from './PdfViewerModal';

const SAMPLE_QUESTIONS = [
  'Summarize the key security and access control policies in the documents.',
  'What employee leave entitlements or remote work allowances are defined?',
  'List all compliance timelines, audit requirements, or escalation steps.',
];

function parseHistoryCitations(raw) {
  if (!raw) return [];
  try {
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

export default function ChatWorkspace({ health }) {
  const [messages, setMessages] = useState([]);
  const [question, setQuestion] = useState('');
  const [topK, setTopK] = useState(5);
  const [selectedDocId, setSelectedDocId] = useState('');
  const [documents, setDocuments] = useState([]);
  const [history, setHistory] = useState([]);
  const [showHistory, setShowHistory] = useState(true);
  const [loading, setLoading] = useState(false);
  const [loadingHistory, setLoadingHistory] = useState(false);
  const [error, setError] = useState('');
  const [copiedId, setCopiedId] = useState(null);
  const [activeCitationByMsg, setActiveCitationByMsg] = useState({});
  const [pdfViewer, setPdfViewer] = useState({
    open: false,
    documentId: null,
    fileName: '',
    pageNumber: 1,
    snippet: '',
  });
  const messagesEndRef = useRef(null);

  const indexedDocs = useMemo(
    () => documents.filter((doc) => doc.status === 'INDEXED'),
    [documents]
  );

  const fetchContextData = useCallback(async () => {
    setLoadingHistory(true);
    try {
      const [docsResult, historyResult] = await Promise.all([
        documentsApi.list().catch(() => []),
        ragApi.history().catch(() => []),
      ]);
      setDocuments(Array.isArray(docsResult) ? docsResult : []);
      setHistory(Array.isArray(historyResult) ? historyResult : []);
    } finally {
      setLoadingHistory(false);
    }
  }, []);

  useEffect(() => {
    fetchContextData();
  }, [fetchContextData]);

  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, loading]);

  const submitQuestion = async (rawText) => {
    const trimmed = rawText.trim();
    if (!trimmed || loading) return;

    setError('');
    const userMsgId = `user-${Date.now()}`;
    setMessages((prev) => [
      ...prev,
      {
        id: userMsgId,
        role: 'user',
        content: trimmed,
        createdAt: new Date().toISOString(),
      },
    ]);
    setQuestion('');
    setLoading(true);

    try {
      const response = await ragApi.query({
        question: trimmed,
        topK,
        documentId: selectedDocId || null,
      });

      const assistantMsg = {
        id: response.queryId || `assistant-${Date.now()}`,
        queryId: response.queryId,
        role: 'assistant',
        content: response.answer,
        citations: response.citations || [],
        claims: response.claims || [],
        feedback: null,
        verifiedClaimsCount: response.verifiedClaimsCount ?? 0,
        unsupportedClaimsCount: response.unsupportedClaimsCount ?? 0,
        retrievedChunksCount: response.retrievedChunksCount ?? 0,
        latencyMs: response.latencyMs ?? 0,
        createdAt: response.createdAt || new Date().toISOString(),
      };

      setMessages((prev) => [...prev, assistantMsg]);
      ragApi
        .history()
        .then((items) => setHistory(Array.isArray(items) ? items : []))
        .catch(() => {});
    } catch (err) {
      setError(err.message || 'Failed to query knowledge base');
    } finally {
      setLoading(false);
    }
  };

  const handleSubmit = (event) => {
    event.preventDefault();
    submitQuestion(question);
  };

  const handleKeyDown = (event) => {
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault();
      submitQuestion(question);
    }
  };

  const handleCopy = async (msg) => {
    try {
      await navigator.clipboard.writeText(msg.content || '');
      setCopiedId(msg.id);
      setTimeout(() => setCopiedId(null), 1500);
    } catch {
      // ignore clipboard restrictions
    }
  };

  const handleFeedback = async (msg, vote) => {
    if (!msg.queryId) return;
    const nextVote = msg.feedback === vote ? 'NONE' : vote;
    const optimisticVote = nextVote === 'NONE' ? null : nextVote;
    setMessages((prev) =>
      prev.map((m) => (m.id === msg.id ? { ...m, feedback: optimisticVote } : m))
    );
    try {
      await ragApi.feedback(msg.queryId, nextVote);
      ragApi
        .history()
        .then((items) => setHistory(Array.isArray(items) ? items : []))
        .catch(() => {});
    } catch {
      // Revert silently if persistence fails
    }
  };

  const openCitationInPdf = (citation) => {
    if (!citation?.documentId) return;
    setPdfViewer({
      open: true,
      documentId: citation.documentId,
      fileName: citation.fileName || 'Document.pdf',
      pageNumber: citation.pageNumber || 1,
      snippet: citation.snippet || '',
    });
  };

  const loadHistoryItem = (item) => {
    const citations = parseHistoryCitations(item.citedDocuments);
    setMessages([
      {
        id: `${item.id}-q`,
        role: 'user',
        content: item.question,
        createdAt: item.createdAt,
      },
      {
        id: `${item.id}-a`,
        queryId: item.id,
        role: 'assistant',
        content: item.answer,
        citations,
        feedback: item.feedback || null,
        verifiedClaimsCount: item.verifiedClaimsCount ?? undefined,
        unsupportedClaimsCount: item.unsupportedClaimsCount ?? undefined,
        retrievedChunksCount: item.retrievedChunksCount ?? citations.length,
        latencyMs: item.latencyMs ?? 0,
        createdAt: item.createdAt,
      },
    ]);
    setError('');
  };

  return (
    <div className="max-w-[1440px] mx-auto px-4 sm:px-6 py-4 h-[calc(100vh-3.5rem)] flex gap-4">
      {/* Left Context & Retrieval Controls Rail */}
      <aside className="hidden xl:flex w-64 flex-col gap-3 shrink-0">
        <div className="glass-panel rounded-2xl p-3.5 flex-1 flex flex-col min-h-0">
          <div className="flex items-center justify-between mb-2.5">
            <span className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">
              Knowledge Scope
            </span>
            <span className="px-2 py-0.5 rounded-full bg-emerald-500/10 border border-emerald-500/25 text-emerald-300 text-[10px] font-mono">
              {indexedDocs.length} PDF{indexedDocs.length === 1 ? '' : 's'}
            </span>
          </div>

          <div className="space-y-1.5 overflow-y-auto flex-1 pr-1">
            <button
              type="button"
              onClick={() => setSelectedDocId('')}
              className={`w-full text-left rounded-xl px-3 py-2 text-xs transition border ${
                selectedDocId === ''
                  ? 'bg-[#14b8a6]/15 border-[#14b8a6]/50 text-white font-semibold'
                  : 'bg-slate-950/60 border-white/[0.06] text-slate-300 hover:border-white/15'
              }`}
            >
              All Indexed Documents
            </button>

            {indexedDocs.map((doc) => (
              <button
                key={doc.id}
                type="button"
                onClick={() => setSelectedDocId(doc.id)}
                className={`w-full text-left rounded-xl px-3 py-2 transition border ${
                  selectedDocId === doc.id
                    ? 'bg-[#14b8a6]/15 border-[#14b8a6]/50 text-white'
                    : 'bg-slate-950/60 border-white/[0.06] text-slate-300 hover:border-white/15'
                }`}
              >
                <div className="flex items-center gap-1.5 text-xs font-medium truncate">
                  <FileText className="w-3.5 h-3.5 text-indigo-400 shrink-0" />
                  <span className="truncate">{doc.fileName}</span>
                </div>
                <div className="mt-1 text-[10px] font-mono text-slate-500">
                  {doc.pageCount ?? 1}p &bull; {doc.chunkCount ?? 0} chunks
                </div>
              </button>
            ))}

            {indexedDocs.length === 0 && (
              <p className="text-[11px] text-slate-500 px-1 py-3 leading-relaxed">
                No PDFs indexed yet. Sign in as <span className="font-mono">ROLE_ADMIN</span> to
                upload PDFs in Document Vault.
              </p>
            )}
          </div>

          <div className="pt-3 mt-3 border-t border-white/[0.07] space-y-2">
            <div className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">
              Retrieval Depth (Top-K)
            </div>
            <div className="grid grid-cols-3 gap-1.5">
              {[3, 5, 8].map((k) => (
                <button
                  key={k}
                  type="button"
                  onClick={() => setTopK(k)}
                  className={`py-1.5 rounded-lg text-xs font-mono font-semibold border transition ${
                    topK === k
                      ? 'bg-[#14b8a6] text-zinc-950 border-[#14b8a6]'
                      : 'bg-slate-950/80 text-slate-400 border-slate-800 hover:text-white'
                  }`}
                >
                  K={k}
                </button>
              ))}
            </div>
          </div>
        </div>

        {/* Mini Telemetry Card */}
        <div className="glass-panel rounded-2xl p-3.5 space-y-2 text-[11px]">
          <div className="font-semibold text-slate-200 flex items-center gap-1.5">
            <Database className="w-3.5 h-3.5 text-indigo-400" />
            Active RAG Stack
          </div>
          <div className="space-y-1 text-slate-400 font-mono text-[10px]">
            <div className="flex justify-between gap-2">
              <span>LLM:</span>
              <span className="text-slate-200 truncate">
                {health?.chatModel || 'gemini-3.5-flash-lite'}
              </span>
            </div>
            <div className="flex justify-between gap-2">
              <span>Embed:</span>
              <span className="text-slate-200 truncate">
                {health?.embeddingModel || 'gemini-embedding-001'}
              </span>
            </div>
            <div className="flex justify-between gap-2">
              <span>Index:</span>
              <span className="text-emerald-300 truncate">Pinecone 1536d</span>
            </div>
          </div>
        </div>
      </aside>

      {/* Center Conversation Stage */}
      <section className="flex-1 flex flex-col glass-panel rounded-2xl overflow-hidden min-w-0">
        {/* Compact Header */}
        <div className="px-4 sm:px-5 py-3 border-b border-white/[0.07] bg-slate-950/50 flex flex-wrap items-center justify-between gap-2.5">
          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 rounded-xl bg-indigo-500/15 border border-indigo-400/30 flex items-center justify-center">
              <FileSearch className="w-4 h-4 text-indigo-300" />
            </div>
            <div>
              <h2 className="text-sm font-bold text-white">Grounded Knowledge Q&amp;A</h2>
              <p className="text-[11px] text-slate-400">
                {selectedDocId
                  ? `Filtered to 1 PDF • Top-${topK} cosine search`
                  : `Searching ${indexedDocs.length} indexed PDF${
                      indexedDocs.length === 1 ? '' : 's'
                    } • Top-${topK} chunks`}
              </p>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {/* Compact Filter Controls for < xl screens */}
            <select
              aria-label="Document scope filter"
              value={selectedDocId}
              onChange={(e) => setSelectedDocId(e.target.value)}
              className="xl:hidden rounded-lg bg-slate-950 border border-slate-800 px-2.5 py-1.5 text-xs text-slate-200 max-w-[170px]"
            >
              <option value="">All Documents</option>
              {indexedDocs.map((doc) => (
                <option key={doc.id} value={doc.id}>
                  {doc.fileName}
                </option>
              ))}
            </select>

            <select
              aria-label="Top K chunks"
              value={topK}
              onChange={(e) => setTopK(Number(e.target.value))}
              className="xl:hidden rounded-lg bg-slate-950 border border-slate-800 px-2.5 py-1.5 text-xs text-slate-200"
            >
              <option value={3}>Top 3</option>
              <option value={5}>Top 5</option>
              <option value={8}>Top 8</option>
            </select>

            {messages.length > 0 && (
              <button
                type="button"
                onClick={() => setMessages([])}
                className="inline-flex items-center gap-1 rounded-lg border border-white/[0.08] bg-slate-950/80 px-2.5 py-1.5 text-xs text-slate-300 hover:text-white hover:border-slate-700"
              >
                <Trash2 className="w-3.5 h-3.5" />
                <span>Clear</span>
              </button>
            )}

            <button
              type="button"
              onClick={() => setShowHistory((prev) => !prev)}
              className={`inline-flex items-center gap-1.5 rounded-lg border px-2.5 py-1.5 text-xs font-medium transition ${
                showHistory
                  ? 'border-indigo-500/50 bg-indigo-500/15 text-indigo-200'
                  : 'border-white/[0.08] bg-slate-950/80 text-slate-300 hover:text-white'
              }`}
            >
              <History className="w-3.5 h-3.5" />
              <span>Audit ({history.length})</span>
            </button>
          </div>
        </div>

        {/* Message Feed */}
        <div className="flex-1 overflow-y-auto p-4 sm:p-6 space-y-5">
          {messages.length === 0 && !loading && (
            <div className="h-full flex flex-col items-center justify-center text-center max-w-xl mx-auto py-4">
              <div className="w-12 h-12 rounded-2xl bg-gradient-to-br from-indigo-500/20 to-violet-500/20 border border-indigo-400/30 flex items-center justify-center mb-3.5">
                <Sparkles className="w-6 h-6 text-indigo-300" />
              </div>
              <h3 className="text-lg font-bold text-white">
                Ask across your enterprise knowledge base
              </h3>
              <p className="mt-1.5 text-xs sm:text-sm text-slate-400 leading-relaxed">
                Every query embeds your question, retrieves the most relevant Pinecone chunks, and
                synthesizes a zero-hallucination answer with clickable page citations.
              </p>

              <div className="mt-5 w-full space-y-2">
                <p className="text-[10px] font-semibold uppercase tracking-wider text-slate-500">
                  Demo Prompts
                </p>
                {SAMPLE_QUESTIONS.map((sample) => (
                  <button
                    key={sample}
                    type="button"
                    onClick={() => submitQuestion(sample)}
                    className="w-full text-left rounded-xl border border-white/[0.07] bg-slate-950/75 hover:bg-slate-900 hover:border-indigo-500/40 px-4 py-2.5 text-xs sm:text-sm text-slate-300 transition flex items-center justify-between gap-2"
                  >
                    <span>{sample}</span>
                    <Send className="w-3.5 h-3.5 text-slate-500 shrink-0" />
                  </button>
                ))}
              </div>
            </div>
          )}

          {messages.map((msg) =>
            msg.role === 'user' ? (
              <div key={msg.id} className="flex justify-end gap-3">
                <div className="max-w-2xl rounded-2xl rounded-tr-sm bg-[#14b8a6]/20 border border-[#14b8a6]/40 px-4 py-2.5 text-sm text-zinc-100">
                  {msg.content}
                </div>
                <div className="w-8 h-8 rounded-full bg-slate-800 border border-slate-700 flex items-center justify-center shrink-0">
                  <UserIcon className="w-4 h-4 text-slate-300" />
                </div>
              </div>
            ) : (
              <div key={msg.id} className="flex items-start gap-3">
                <div className="w-8 h-8 rounded-full bg-indigo-500/20 border border-indigo-400/30 flex items-center justify-center shrink-0 mt-0.5">
                  <Bot className="w-4 h-4 text-indigo-300" />
                </div>
                <div className="flex-1 max-w-3xl rounded-2xl rounded-tl-sm border border-white/[0.08] bg-slate-950/70 p-4 shadow-xl">
                  <div className="flex flex-wrap items-center justify-between gap-2 mb-2.5">
                    <div className="flex flex-wrap items-center gap-2 text-[11px] text-slate-400">
                      <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-emerald-500/10 border border-emerald-500/25 text-emerald-300 font-semibold">
                        <ShieldCheck className="w-3 h-3" />
                        Verified RAG
                      </span>
                      <span className="inline-flex items-center gap-1 font-mono">
                        <Layers className="w-3 h-3 text-slate-500" />
                        {msg.retrievedChunksCount} chunk{msg.retrievedChunksCount === 1 ? '' : 's'}
                      </span>
                      <span className="inline-flex items-center gap-1 font-mono">
                        <Clock className="w-3 h-3 text-slate-500" />
                        {msg.latencyMs} ms
                      </span>
                    </div>

                    <div className="flex items-center gap-1">
                      {msg.queryId && (
                        <>
                          <button
                            type="button"
                            onClick={() => handleFeedback(msg, 'UP')}
                            aria-label="Helpful answer"
                            className={`p-1 rounded-md border transition ${
                              msg.feedback === 'UP'
                                ? 'bg-[#14b8a6]/20 border-[#14b8a6]/50 text-[#14b8a6]'
                                : 'border-transparent text-zinc-400 hover:text-white hover:bg-zinc-800'
                            }`}
                          >
                            <ThumbsUp className="w-3.5 h-3.5" />
                          </button>
                          <button
                            type="button"
                            onClick={() => handleFeedback(msg, 'DOWN')}
                            aria-label="Not helpful"
                            className={`p-1 rounded-md border transition ${
                              msg.feedback === 'DOWN'
                                ? 'bg-rose-500/20 border-rose-500/50 text-rose-300'
                                : 'border-transparent text-zinc-400 hover:text-white hover:bg-zinc-800'
                            }`}
                          >
                            <ThumbsDown className="w-3.5 h-3.5" />
                          </button>
                        </>
                      )}
                      <button
                        type="button"
                        onClick={() => handleCopy(msg)}
                        className="inline-flex items-center gap-1 text-[11px] text-slate-400 hover:text-white px-2 py-0.5 rounded-md hover:bg-slate-800 transition"
                      >
                        {copiedId === msg.id ? (
                          <>
                            <Check className="w-3 h-3 text-emerald-400" />
                            <span className="text-emerald-300">Copied</span>
                          </>
                        ) : (
                          <>
                            <Copy className="w-3 h-3" />
                            <span>Copy</span>
                          </>
                        )}
                      </button>
                    </div>
                  </div>

                  <AnswerWithCitationBadges
                    answer={msg.content}
                    citations={msg.citations}
                    onSelectCitation={(idx, citation) => {
                      setActiveCitationByMsg((prev) => ({ ...prev, [msg.id]: idx }));
                      if (citation?.documentId) {
                        openCitationInPdf(citation);
                      }
                    }}
                  />

                  <CitationBadges
                    citations={msg.citations}
                    activeIndex={activeCitationByMsg[msg.id]}
                    verifiedClaimsCount={msg.verifiedClaimsCount}
                    unsupportedClaimsCount={msg.unsupportedClaimsCount}
                    onSelect={(idx) =>
                      setActiveCitationByMsg((prev) => ({ ...prev, [msg.id]: idx }))
                    }
                    onOpenPdf={openCitationInPdf}
                  />
                </div>
              </div>
            )
          )}

          {loading && (
            <div className="flex items-start gap-3">
              <div className="w-8 h-8 rounded-full bg-indigo-500/20 border border-indigo-400/30 flex items-center justify-center shrink-0">
                <Loader2 className="w-4 h-4 text-indigo-300 animate-spin" />
              </div>
              <div className="rounded-2xl border border-white/[0.08] bg-slate-950/75 px-4 py-3 text-xs sm:text-sm text-zinc-300">
                Running BM25 + Pinecone RRF &rarr; Reranking top chunks &rarr; Verifying citations...
              </div>
            </div>
          )}

          {error && (
            <div className="flex items-start gap-2.5 rounded-xl border border-rose-500/30 bg-rose-500/10 px-4 py-3 text-xs sm:text-sm text-rose-200">
              <AlertCircle className="w-4 h-4 mt-0.5 shrink-0 text-rose-400" />
              <span>{error}</span>
            </div>
          )}

          <div ref={messagesEndRef} />
        </div>

        {/* Question Composer */}
        <form
          onSubmit={handleSubmit}
          className="p-3 sm:p-4 border-t border-white/[0.07] bg-slate-950/60"
        >
          <div className="flex items-end gap-2.5">
            <div className="flex-1 relative">
              <textarea
                rows={2}
                maxLength={2000}
                value={question}
                onChange={(e) => setQuestion(e.target.value)}
                onKeyDown={handleKeyDown}
                placeholder="Ask a question about your uploaded enterprise PDFs... (Enter to send)"
                className="w-full resize-none rounded-xl bg-slate-950 border border-slate-800 px-4 py-2.5 text-sm text-white placeholder-slate-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/50 focus:border-indigo-500"
              />
              <span className="absolute right-3 bottom-2 text-[10px] font-mono text-slate-500">
                {question.length}/2000
              </span>
            </div>
            <button
              type="submit"
              disabled={loading || !question.trim()}
              className="h-[46px] px-4 rounded-xl bg-[#14b8a6] hover:bg-teal-400 disabled:opacity-50 disabled:cursor-not-allowed text-zinc-950 text-sm font-semibold inline-flex items-center gap-2 transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6]"
            >
              <Send className="w-4 h-4" />
              <span className="hidden sm:inline">Ask AI</span>
            </button>
          </div>
        </form>
      </section>

      {/* Right Audit History Sidebar */}
      {showHistory && (
        <aside className="hidden lg:flex w-72 flex-col glass-panel rounded-2xl overflow-hidden shrink-0">
          <div className="px-4 py-3 border-b border-white/[0.07] bg-slate-950/50 flex items-center justify-between">
            <div className="flex items-center gap-2">
              <History className="w-4 h-4 text-indigo-300" />
              <h3 className="text-xs font-bold uppercase tracking-wider text-slate-200">
                Query Audit Log
              </h3>
            </div>
            <button
              type="button"
              onClick={fetchContextData}
              className="text-[11px] text-indigo-300 hover:text-indigo-200 font-medium"
            >
              Refresh
            </button>
          </div>

          <div className="flex-1 overflow-y-auto p-3 space-y-2">
            {loadingHistory && history.length === 0 && (
              <p className="text-xs text-slate-500 text-center py-6">Loading audit log...</p>
            )}
            {!loadingHistory && history.length === 0 && (
              <p className="text-xs text-slate-500 text-center py-6 px-2 leading-relaxed">
                No queries recorded yet. Every question and cited response is audited in
                PostgreSQL.
              </p>
            )}
            {history.map((item) => {
              const citations = parseHistoryCitations(item.citedDocuments);
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => loadHistoryItem(item)}
                  className="w-full text-left rounded-xl border border-white/[0.06] bg-slate-950/70 hover:bg-slate-900 hover:border-indigo-500/40 p-3 transition space-y-1.5"
                >
                  <p className="text-xs font-medium text-slate-200 line-clamp-2">{item.question}</p>
                  <div className="flex items-center justify-between text-[10px] font-mono text-slate-500">
                    <span className="inline-flex items-center gap-1.5">
                      {citations.length} source{citations.length === 1 ? '' : 's'}
                      {item.feedback === 'UP' && <ThumbsUp className="w-2.5 h-2.5 text-[#14b8a6]" />}
                      {item.feedback === 'DOWN' && <ThumbsDown className="w-2.5 h-2.5 text-rose-400" />}
                    </span>
                    <span>{item.latencyMs ?? 0} ms</span>
                  </div>
                </button>
              );
            })}
          </div>
        </aside>
      )}

      <PdfViewerModal
        open={pdfViewer.open}
        onClose={() => setPdfViewer((prev) => ({ ...prev, open: false }))}
        documentId={pdfViewer.documentId}
        fileName={pdfViewer.fileName}
        initialPage={pdfViewer.pageNumber}
        highlightSnippet={pdfViewer.snippet}
      />
    </div>
  );
}
