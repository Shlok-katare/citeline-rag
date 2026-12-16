import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertCircle,
  CheckCircle2,
  Clock,
  Cpu,
  Database,
  FileText,
  Loader2,
  RefreshCw,
  Search,
  Sparkles,
  Trash2,
  UploadCloud,
  XCircle,
} from 'lucide-react';
import { documentsApi } from '../api/client';

const MAX_FILE_SIZE_BYTES = 50 * 1024 * 1024;

function formatBytes(bytes) {
  if (!bytes || bytes <= 0) return '0 B';
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

function formatDate(isoString) {
  if (!isoString) return '—';
  return new Date(isoString).toLocaleString();
}

export default function AdminDocumentsPanel() {
  const [documents, setDocuments] = useState([]);
  const [loading, setLoading] = useState(true);
  const [uploading, setUploading] = useState(false);
  const [uploadProgress, setUploadProgress] = useState(0);
  const [dragActive, setDragActive] = useState(false);
  const [searchTerm, setSearchTerm] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [confirmDeleteId, setConfirmDeleteId] = useState(null);
  const [deletingId, setDeletingId] = useState(null);
  const [error, setError] = useState('');
  const [successMsg, setSuccessMsg] = useState('');
  const fileInputRef = useRef(null);

  const loadDocuments = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const list = await documentsApi.list();
      setDocuments(Array.isArray(list) ? list : []);
    } catch (err) {
      setError(err.message || 'Failed to load documents');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadDocuments();
  }, [loadDocuments]);

  const stats = useMemo(() => {
    const indexed = documents.filter((d) => d.status === 'INDEXED');
    const totalChunks = indexed.reduce((sum, d) => sum + (d.chunkCount || 0), 0);
    const totalBytes = indexed.reduce((sum, d) => sum + (d.fileSizeBytes || 0), 0);
    return {
      total: documents.length,
      indexed: indexed.length,
      totalChunks,
      totalStorage: formatBytes(totalBytes),
    };
  }, [documents]);

  const filteredDocuments = useMemo(() => {
    return documents.filter((doc) => {
      const matchesSearch = doc.fileName
        ?.toLowerCase()
        .includes(searchTerm.trim().toLowerCase());
      const matchesStatus = statusFilter === 'ALL' || doc.status === statusFilter;
      return matchesSearch && matchesStatus;
    });
  }, [documents, searchTerm, statusFilter]);

  const pipelineStage = useMemo(() => {
    if (!uploading) return 0;
    if (uploadProgress < 100) return 1;
    return 3;
  }, [uploading, uploadProgress]);

  const handleFileUpload = async (file) => {
    if (!file || uploading) return;
    setError('');
    setSuccessMsg('');

    const isPdf =
      file.type === 'application/pdf' || file.name.toLowerCase().endsWith('.pdf');
    if (!isPdf) {
      setError('Only PDF (.pdf) documents are supported.');
      return;
    }
    if (file.size > MAX_FILE_SIZE_BYTES) {
      setError('Selected PDF exceeds the 50 MB upload limit.');
      return;
    }

    setUploading(true);
    setUploadProgress(0);

    try {
      const created = await documentsApi.upload(file, setUploadProgress);
      setSuccessMsg(
        `Indexed "${created.fileName}" (${created.pageCount ?? 1} pages, ${
          created.chunkCount ?? 0
        } semantic chunks in Pinecone).`
      );
      await loadDocuments();
    } catch (err) {
      setError(err.message || 'Failed to upload and index PDF');
      await loadDocuments().catch(() => {});
    } finally {
      setUploading(false);
      setUploadProgress(0);
      if (fileInputRef.current) {
        fileInputRef.current.value = '';
      }
    }
  };

  const handleDrop = (event) => {
    event.preventDefault();
    event.stopPropagation();
    setDragActive(false);
    const droppedFile = event.dataTransfer?.files?.[0];
    if (droppedFile) {
      handleFileUpload(droppedFile);
    }
  };

  const handleDelete = async (id) => {
    setDeletingId(id);
    setError('');
    setSuccessMsg('');
    try {
      await documentsApi.remove(id);
      setConfirmDeleteId(null);
      setSuccessMsg('Document and its Pinecone vectors were deleted.');
      await loadDocuments();
    } catch (err) {
      setError(err.message || 'Failed to delete document');
    } finally {
      setDeletingId(null);
    }
  };

  return (
    <div className="max-w-[1440px] mx-auto px-4 sm:px-6 py-5 space-y-5">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-lg sm:text-xl font-bold text-white">
            Document Ingestion &amp; Vector Vault
          </h1>
          <p className="text-xs sm:text-sm text-slate-400 mt-0.5">
            Admin-only PDF upload &rarr; Apache Tika parsing &rarr; 500-token chunking &rarr;
            Pinecone indexing.
          </p>
        </div>
        <button
          type="button"
          onClick={loadDocuments}
          disabled={loading}
          className="inline-flex items-center gap-2 rounded-xl border border-white/[0.08] bg-slate-900/80 px-3.5 py-2 text-xs font-semibold text-slate-200 hover:bg-slate-800 transition"
        >
          <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin' : ''}`} />
          Refresh Vault
        </button>
      </div>

      {/* KPI Bento Strip */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3.5">
        <StatCard label="Total PDFs" value={stats.total} accent="text-white" />
        <StatCard label="Indexed & Live" value={stats.indexed} accent="text-emerald-400" />
        <StatCard label="Vector Chunks" value={stats.totalChunks} accent="text-indigo-400" />
        <StatCard label="Indexed Size" value={stats.totalStorage} accent="text-sky-400" />
      </div>

      {/* Pipeline + Upload Zone */}
      <div className="glass-panel rounded-2xl p-5 space-y-4">
        <div className="grid grid-cols-2 lg:grid-cols-4 gap-2.5">
          <PipelineStep
            step="01"
            icon={UploadCloud}
            label="PDF Upload"
            active={pipelineStage === 1}
            done={pipelineStage > 1}
          />
          <PipelineStep
            step="02"
            icon={FileText}
            label="Apache Tika Extract"
            active={pipelineStage === 3}
            done={false}
          />
          <PipelineStep
            step="03"
            icon={Cpu}
            label="Token Split + Embed"
            active={pipelineStage === 3}
            done={false}
          />
          <PipelineStep
            step="04"
            icon={Database}
            label="Pinecone Vector Upsert"
            active={pipelineStage === 3}
            done={false}
          />
        </div>

        <div
          onDragOver={(e) => {
            e.preventDefault();
            setDragActive(true);
          }}
          onDragLeave={() => setDragActive(false)}
          onDrop={handleDrop}
          onClick={() => !uploading && fileInputRef.current?.click()}
          role="button"
          tabIndex={0}
          onKeyDown={(e) => {
            if ((e.key === 'Enter' || e.key === ' ') && !uploading) {
              fileInputRef.current?.click();
            }
          }}
          className={`rounded-xl border-2 border-dashed p-6 text-center transition cursor-pointer ${
            dragActive
              ? 'border-indigo-400 bg-indigo-500/10'
              : 'border-slate-800 bg-slate-950/60 hover:border-indigo-500/50 hover:bg-slate-900/70'
          } ${uploading ? 'pointer-events-none opacity-85' : ''}`}
        >
          <input
            ref={fileInputRef}
            type="file"
            accept=".pdf,application/pdf"
            className="hidden"
            onChange={(e) => handleFileUpload(e.target.files?.[0])}
          />

          {uploading ? (
            <div className="max-w-md mx-auto space-y-2.5">
              <Loader2 className="w-8 h-8 text-indigo-400 animate-spin mx-auto" />
              <p className="text-xs sm:text-sm font-semibold text-white">
                {uploadProgress < 100
                  ? `Uploading PDF (${uploadProgress}%)...`
                  : 'Running Apache Tika extraction, chunking, and Pinecone upsert...'}
              </p>
              <div className="w-full h-2 rounded-full bg-slate-800 overflow-hidden">
                <div
                  className="h-full bg-gradient-to-r from-indigo-500 to-emerald-400 transition-all duration-200"
                  style={{ width: `${Math.max(10, uploadProgress)}%` }}
                />
              </div>
            </div>
          ) : (
            <div className="space-y-1.5">
              <div className="w-10 h-10 rounded-xl bg-indigo-500/15 border border-indigo-400/25 flex items-center justify-center mx-auto">
                <Sparkles className="w-5 h-5 text-indigo-300" />
              </div>
              <p className="text-sm font-semibold text-white">
                Drop a private enterprise PDF here, or click to upload
              </p>
              <p className="text-xs text-slate-400">
                Max size <span className="font-mono">50 MB</span> &bull; Protected by{' '}
                <span className="font-mono text-emerald-300">ROLE_ADMIN</span>
              </p>
            </div>
          )}
        </div>
      </div>

      {/* Feedback Alerts */}
      {error && (
        <div className="flex items-start gap-2.5 rounded-xl border border-rose-500/30 bg-rose-500/10 px-4 py-3 text-xs sm:text-sm text-rose-200">
          <AlertCircle className="w-4 h-4 mt-0.5 shrink-0 text-rose-400" />
          <span>{error}</span>
        </div>
      )}

      {successMsg && (
        <div className="flex items-start gap-2.5 rounded-xl border border-emerald-500/30 bg-emerald-500/10 px-4 py-3 text-xs sm:text-sm text-emerald-200">
          <CheckCircle2 className="w-4 h-4 mt-0.5 shrink-0 text-emerald-400" />
          <span>{successMsg}</span>
        </div>
      )}

      {/* Documents Table */}
      <div className="glass-panel rounded-2xl overflow-hidden">
        <div className="px-4 sm:px-5 py-3 border-b border-white/[0.07] bg-slate-950/50 flex flex-wrap items-center justify-between gap-3">
          <div className="relative flex-1 min-w-[200px] max-w-xs">
            <Search className="w-3.5 h-3.5 text-slate-500 absolute left-3 top-1/2 -translate-y-1/2" />
            <input
              type="text"
              value={searchTerm}
              onChange={(e) => setSearchTerm(e.target.value)}
              placeholder="Filter documents by filename..."
              className="w-full rounded-lg bg-slate-950 border border-slate-800 pl-8 pr-3 py-1.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/50"
            />
          </div>

          <div className="flex items-center gap-1.5">
            {['ALL', 'INDEXED', 'FAILED'].map((st) => (
              <button
                key={st}
                type="button"
                onClick={() => setStatusFilter(st)}
                className={`px-2.5 py-1 rounded-lg text-[11px] font-semibold transition border ${
                  statusFilter === st
                    ? 'bg-indigo-600 text-white border-indigo-500'
                    : 'bg-slate-950 text-slate-400 border-slate-800 hover:text-white'
                }`}
              >
                {st}
              </button>
            ))}
          </div>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="bg-slate-950/70 border-b border-white/[0.07] text-[11px] uppercase tracking-wider text-slate-400">
              <tr>
                <th className="px-5 py-3 font-semibold">Document</th>
                <th className="px-5 py-3 font-semibold">Status</th>
                <th className="px-5 py-3 font-semibold">Pages</th>
                <th className="px-5 py-3 font-semibold">Chunks</th>
                <th className="px-5 py-3 font-semibold">Size</th>
                <th className="px-5 py-3 font-semibold">Uploaded By</th>
                <th className="px-5 py-3 font-semibold">Uploaded At</th>
                <th className="px-5 py-3 font-semibold text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-white/[0.05]">
              {loading && documents.length === 0 && (
                <tr>
                  <td colSpan={8} className="px-5 py-10 text-center text-slate-400 text-sm">
                    Loading document vault...
                  </td>
                </tr>
              )}
              {!loading && filteredDocuments.length === 0 && (
                <tr>
                  <td colSpan={8} className="px-5 py-10 text-center text-slate-400 text-sm">
                    {documents.length === 0
                      ? 'No documents uploaded yet. Upload a PDF above to populate Pinecone.'
                      : 'No documents match your current filter.'}
                  </td>
                </tr>
              )}
              {filteredDocuments.map((doc) => (
                <tr key={doc.id} className="hover:bg-white/[0.02] transition">
                  <td className="px-5 py-3.5">
                    <div className="flex items-center gap-2.5">
                      <FileText className="w-4 h-4 text-indigo-400 shrink-0" />
                      <div className="min-w-0">
                        <div className="font-semibold text-white truncate max-w-[240px]">
                          {doc.fileName}
                        </div>
                        {doc.errorMessage && (
                          <div className="text-[11px] text-rose-400 truncate max-w-[280px]">
                            {doc.errorMessage}
                          </div>
                        )}
                      </div>
                    </div>
                  </td>
                  <td className="px-5 py-3.5">
                    <StatusBadge status={doc.status} />
                  </td>
                  <td className="px-5 py-3.5 font-mono text-xs text-slate-300">
                    {doc.pageCount ?? '—'}
                  </td>
                  <td className="px-5 py-3.5 font-mono text-xs text-slate-300">
                    {doc.chunkCount ?? '—'}
                  </td>
                  <td className="px-5 py-3.5 font-mono text-xs text-slate-400">
                    {formatBytes(doc.fileSizeBytes)}
                  </td>
                  <td className="px-5 py-3.5 text-slate-300 text-xs">
                    {doc.uploadedByEmail || '—'}
                  </td>
                  <td className="px-5 py-3.5 text-slate-400 text-xs whitespace-nowrap">
                    {formatDate(doc.uploadedAt)}
                  </td>
                  <td className="px-5 py-3.5 text-right whitespace-nowrap">
                    {confirmDeleteId === doc.id ? (
                      <div className="inline-flex items-center gap-2">
                        <button
                          type="button"
                          disabled={deletingId === doc.id}
                          onClick={() => handleDelete(doc.id)}
                          className="px-2.5 py-1 rounded-lg bg-rose-600 hover:bg-rose-500 text-white text-xs font-semibold disabled:opacity-60"
                        >
                          {deletingId === doc.id ? 'Deleting...' : 'Confirm'}
                        </button>
                        <button
                          type="button"
                          onClick={() => setConfirmDeleteId(null)}
                          className="px-2.5 py-1 rounded-lg border border-slate-700 text-slate-300 hover:text-white text-xs"
                        >
                          Cancel
                        </button>
                      </div>
                    ) : (
                      <button
                        type="button"
                        onClick={() => setConfirmDeleteId(doc.id)}
                        className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg border border-white/[0.08] text-slate-400 hover:text-rose-300 hover:border-rose-500/40 text-xs transition"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                        <span>Delete</span>
                      </button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}

function StatCard({ label, value, accent }) {
  return (
    <div className="glass-panel rounded-2xl p-4">
      <div className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">
        {label}
      </div>
      <div className={`mt-1 text-2xl font-bold font-mono ${accent}`}>{value}</div>
    </div>
  );
}

function PipelineStep({ step, icon: Icon, label, active, done }) {
  return (
    <div
      className={`rounded-xl border px-3 py-2.5 flex items-center gap-2.5 transition ${
        active
          ? 'border-indigo-400/60 bg-indigo-500/15 text-white'
          : done
          ? 'border-emerald-500/40 bg-emerald-500/10 text-emerald-200'
          : 'border-white/[0.06] bg-slate-950/60 text-slate-400'
      }`}
    >
      <Icon className={`w-4 h-4 shrink-0 ${active ? 'animate-pulse text-indigo-300' : ''}`} />
      <div className="min-w-0">
        <div className="text-[10px] font-mono opacity-60">STEP {step}</div>
        <div className="text-xs font-semibold truncate">{label}</div>
      </div>
    </div>
  );
}

function StatusBadge({ status }) {
  if (status === 'INDEXED') {
    return (
      <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full bg-emerald-500/15 border border-emerald-500/30 text-emerald-300 text-[11px] font-semibold">
        <CheckCircle2 className="w-3 h-3" />
        INDEXED
      </span>
    );
  }
  if (status === 'FAILED') {
    return (
      <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full bg-rose-500/15 border border-rose-500/30 text-rose-300 text-[11px] font-semibold">
        <XCircle className="w-3 h-3" />
        FAILED
      </span>
    );
  }
  return (
    <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full bg-amber-500/15 border border-amber-500/30 text-amber-300 text-[11px] font-semibold">
      <Clock className="w-3 h-3" />
      PROCESSING
    </span>
  );
}
