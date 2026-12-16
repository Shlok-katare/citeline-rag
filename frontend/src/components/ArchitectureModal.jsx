import {
  ArrowRight,
  Cpu,
  Database,
  FileText,
  Lock,
  Search,
  ShieldCheck,
  Sparkles,
  X,
} from 'lucide-react';

export default function ArchitectureModal({ open, onClose, health }) {
  if (!open) return null;

  return (
    <div
      className="fixed inset-0 z-50 bg-black/75 backdrop-blur-sm flex items-center justify-center p-4"
      onClick={onClose}
    >
      <div
        className="w-full max-w-4xl glass-panel rounded-2xl shadow-2xl overflow-hidden"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="px-6 py-4 border-b border-white/[0.08] flex items-center justify-between bg-slate-950/60">
          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 rounded-lg bg-indigo-500/15 border border-indigo-400/30 flex items-center justify-center">
              <Sparkles className="w-4 h-4 text-indigo-300" />
            </div>
            <div>
              <h2 className="text-sm font-bold text-white">
                System Architecture &amp; Live Stack Telemetry
              </h2>
              <p className="text-xs text-slate-400">
                Enterprise Knowledge Retrieval System using RAG Architecture
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={onClose}
            className="p-1.5 rounded-lg text-slate-400 hover:text-white hover:bg-slate-800 transition"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="p-6 space-y-5 max-h-[80vh] overflow-y-auto">
          {/* Ingestion Flow */}
          <div className="space-y-2.5">
            <div className="text-[11px] font-semibold uppercase tracking-wider text-emerald-300 flex items-center gap-1.5">
              <ShieldCheck className="w-3.5 h-3.5" />
              1. Admin Ingestion Pipeline (ROLE_ADMIN)
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-4 gap-2.5 items-center">
              <PipelineNode
                icon={FileText}
                title="PDF Upload"
                subtitle="Multipart <= 50MB"
                accent="border-emerald-500/30 bg-emerald-500/5"
              />
              <PipelineNode
                icon={Cpu}
                title="Apache Tika"
                subtitle="Text + Page Metadata"
                accent="border-sky-500/30 bg-sky-500/5"
              />
              <PipelineNode
                icon={Sparkles}
                title="TokenTextSplitter"
                subtitle="~500 tokens + overlap"
                accent="border-indigo-500/30 bg-indigo-500/5"
              />
              <PipelineNode
                icon={Database}
                title="Pinecone Upsert"
                subtitle="1536d Vector + PostgreSQL"
                accent="border-violet-500/30 bg-violet-500/5"
              />
            </div>
          </div>

          {/* Query Flow */}
          <div className="space-y-2.5">
            <div className="text-[11px] font-semibold uppercase tracking-wider text-indigo-300 flex items-center gap-1.5">
              <Search className="w-3.5 h-3.5" />
              2. Grounded RAG Query Pipeline (ROLE_USER / ROLE_ADMIN)
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-4 gap-2.5 items-center">
              <PipelineNode
                icon={Lock}
                title="JWT RBAC Guard"
                subtitle="Stateless HS256 Filter"
                accent="border-slate-700 bg-slate-900/70"
              />
              <PipelineNode
                icon={Database}
                title="Cosine Search"
                subtitle="Top-K Chunks (Pinecone)"
                accent="border-indigo-500/30 bg-indigo-500/5"
              />
              <PipelineNode
                icon={Cpu}
                title="Spring AI ChatClient"
                subtitle="Context-Only Prompt"
                accent="border-amber-500/30 bg-amber-500/5"
              />
              <PipelineNode
                icon={Sparkles}
                title="Cited Response"
                subtitle="Source Badges + Audit DB"
                accent="border-emerald-500/30 bg-emerald-500/5"
              />
            </div>
          </div>

          {/* Live Runtime Telemetry */}
          <div className="rounded-xl border border-white/[0.08] bg-slate-950/70 p-4">
            <div className="text-xs font-semibold text-slate-200 mb-3">
              Active Runtime Configuration
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3 text-xs">
              <TelemetryBox label="Relational DB" value={health?.database || 'PostgreSQL 17'} />
              <TelemetryBox
                label="Vector Store"
                value={health?.vectorStore || 'Pinecone (enterprise-rag)'}
              />
              <TelemetryBox
                label="Chat LLM"
                value={health?.chatModel || 'gemini-3.5-flash-lite'}
              />
              <TelemetryBox
                label="Embedding Model"
                value={health?.embeddingModel || 'gemini-embedding-001 (1536d)'}
              />
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}

function PipelineNode({ icon: Icon, title, subtitle, accent }) {
  return (
    <div className={`rounded-xl border p-3 ${accent} flex items-center gap-2.5`}>
      <div className="w-8 h-8 rounded-lg bg-slate-950/80 border border-white/10 flex items-center justify-center shrink-0">
        <Icon className="w-4 h-4 text-slate-200" />
      </div>
      <div className="min-w-0 flex-1">
        <div className="text-xs font-semibold text-white truncate">{title}</div>
        <div className="text-[11px] text-slate-400 truncate">{subtitle}</div>
      </div>
      <ArrowRight className="w-3.5 h-3.5 text-slate-600 hidden sm:block shrink-0" />
    </div>
  );
}

function TelemetryBox({ label, value }) {
  return (
    <div className="rounded-lg bg-slate-900/90 border border-slate-800 px-3 py-2">
      <div className="text-[10px] uppercase tracking-wider text-slate-500">{label}</div>
      <div className="mt-0.5 font-mono text-[11px] text-slate-200 truncate" title={value}>
        {value}
      </div>
    </div>
  );
}
