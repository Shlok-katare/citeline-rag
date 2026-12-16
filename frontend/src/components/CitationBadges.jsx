import { useState } from 'react';
import { ChevronDown, ChevronUp, FileText, ShieldCheck, Sparkles } from 'lucide-react';

/**
 * Renders LLM answer text with interactive inline [Source N] or [Source N | ...] citation pills.
 */
export function AnswerWithCitationBadges({ answer, citations = [], onSelectCitation }) {
  if (!answer) return null;

  const parts = answer.split(/(\[Source\s+\d+(?:\s*\|[^\]]*)?\])/gi);

  return (
    <div className="text-sm leading-relaxed text-slate-100 whitespace-pre-wrap break-words">
      {parts.map((part, index) => {
        const match = part.match(/^\[Source\s+(\d+)(?:\s*\|[^\]]*)?\]$/i);
        if (!match) {
          return <span key={index}>{part}</span>;
        }
        const sourceNum = Number.parseInt(match[1], 10);
        const citation = citations[sourceNum - 1];
        return (
          <button
            key={index}
            type="button"
            onClick={() => onSelectCitation?.(sourceNum - 1)}
            title={
              citation
                ? `${citation.fileName} (Page ${citation.pageNumber})`
                : `Source ${sourceNum}`
            }
            className="inline-flex items-center gap-1 mx-0.5 px-2 py-0.5 rounded-md bg-indigo-500/20 hover:bg-indigo-500/35 border border-indigo-400/40 text-indigo-200 text-[11px] font-semibold align-baseline transition"
          >
            <FileText className="w-3 h-3 text-indigo-300" />
            <span>
              Source {sourceNum}
              {citation ? ` · p.${citation.pageNumber ?? 1}` : ''}
            </span>
          </button>
        );
      })}
    </div>
  );
}

function scoreBadgeStyle(score) {
  if (typeof score !== 'number') return 'bg-slate-800 text-slate-300 border-slate-700';
  if (score >= 0.8) return 'bg-emerald-500/15 text-emerald-300 border-emerald-500/30';
  if (score >= 0.6) return 'bg-sky-500/15 text-sky-300 border-sky-500/30';
  return 'bg-amber-500/15 text-amber-300 border-amber-500/30';
}

/**
 * Displays clickable citation chips and an expandable evidence inspector below a RAG answer.
 */
export function CitationBadges({ citations = [], activeIndex, onSelect }) {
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
    onSelect?.(index);
    setExpanded((prev) => (selectedIndex === index ? !prev : true));
  };

  const scorePct =
    typeof activeCitation?.score === 'number'
      ? Math.min(100, Math.max(0, Math.round(activeCitation.score * 100)))
      : null;

  return (
    <div className="mt-3.5 pt-3 border-t border-white/[0.07] space-y-2.5">
      <div className="flex items-center justify-between gap-2">
        <span className="text-[11px] font-semibold uppercase tracking-wider text-slate-400 flex items-center gap-1.5">
          <ShieldCheck className="w-3.5 h-3.5 text-emerald-400" />
          Source Citations ({citations.length})
        </span>
        <button
          type="button"
          onClick={() => setExpanded((prev) => !prev)}
          className="text-xs text-indigo-300 hover:text-indigo-200 inline-flex items-center gap-1 font-medium"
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
              className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg border text-xs transition ${
                isSelected
                  ? 'bg-indigo-600/25 border-indigo-400 text-white shadow-sm'
                  : 'bg-slate-950/80 border-slate-800 text-slate-300 hover:border-indigo-500/50 hover:text-white'
              }`}
            >
              <span className="font-mono font-semibold text-indigo-300">[{index + 1}]</span>
              <FileText className="w-3.5 h-3.5 text-slate-400" />
              <span className="font-medium max-w-[170px] truncate">{citation.fileName}</span>
              <span className="text-slate-500 font-mono text-[11px]">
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
        <div className="rounded-xl border border-indigo-500/30 bg-slate-950/95 p-3.5 text-xs space-y-2.5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="font-semibold text-slate-100 flex items-center gap-1.5">
              <Sparkles className="w-3.5 h-3.5 text-indigo-400" />
              <span>
                Source {selectedIndex + 1}: {activeCitation.fileName}
              </span>
            </div>
            <div className="flex items-center gap-1.5 text-[11px] font-mono">
              <span className="px-2 py-0.5 rounded bg-slate-900 border border-slate-800 text-slate-300">
                Page {activeCitation.pageNumber ?? 1}
              </span>
              <span className="px-2 py-0.5 rounded bg-slate-900 border border-slate-800 text-slate-300">
                Chunk #{activeCitation.chunkIndex ?? 0}
              </span>
              {scorePct !== null && (
                <span
                  className={`px-2 py-0.5 rounded border font-semibold ${scoreBadgeStyle(
                    activeCitation.score
                  )}`}
                >
                  Cosine {(activeCitation.score * 100).toFixed(1)}%
                </span>
              )}
            </div>
          </div>

          {scorePct !== null && (
            <div className="w-full h-1.5 rounded-full bg-slate-900 overflow-hidden">
              <div
                className="h-full bg-gradient-to-r from-indigo-500 to-emerald-400 rounded-full"
                style={{ width: `${scorePct}%` }}
              />
            </div>
          )}

          <p className="text-slate-300 leading-relaxed border-l-2 border-indigo-500/70 pl-3 italic">
            &ldquo;{activeCitation.snippet || 'No preview excerpt available.'}&rdquo;
          </p>

          {activeCitation.documentId && (
            <div className="text-[10px] font-mono text-slate-500">
              docId: {activeCitation.documentId}
            </div>
          )}
        </div>
      )}
    </div>
  );
}
