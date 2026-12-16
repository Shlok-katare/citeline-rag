import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertCircle,
  CheckCircle2,
  Clock,
  Cpu,
  Database,
  FileText,
  Loader2,
  Lock,
  RefreshCw,
  Search,
  ShieldCheck,
  Sparkles,
  Trash2,
  UploadCloud,
  Users,
  XCircle,
} from 'lucide-react';
import { adminApi, documentsApi } from '../api/client';

const MAX_FILE_SIZE_BYTES = 20 * 1024 * 1024;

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
  const [viewMode, setViewMode] = useState('vault');
  const [documents, setDocuments] = useState([]);
  const [auditLogs, setAuditLogs] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loadingAudit, setLoadingAudit] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [uploadProgress, setUploadProgress] = useState(0);
  const [allowedRoles, setAllowedRoles] = useState('ROLE_USER,ROLE_ADMIN');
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

  const loadAuditLogs = useCallback(async () => {
    setLoadingAudit(true);
    try {
      const logs = await adminApi.auditLogs();
      setAuditLogs(Array.isArray(logs) ? logs : []);
    } catch (err) {
      setError(err.message || 'Failed to load audit logs');
    } finally {
      setLoadingAudit(false);
    }
  }, []);

  useEffect(() => {
    loadDocuments();
  }, [loadDocuments]);

  useEffect(() => {
    const hasPending = documents.some(
      (doc) => doc.status === 'QUEUED' || doc.status === 'PROCESSING'
    );
    if (!hasPending) return undefined;
    const timer = setInterval(() => {
      documentsApi
        .list()
        .then((list) => setDocuments(Array.isArray(list) ? list : []))
        .catch(() => {});
    }, 2500);
    return () => clearInterval(timer);
  }, [documents]);

  useEffect(() => {
    if (viewMode === 'audit') {
      loadAuditLogs();
    }
  }, [viewMode, loadAuditLogs]);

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
      setError('Selected PDF exceeds the 20 MB upload limit.');
      return;
    }

    setUploading(true);
    setUploadProgress(0);

    try {
      const created = await documentsApi.upload(file, setUploadProgress, allowedRoles);
      setSuccessMsg(
        `Uploaded "${created.fileName}" (${created.status}) with visibility ${
          created.allowedRoles || allowedRoles
        }.`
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
      {/* Header + Sub-navigation */}
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-lg sm:text-xl font-bold text-white">
            Document Ingestion &amp; Security Vault
          </h1>
          <p className="text-xs sm:text-sm text-zinc-400 mt-0.5">
            PDF-only upload (max 20 MB) &rarr; section-aware chunking &rarr; RBAC metadata filter
            &rarr; hybrid index.
          </p>
        </div>

        <div className="flex items-center gap-2">
          <div className="inline-flex rounded-xl bg-zinc-900 border border-zinc-800 p-1">
            <button
              type="button"
              onClick={() => setViewMode('vault')}
              className={`px-3 py-1.5 rounded-lg text-xs font-semibold transition ${
                viewMode === 'vault'
                  ? 'bg-[#14b8a6] text-zinc-950'
                  : 'text-zinc-300 hover:text-white'
              }`}
            >
              Document Vault
            </button>
            <button
              type="button"
              onClick={() => setViewMode('audit')}
              className={`px-3 py-1.5 rounded-lg text-xs font-semibold transition inline-flex items-center gap-1.5 ${
                viewMode === 'audit'
                  ? 'bg-[#14b8a6] text-zinc-950'
                  : 'text-zinc-300 hover:text-white'
              }`}
            >
              <ShieldCheck className="w-3.5 h-3.5" />
              Audit Log
            </button>
          </div>

          <button
            type="button"
            onClick={() => (viewMode === 'audit' ? loadAuditLogs() : loadDocuments())}
            disabled={loading || loadingAudit}
            className="inline-flex items-center gap-2 rounded-xl border border-zinc-800 bg-zinc-900/90 px-3.5 py-2 text-xs font-semibold text-zinc-200 hover:bg-zinc-800 transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6]"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${loading || loadingAudit ? 'animate-spin' : ''}`} />
            Refresh
          </button>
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

      {viewMode === 'audit' ? (
        <div className="glass-panel rounded-2xl overflow-hidden">
          <div className="px-5 py-3.5 border-b border-zinc-800 bg-zinc-950/60 flex items-center justify-between">
            <div>
              <h2 className="text-sm font-bold text-white">Enterprise Query Audit Trail</h2>
              <p className="text-xs text-zinc-400">
                Records every user query, assigned role, cited sources, and claim verification counts.
              </p>
            </div>
            <span className="text-xs font-mono text-zinc-400">{auditLogs.length} entries</span>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm">
              <thead className="bg-zinc-950/70 border-b border-zinc-800 text-[11px] uppercase tracking-wider text-zinc-400">
                <tr>
                  <th className="px-5 py-3 font-semibold">User</th>
                  <th className="px-5 py-3 font-semibold">Role</th>
                  <th className="px-5 py-3 font-semibold">Query</th>
                  <th className="px-5 py-3 font-semibold">Documents Cited</th>
                  <th className="px-5 py-3 font-semibold">Claims</th>
                  <th className="px-5 py-3 font-semibold">Timestamp</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-zinc-800/60">
                {loadingAudit && auditLogs.length === 0 && (
                  <tr>
                    <td colSpan={6} className="px-5 py-10 text-center text-zinc-400 text-sm">
                      Loading audit logs...
                    </td>
                  </tr>
                )}
                {!loadingAudit && auditLogs.length === 0 && (
                  <tr>
                    <td colSpan={6} className="px-5 py-10 text-center text-zinc-400 text-sm">
                      No queries audited yet.
                    </td>
                  </tr>
                )}
                {auditLogs.map((log) => (
                  <tr key={log.id} className="hover:bg-white/[0.02] transition align-top">
                    <td className="px-5 py-3 text-xs text-zinc-200 whitespace-nowrap">
                      <div className="font-medium">{log.userName}</div>
                      <div className="text-zinc-400 font-mono text-[11px]">{log.userEmail}</div>
                    </td>
                    <td className="px-5 py-3 whitespace-nowrap">
                      <span
                        className={`inline-flex items-center px-2 py-0.5 rounded-full text-[10px] font-mono font-semibold border ${
                          log.userRole === 'ROLE_ADMIN'
                            ? 'bg-amber-500/10 border-amber-500/30 text-amber-300'
                            : 'bg-[#14b8a6]/10 border-[#14b8a6]/30 text-teal-200'
                        }`}
                      >
                        {log.userRole}
                      </span>
                    </td>
                    <td className="px-5 py-3 text-xs text-zinc-200 max-w-md">{log.question}</td>
                    <td className="px-5 py-3 text-xs text-zinc-300">
                      {log.citedDocuments?.length ? (
                        <div className="flex flex-wrap gap-1">
                          {log.citedDocuments.map((docLabel, i) => (
                            <span
                              key={i}
                              className="px-2 py-0.5 rounded bg-zinc-900 border border-zinc-800 text-[10px] font-mono text-teal-200"
                            >
                              {docLabel}
                            </span>
                          ))}
                        </div>
                      ) : (
                        <span className="text-zinc-500 font-mono text-[11px]">None</span>
                      )}
                    </td>
                    <td className="px-5 py-3 font-mono text-xs whitespace-nowrap">
                      <span className="text-emerald-300">{log.verifiedClaimsCount ?? 0} verified</span>
                      {log.unsupportedClaimsCount > 0 && (
                        <span className="block text-[10px] text-amber-300">
                          {log.unsupportedClaimsCount} dropped
                        </span>
                      )}
                    </td>
                    <td className="px-5 py-3 text-xs text-zinc-400 whitespace-nowrap">
                      {formatDate(log.timestamp)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      ) : (
        <>
          {/* KPI Bento Strip */}
          <div className="grid grid-cols-2 lg:grid-cols-4 gap-3.5">
            <StatCard label="Total PDFs" value={stats.total} accent="text-white" />
            <StatCard label="Indexed & Live" value={stats.indexed} accent="text-emerald-400" />
            <StatCard label="Vector Chunks" value={stats.totalChunks} accent="text-[#14b8a6]" />
            <StatCard label="Indexed Size" value={stats.totalStorage} accent="text-sky-400" />
          </div>

          {/* Pipeline + Upload Zone */}
          <div className="glass-panel rounded-2xl p-5 space-y-4">
            <div className="grid grid-cols-2 lg:grid-cols-4 gap-2.5">
              <PipelineStep
                step="01"
                icon={UploadCloud}
                label="PDF Validation"
                active={pipelineStage === 1}
                done={pipelineStage > 1}
              />
              <PipelineStep
                step="02"
                icon={FileText}
                label="PDFBox Section Split"
                active={pipelineStage === 3}
                done={false}
              />
              <PipelineStep
                step="03"
                icon={Cpu}
                label="BM25 + Embeddings"
                active={pipelineStage === 3}
                done={false}
              />
              <PipelineStep
                step="04"
                icon={Database}
                label="Pinecone + RBAC Index"
                active={pipelineStage === 3}
                done={false}
              />
            </div>

            {/* RBAC Visibility Selector */}
            <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-zinc-950/70 border border-zinc-800 px-4 py-2.5">
              <div>
                <div className="text-xs font-semibold text-zinc-200">
                  Retrieval Access Policy (RBAC Metadata Filter)
                </div>
                <div className="text-[11px] text-zinc-400">
                  Enforced at retrieval time in both BM25 and Pinecone metadata filters.
                </div>
              </div>
              <div className="inline-flex rounded-lg bg-zinc-900 border border-zinc-800 p-1 gap-1">
                <button
                  type="button"
                  onClick={() => setAllowedRoles('ROLE_USER,ROLE_ADMIN')}
                  className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-md text-xs font-medium transition ${
                    allowedRoles === 'ROLE_USER,ROLE_ADMIN'
                      ? 'bg-[#14b8a6] text-zinc-950 font-semibold'
                      : 'text-zinc-300 hover:text-white'
                  }`}
                >
                  <Users className="w-3.5 h-3.5" />
                  Employees + Admins
                </button>
                <button
                  type="button"
                  onClick={() => setAllowedRoles('ROLE_ADMIN')}
                  className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-md text-xs font-medium transition ${
                    allowedRoles === 'ROLE_ADMIN'
                      ? 'bg-amber-500 text-zinc-950 font-semibold'
                      : 'text-zinc-300 hover:text-white'
                  }`}
                >
                  <Lock className="w-3.5 h-3.5" />
                  Admins Only
                </button>
              </div>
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
              className={`rounded-xl border-2 border-dashed p-6 text-center transition cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6] ${
                dragActive
                  ? 'border-[#14b8a6] bg-[#14b8a6]/10'
                  : 'border-zinc-800 bg-zinc-950/60 hover:border-[#14b8a6]/60 hover:bg-zinc-900/70'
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
                  <Loader2 className="w-8 h-8 text-[#14b8a6] animate-spin mx-auto" />
                  <p className="text-xs sm:text-sm font-semibold text-white">
                    {uploadProgress < 100
                      ? `Uploading PDF (${uploadProgress}%)...`
                      : 'Scanning pages, chunking sections, and indexing vectors...'}
                  </p>
                  <div className="w-full h-2 rounded-full bg-zinc-800 overflow-hidden">
                    <div
                      className="h-full bg-[#14b8a6] transition-all duration-200"
                      style={{ width: `${Math.max(10, uploadProgress)}%` }}
                    />
                  </div>
                </div>
              ) : (
                <div className="space-y-1.5">
                  <div className="w-10 h-10 rounded-xl bg-[#14b8a6]/15 border border-[#14b8a6]/30 flex items-center justify-center mx-auto">
                    <Sparkles className="w-5 h-5 text-[#14b8a6]" />
                  </div>
                  <p className="text-sm font-semibold text-white">
                    Drop a private enterprise PDF here, or click to upload
                  </p>
                  <p className="text-xs text-zinc-400">
                    PDF only &bull; Max size <span className="font-mono">20 MB</span> &bull; Scope:{' '}
                    <span className="font-mono text-[#14b8a6]">{allowedRoles}</span>
                  </p>
                </div>
              )}
            </div>
          </div>

          {/* Documents Table */}
          <div className="glass-panel rounded-2xl overflow-hidden">
            <div className="px-4 sm:px-5 py-3 border-b border-zinc-800 bg-zinc-950/50 flex flex-wrap items-center justify-between gap-3">
              <div className="relative flex-1 min-w-[200px] max-w-xs">
                <Search className="w-3.5 h-3.5 text-zinc-500 absolute left-3 top-1/2 -translate-y-1/2" />
                <input
                  type="text"
                  value={searchTerm}
                  onChange={(e) => setSearchTerm(e.target.value)}
                  placeholder="Filter documents by filename..."
                  className="w-full rounded-lg bg-zinc-950 border border-zinc-800 pl-8 pr-3 py-1.5 text-xs text-white placeholder-zinc-500 focus:outline-none focus:ring-2 focus:ring-[#14b8a6]"
                />
              </div>

              <div className="flex items-center gap-1.5">
                {['ALL', 'QUEUED', 'PROCESSING', 'INDEXED', 'FAILED'].map((st) => (
                  <button
                    key={st}
                    type="button"
                    onClick={() => setStatusFilter(st)}
                    className={`px-2.5 py-1 rounded-lg text-[11px] font-semibold transition border ${
                      statusFilter === st
                        ? 'bg-[#14b8a6] text-zinc-950 border-[#14b8a6]'
                        : 'bg-zinc-950 text-zinc-400 border-zinc-800 hover:text-white'
                    }`}
                  >
                    {st}
                  </button>
                ))}
              </div>
            </div>

            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="bg-zinc-950/70 border-b border-zinc-800 text-[11px] uppercase tracking-wider text-zinc-400">
                  <tr>
                    <th className="px-5 py-3 font-semibold">Document</th>
                    <th className="px-5 py-3 font-semibold">Access</th>
                    <th className="px-5 py-3 font-semibold">Status</th>
                    <th className="px-5 py-3 font-semibold">Pages</th>
                    <th className="px-5 py-3 font-semibold">Chunks</th>
                    <th className="px-5 py-3 font-semibold">Size</th>
                    <th className="px-5 py-3 font-semibold">Uploaded At</th>
                    <th className="px-5 py-3 font-semibold text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-zinc-800/50">
                  {loading && documents.length === 0 && (
                    <tr>
                      <td colSpan={8} className="px-5 py-10 text-center text-zinc-400 text-sm">
                        Loading document vault...
                      </td>
                    </tr>
                  )}
                  {!loading && filteredDocuments.length === 0 && (
                    <tr>
                      <td colSpan={8} className="px-5 py-10 text-center text-zinc-400 text-sm">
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
                          <FileText className="w-4 h-4 text-[#14b8a6] shrink-0" />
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
                      <td className="px-5 py-3.5 whitespace-nowrap">
                        <span
                          className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-mono border ${
                            doc.allowedRoles === 'ROLE_ADMIN'
                              ? 'bg-amber-500/10 border-amber-500/30 text-amber-300'
                              : 'bg-zinc-900 border-zinc-700 text-zinc-300'
                          }`}
                        >
                          {doc.allowedRoles === 'ROLE_ADMIN' ? 'ADMIN ONLY' : 'ALL STAFF'}
                        </span>
                      </td>
                      <td className="px-5 py-3.5">
                        <StatusBadge status={doc.status} />
                      </td>
                      <td className="px-5 py-3.5 font-mono text-xs text-zinc-300">
                        {doc.pageCount ?? '—'}
                      </td>
                      <td className="px-5 py-3.5 font-mono text-xs text-zinc-300">
                        {doc.chunkCount ?? '—'}
                      </td>
                      <td className="px-5 py-3.5 font-mono text-xs text-zinc-400">
                        {formatBytes(doc.fileSizeBytes)}
                      </td>
                      <td className="px-5 py-3.5 text-zinc-400 text-xs whitespace-nowrap">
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
                              className="px-2.5 py-1 rounded-lg border border-zinc-700 text-zinc-300 hover:text-white text-xs"
                            >
                              Cancel
                            </button>
                          </div>
                        ) : (
                          <button
                            type="button"
                            onClick={() => setConfirmDeleteId(doc.id)}
                            className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg border border-zinc-800 text-zinc-400 hover:text-rose-300 hover:border-rose-500/40 text-xs transition"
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
        </>
      )}
    </div>
  );
}

function StatCard({ label, value, accent }) {
  return (
    <div className="glass-panel rounded-2xl p-4">
      <div className="text-[11px] font-semibold uppercase tracking-wider text-zinc-400">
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
          ? 'border-[#14b8a6]/60 bg-[#14b8a6]/15 text-white'
          : done
          ? 'border-emerald-500/40 bg-emerald-500/10 text-emerald-200'
          : 'border-zinc-800 bg-zinc-950/60 text-zinc-400'
      }`}
    >
      <Icon className={`w-4 h-4 shrink-0 ${active ? 'animate-pulse text-[#14b8a6]' : ''}`} />
      <div className="min-w-0">
        <div className="text-[10px] font-mono opacity-60">STEP {step}</div>
        <div className="text-xs font-semibold truncate">{label}</div>
      </div>
    </div>
  );
}

export function StatusBadge({ status }) {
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
  if (status === 'QUEUED') {
    return (
      <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full bg-sky-500/15 border border-sky-500/30 text-sky-300 text-[11px] font-semibold">
        <Clock className="w-3 h-3" />
        QUEUED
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
