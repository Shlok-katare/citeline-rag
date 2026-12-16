import { useState } from 'react';
import {
  ChevronDown,
  ChevronUp,
  ExternalLink,
  FileText,
  ShieldAlert,
  ShieldCheck,
  Sparkles,
} from 'lucide-react';

/**
 * Renders LLM answer text with interactive inline [doc_name, p. X] (and legacy [Source N]) citation pills.
 */
export function AnswerWithCitationBadges({ answer, citations = [], onSelectCitation }) {
  if (!answer) return null;

  const parts = answer.split(/(\[[^[\]]+?,\s*p\.\s*\d+\]|\[Source\s+\d+(?:\s*\|[^\]]*)?\])/gi);

  const findCitationIndex = (docName, pageNum) => {
    const cleanName = docName.trim().toLowerCase();
    const targetPage = Number.parseInt(pageNum, 10);
    const exact = citations.findIndex(
      (c) =>
        (c.fileName || '').toLowerCase() === cleanName &&
        Number(c.pageNumber ?? 1) === targetPage
    );
    if (exact >= 0) return exact;
    return citations.findIndex(
      (c) =>
        (c.fileName || '').toLowerCase().includes(cleanName) &&
        Number(c.pageNumber ?? 1) === targetPage
    );
  };

  return (
    <div className="text-sm leading-relaxed text-zinc-100 whitespace-pre-wrap break-words">
      {parts.map((part, index) => {
        const docPageMatch = part.match(/^\[([^[\]]+?),\s*p\.\s*(\d+)\]$/i);
        if (docPageMatch) {
          const [, docName, pageNum] = docPageMatch;
          const idx = findCitationIndex(docName, pageNum);
          const citation = idx >= 0 ? citations[idx] : null;
          return (
            <button
              key={index}
              type="button"
              onClick={() => onSelectCitation?.(idx >= 0 ? idx : 0, citation)}
              title={
                citation
                  ? `${citation.fileName} · Page ${citation.pageNumber}${
                      citation.sectionTitle ? ` · ${citation.sectionTitle}` : ''
                    }`
                  : `${docName.trim()}, p. ${pageNum}`
              }
              className="inline-flex items-center gap-1 mx-0.5 px-2 py-0.5 rounded-md bg-[#14b8a6]/15 hover:bg-[#14b8a6]/25 border border-[#14b8a6]/40 text-teal-200 text-[11px] font-medium align-baseline transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6]"
            >
              <FileText className="w-3 h-3 text-[#14b8a6]" />
              <span>
                {docName.trim()} &middot; p.{pageNum}
              </span>
            </button>
          );
        }

        const legacyMatch = part.match(/^\[Source\s+(\d+)(?:\s*\|[^\]]*)?\]$/i);
        if (legacyMatch) {
          const sourceNum = Number.parseInt(legacyMatch[1], 10);
          const citation = citations[sourceNum - 1];
          return (
            <button
              key={index}
              type="button"
              onClick={() => onSelectCitation?.(sourceNum - 1, citation)}
              title={
                citation
                  ? `${citation.fileName} (Page ${citation.pageNumber})`
                  : `Source ${sourceNum}`
              }
              className="inline-flex items-center gap-1 mx-0.5 px-2 py-0.5 rounded-md bg-[#14b8a6]/15 hover:bg-[#14b8a6]/25 border border-[#14b8a6]/40 text-teal-200 text-[11px] font-medium align-baseline transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6]"
            >
              <FileText className="w-3 h-3 text-[#14b8a6]" />
              <span>
                Source {sourceNum}
                {citation ? ` · p.${citation.pageNumber ?? 1}` : ''}
              </span>
            </button>
          );
        }

        return <span key={index}>{part}</span>;
      })}
    </div>
  );
}

function scoreBadgeStyle(score) {
  if (typeof score !== 'number') return 'bg-zinc-900 text-zinc-300 border-zinc-700';
  if (score >= 0.75) return 'bg-[#14b8a6]/15 text-teal-200 border-[#14b8a6]/35';
  if (score >= 0.5) return 'bg-sky-500/15 text-sky-300 border-sky-500/30';
  return 'bg-amber-500/15 text-amber-300 border-amber-500/30';
}

/**
 * Displays clickable citation chips, claim verification counts, and an evidence inspector below a RAG answer.
 */
