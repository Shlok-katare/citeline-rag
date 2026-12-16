import { useEffect } from 'react';
import {
  BookOpenCheck,
  Database,
  FileText,
  RefreshCw,
  ShieldCheck,
  X,
} from 'lucide-react';

const PIPELINE_SPECS = [
  {
    icon: ShieldCheck,
    title: 'JWT & RBAC Auth',
    detail: 'Short-lived JWTs with retrieval-time role enforcement.',
  },
  {
    icon: FileText,
    title: 'Section-Aware Chunking',
    detail: 'PDF parsing with 10-15% overlap and page/section metadata.',
  },
  {
    icon: Database,
    title: 'Hybrid BM25 + Pinecone',
    detail: 'Lexical BM25 + 1536d vectors fused with RRF and reranked.',
  },
  {
    icon: BookOpenCheck,
    title: 'Verified Citations',
    detail: 'Claim-level grounding verification against retrieved passages.',
  },
];

const TECH_STACK = ['Spring Boot 3.4', 'Spring AI', 'Pinecone', 'PostgreSQL', 'React'];

function statusDotClass(status, checking) {
  if (checking) return 'bg-zinc-400 animate-pulse';
  if (status === 'UP') return 'bg-emerald-500';
  if (status === 'DEGRADED') return 'bg-amber-400';
  return 'bg-red-500';
}

function statusLabel(status, checking) {
  if (checking) return 'Checking system health...';
  if (status === 'UP') return 'System Operational';
  if (status === 'DEGRADED') return 'System Degraded';
  return 'System Unavailable';
}

export default function SystemHealthModal({ open, onClose, health, onRefresh }) {
  useEffect(() => {
    if (!open) return;
    const handleKeyDown = (event) => {
      if (event.key === 'Escape') {
        onClose();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [open, onClose]);

  if (!open) return null;

  const overallStatus = health?.status || 'DOWN';
  const isChecking = Boolean(health?.checking);
  const checks = health?.info?.checks || {};

  return (
    <div
      className="fixed inset-0 z-50 bg-black/75 backdrop-blur-sm flex items-center justify-center p-4"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label="System Architecture and Health"
    >
      <div
        className="w-full max-w-2xl bg-[#121215] border border-zinc-800 rounded-2xl shadow-2xl overflow-hidden"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="px-5 py-4 border-b border-zinc-800/80 flex items-center justify-between">
          <div>
            <h2 className="text-sm font-semibold text-zinc-100">
              System Architecture &amp; Health
            </h2>
            <p className="text-xs text-zinc-300 mt-0.5">
              Live database, vector index, and LLM reachability telemetry
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close modal"
            className="p-1.5 rounded-lg text-zinc-300 hover:text-zinc-100 hover:bg-zinc-800/80 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] transition"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="p-5 space-y-5 max-h-[80vh] overflow-y-auto">
          {/* Live Health Status */}
          <div className="rounded-xl bg-[#18181B] border border-zinc-800 p-4 space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <span className={`w-2 h-2 rounded-full ${statusDotClass(overallStatus, isChecking)}`} />
                <span className="text-xs font-medium text-zinc-100">
                  {statusLabel(overallStatus, isChecking)}
                </span>
                <span className="text-[11px] font-mono text-zinc-400">/api/health</span>
              </div>

              <button
                type="button"
                onClick={onRefresh}
                disabled={isChecking}
                className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg border border-zinc-700 bg-zinc-900 hover:bg-zinc-800 text-xs text-zinc-200 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] transition disabled:opacity-60"
              >
                <RefreshCw className={`w-3 h-3 ${isChecking ? 'animate-spin' : ''}`} />
                <span>Refresh</span>
              </button>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5 text-xs">
              <SubsystemCard
                label="Database"
                status={checks.database?.status || (overallStatus === 'DOWN' ? 'DOWN' : 'UP')}
                detail={health?.info?.database || 'PostgreSQL unreachable'}
              />
              <SubsystemCard
                label="Vector Store"
                status={checks.vectorStore?.status || 'DOWN'}
                detail={health?.info?.vectorStore || 'Pinecone unreachable'}
              />
              <SubsystemCard
                label="LLM Endpoint"
                status={checks.llm?.status || 'DOWN'}
                detail={health?.info?.llm || 'LLM endpoint unreachable'}
              />
            </div>
          </div>

          {/* 4 Pipeline Specs */}
          <div className="space-y-2.5">
            <div className="text-[11px] font-medium uppercase tracking-wider text-zinc-400">
              Pipeline Architecture
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
              {PIPELINE_SPECS.map((spec, index) => {
                const Icon = spec.icon;
                return (
                  <div
                    key={spec.title}
                    className="rounded-xl bg-[#18181B] border border-zinc-800 p-3 flex items-start gap-2.5"
                  >
                    <div className="w-7 h-7 rounded-lg bg-zinc-900 border border-zinc-800 flex items-center justify-center shrink-0 mt-0.5">
                      <Icon className="w-3.5 h-3.5 text-[#14b8a6]" />
                    </div>
                    <div className="min-w-0">
                      <div className="text-xs font-medium text-zinc-100 flex items-center gap-1.5">
                        <span className="font-mono text-[10px] text-zinc-400">0{index + 1}</span>
                        <span>{spec.title}</span>
                      </div>
                      <p className="text-[11px] text-zinc-300 mt-0.5 leading-relaxed">
                        {spec.detail}
                      </p>
                    </div>
                  </div>
                );
              })}
            </div>
          </div>

          {/* Tech Stack Tags */}
          <div className="pt-3 border-t border-zinc-800/80 flex flex-wrap items-center justify-between gap-2">
            <span className="text-[11px] text-zinc-400">Core Stack</span>
            <div className="flex flex-wrap gap-1.5">
              {TECH_STACK.map((tech) => (
                <span
                  key={tech}
                  className="px-2 py-0.5 rounded-md bg-[#18181B] border border-zinc-800 text-[11px] font-mono text-zinc-300"
                >
                  {tech}
                </span>
              ))}
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}

function SubsystemCard({ label, status, detail }) {
  const isUp = status === 'UP';
  return (
    <div className="rounded-lg bg-[#0C0C0E] border border-zinc-800/80 px-3 py-2">
      <div className="flex items-center justify-between gap-1">
        <span className="text-[10px] uppercase tracking-wider text-zinc-400">{label}</span>
        <span
          className={`w-1.5 h-1.5 rounded-full ${isUp ? 'bg-emerald-500' : 'bg-red-500'}`}
        />
      </div>
      <div className="mt-1 font-mono text-[11px] text-zinc-200 truncate" title={detail}>
        {detail}
      </div>
    </div>
  );
}