export function CitationBadges({
  citations = [],
  activeIndex,
  onSelect,
  onOpenPdf,
  verifiedClaimsCount,
  unsupportedClaimsCount,
}) {
  const [expanded, setExpanded] = useState(false);

  if (!citations || citations.length === 0) {
    return null;
  }

  const selectedIndex =
    typeof activeIndex === 'number' && activeIndex >= 0 && activeIndex < citations.length
      ? activeIndex
      : 0;
  const activeCitation = citations[selectedIndex];

  const handleBadgeClick = (index) => {
    onSelect?.(index, citations[index]);
    setExpanded((prev) => (selectedIndex === index ? !prev : true));
  };

  const scorePct =
    typeof activeCitation?.score === 'number'
      ? Math.min(100, Math.max(0, Math.round(activeCitation.score * 100)))
      : null;

  return (
    <div className="mt-3.5 pt-3 border-t border-zinc-800/80 space-y-2.5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-2">
          <span className="text-[11px] font-semibold uppercase tracking-wider text-zinc-300 flex items-center gap-1.5">
            <ShieldCheck className="w-3.5 h-3.5 text-[#14b8a6]" />
            Sources ({citations.length})
          </span>
          {typeof verifiedClaimsCount === 'number' && (
            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-emerald-500/10 border border-emerald-500/30 text-emerald-300 text-[10px] font-mono">
              {verifiedClaimsCount} verified claim{verifiedClaimsCount === 1 ? '' : 's'}
            </span>
          )}
          {typeof unsupportedClaimsCount === 'number' && unsupportedClaimsCount > 0 && (
            <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-amber-500/10 border border-amber-500/30 text-amber-300 text-[10px] font-mono">
              <ShieldAlert className="w-3 h-3" />
              {unsupportedClaimsCount} unsupported dropped
            </span>
          )}
        </div>
        <button
          type="button"
          onClick={() => setExpanded((prev) => !prev)}
          className="text-xs text-[#14b8a6] hover:text-teal-300 inline-flex items-center gap-1 font-medium focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] rounded px-1"
        >
          {expanded ? (
            <>
              Hide evidence <ChevronUp className="w-3.5 h-3.5" />
            </>
          ) : (
            <>
              Inspect evidence <ChevronDown className="w-3.5 h-3.5" />
            </>
          )}
        </button>
      </div>

      <div className="flex flex-wrap gap-2">
        {citations.map((citation, index) => {
          const isSelected = expanded && selectedIndex === index;
          const pct =
            typeof citation.score === 'number' ? `${Math.round(citation.score * 100)}%` : null;

          return (
            <button
              key={`${citation.documentId || 'doc'}-${citation.chunkIndex ?? index}-${index}`}
              type="button"
              onClick={() => handleBadgeClick(index)}
              className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg border text-xs transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] ${
                isSelected
                  ? 'bg-[#14b8a6]/20 border-[#14b8a6] text-white shadow-sm'
                  : 'bg-[#18181B] border-zinc-800 text-zinc-200 hover:border-[#14b8a6]/60 hover:text-white'
              }`}
            >
              <span className="font-mono font-semibold text-[#14b8a6]">[{index + 1}]</span>
              <FileText className="w-3.5 h-3.5 text-zinc-400" />
              <span className="font-medium max-w-[170px] truncate">{citation.fileName}</span>
              <span className="text-zinc-400 font-mono text-[11px]">
                p.{citation.pageNumber ?? 1}
              </span>
              {pct && (
                <span
                  className={`px-1.5 py-0.5 rounded border text-[10px] font-mono font-semibold ${scoreBadgeStyle(
                    citation.score
                  )}`}
                >
                  {pct}
                </span>
              )}
            </button>
          );
        })}
      </div>

      {expanded && activeCitation && (
        <div className="rounded-xl border border-[#14b8a6]/35 bg-[#0C0C0E] p-3.5 text-xs space-y-2.5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="font-semibold text-zinc-100 flex items-center gap-1.5">
              <Sparkles className="w-3.5 h-3.5 text-[#14b8a6]" />
              <span>
                {activeCitation.fileName}
                {activeCitation.sectionTitle ? ` · ${activeCitation.sectionTitle}` : ''}
              </span>
            </div>
            <div className="flex items-center gap-1.5 text-[11px] font-mono">
              <span className="px-2 py-0.5 rounded bg-zinc-900 border border-zinc-800 text-zinc-200">
                Page {activeCitation.pageNumber ?? 1}
              </span>
              <span className="px-2 py-0.5 rounded bg-zinc-900 border border-zinc-800 text-zinc-200">
                Chunk #{activeCitation.chunkIndex ?? 0}
              </span>
              {scorePct !== null && (
                <span
                  className={`px-2 py-0.5 rounded border font-semibold ${scoreBadgeStyle(
                    activeCitation.score
                  )}`}
                >
                  Rerank {(activeCitation.score * 100).toFixed(1)}%
                </span>
              )}
            </div>
          </div>

          {scorePct !== null && (
            <div className="w-full h-1.5 rounded-full bg-zinc-900 overflow-hidden">
              <div
                className="h-full bg-[#14b8a6] rounded-full"
                style={{ width: `${scorePct}%` }}
              />
            </div>
          )}

          <p className="text-zinc-200 leading-relaxed border-l-2 border-[#14b8a6] pl-3 italic">
            &ldquo;{activeCitation.snippet || 'No preview excerpt available.'}&rdquo;
          </p>

          {activeCitation.documentId && (
            <div className="flex flex-wrap items-center justify-between gap-2 pt-1">
              <div className="text-[10px] font-mono text-zinc-400">
                docId: {activeCitation.documentId}
              </div>
              {onOpenPdf && (
                <button
                  type="button"
                  onClick={() => onOpenPdf(activeCitation)}
                  className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-[#14b8a6] hover:bg-teal-400 text-zinc-950 text-[11px] font-semibold transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6]"
                >
                  <ExternalLink className="w-3 h-3" />
                  Open PDF at Page {activeCitation.pageNumber ?? 1}
                </button>
              )}
            </div>
          )}
        </div>
      )}
    </div>
  );
}
