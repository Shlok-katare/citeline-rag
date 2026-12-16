import { useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertCircle,
  ChevronLeft,
  ChevronRight,
  FileText,
  Loader2,
  X,
  ZoomIn,
  ZoomOut,
} from 'lucide-react';
import * as pdfjsLib from 'pdfjs-dist';
import pdfWorkerUrl from 'pdfjs-dist/build/pdf.worker.min.mjs?url';
import { documentsApi } from '../api/client';

pdfjsLib.GlobalWorkerOptions.workerSrc = pdfWorkerUrl;

const STOP_WORDS = new Set([
  'about', 'after', 'all', 'also', 'and', 'any', 'are', 'but', 'can', 'for', 'from',
  'have', 'into', 'more', 'not', 'our', 'per', 'that', 'the', 'their', 'this',
  'under', 'was', 'were', 'which', 'will', 'with',
]);

function extractSearchTerms(snippet) {
  if (!snippet) return [];
  return Array.from(
    new Set(
      snippet
        .toLowerCase()
        .replace(/[^a-z0-9\s]/g, ' ')
        .split(/\s+/)
        .filter((w) => w.length >= 4 && !STOP_WORDS.has(w))
    )
  );
}

/**
 * Interactive PDF viewer modal powered by pdfjs-dist that opens on a cited page
 * and highlights matching passages on top of the rendered page canvas.
 */
export default function PdfViewerModal({
  open,
  onClose,
  documentId,
  fileName,
  initialPage = 1,
  highlightSnippet = '',
}) {
  const [pdfDoc, setPdfDoc] = useState(null);
  const [pageNumber, setPageNumber] = useState(initialPage || 1);
  const [numPages, setNumPages] = useState(0);
  const [scale, setScale] = useState(1.25);
  const [loadingDoc, setLoadingDoc] = useState(false);
  const [renderingPage, setRenderingPage] = useState(false);
  const [error, setError] = useState('');
  const [highlightBoxes, setHighlightBoxes] = useState([]);
  const [canvasSize, setCanvasSize] = useState({ width: 0, height: 0 });

  const canvasRef = useRef(null);
  const renderTaskRef = useRef(null);

  const searchTerms = useMemo(() => extractSearchTerms(highlightSnippet), [highlightSnippet]);

  useEffect(() => {
    if (!open) return undefined;
    const handleKey = (e) => {
      if (e.key === 'Escape') onClose?.();
    };
    window.addEventListener('keydown', handleKey);
    return () => window.removeEventListener('keydown', handleKey);
  }, [open, onClose]);

  useEffect(() => {
    if (!open || !documentId) return undefined;
    let cancelled = false;

    setLoadingDoc(true);
    setError('');
    setPdfDoc(null);
    setHighlightBoxes([]);
    setPageNumber(Math.max(1, Number(initialPage) || 1));

    documentsApi
      .fetchPdfBytes(documentId)
      .then((buffer) => pdfjsLib.getDocument({ data: buffer }).promise)
      .then((loadedPdf) => {
        if (cancelled) {
          loadedPdf.destroy();
          return;
        }
        setPdfDoc(loadedPdf);
        setNumPages(loadedPdf.numPages);
        setPageNumber(Math.min(loadedPdf.numPages, Math.max(1, Number(initialPage) || 1)));
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err.message || 'Could not load PDF file from server.');
        }
      })
      .finally(() => {
        if (!cancelled) setLoadingDoc(false);
      });

    return () => {
      cancelled = true;
    };
  }, [open, documentId, initialPage]);

  useEffect(() => {
    if (!open || !pdfDoc || !canvasRef.current) return undefined;
    let cancelled = false;

    setRenderingPage(true);
    setHighlightBoxes([]);

    const renderPage = async () => {
      try {
        if (renderTaskRef.current) {
          renderTaskRef.current.cancel();
        }
        const page = await pdfDoc.getPage(pageNumber);
        if (cancelled) return;

        const viewport = page.getViewport({ scale });
        const canvas = canvasRef.current;
        if (!canvas) return;

        const dpr = window.devicePixelRatio || 1;
        canvas.width = Math.floor(viewport.width * dpr);
        canvas.height = Math.floor(viewport.height * dpr);
        canvas.style.width = `${viewport.width}px`;
        canvas.style.height = `${viewport.height}px`;
        setCanvasSize({ width: viewport.width, height: viewport.height });

        const ctx = canvas.getContext('2d');
        ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

        const task = page.render({ canvasContext: ctx, viewport });
        renderTaskRef.current = task;
        await task.promise;
        if (cancelled) return;

        if (searchTerms.length > 0) {
          const textContent = await page.getTextContent();
          if (cancelled) return;

          const boxes = [];
          for (const item of textContent.items) {
            const raw = (item.str || '').trim();
            if (!raw) continue;
            const lower = raw.toLowerCase();
            const hits = searchTerms.filter((t) => lower.includes(t)).length;
            if (hits === 0) continue;

            const tx = pdfjsLib.Util.transform(viewport.transform, item.transform);
            const fontHeight = Math.hypot(tx[2], tx[3]) || 12;
            const width = Math.max(12, item.width * viewport.scale);
            const left = tx[4];
            const top = tx[5] - fontHeight;

            boxes.push({
              left,
              top,
              width,
              height: fontHeight * 1.2,
            });
          }
          setHighlightBoxes(boxes);
        }
      } catch (err) {
        if (err?.name !== 'RenderingCancelledException' && !cancelled) {
          setError('Failed to render PDF page.');
        }
      } finally {
        if (!cancelled) setRenderingPage(false);
      }
    };

    renderPage();
    return () => {
      cancelled = true;
    };
  }, [open, pdfDoc, pageNumber, scale, searchTerms]);

  if (!open) return null;

  return (
    <div
      className="fixed inset-0 z-50 bg-black/80 backdrop-blur-sm flex items-center justify-center p-4"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label={`PDF Viewer: ${fileName || 'Document'}`}
    >
      <div
        className="w-full max-w-5xl h-[90vh] rounded-2xl bg-[#121215] border border-zinc-800 shadow-2xl flex flex-col overflow-hidden"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Modal Toolbar */}
        <div className="px-4 py-3 border-b border-zinc-800 bg-[#09090B] flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2.5 min-w-0">
            <div className="w-8 h-8 rounded-lg bg-[#14b8a6]/15 border border-[#14b8a6]/30 flex items-center justify-center shrink-0">
              <FileText className="w-4 h-4 text-[#14b8a6]" />
            </div>
            <div className="min-w-0">
              <h3 className="text-sm font-semibold text-zinc-100 truncate">
                {fileName || 'Document Preview'}
              </h3>
              <p className="text-[11px] text-zinc-400">
                {highlightBoxes.length > 0
                  ? `Highlighted ${highlightBoxes.length} matching text segments on page ${pageNumber}`
                  : `Viewing page ${pageNumber}${numPages ? ` of ${numPages}` : ''}`}
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2">
            <div className="inline-flex items-center gap-1 rounded-lg bg-zinc-900 border border-zinc-800 p-1">
              <button
                type="button"
                disabled={pageNumber <= 1}
                onClick={() => setPageNumber((p) => Math.max(1, p - 1))}
                className="p-1 text-zinc-300 hover:text-white disabled:opacity-40"
                aria-label="Previous page"
              >
                <ChevronLeft className="w-4 h-4" />
              </button>
              <span className="px-2 text-xs font-mono text-zinc-200">
                {pageNumber} / {numPages || '—'}
              </span>
              <button
                type="button"
                disabled={!numPages || pageNumber >= numPages}
                onClick={() => setPageNumber((p) => Math.min(numPages, p + 1))}
                className="p-1 text-zinc-300 hover:text-white disabled:opacity-40"
                aria-label="Next page"
              >
                <ChevronRight className="w-4 h-4" />
              </button>
            </div>

            <div className="inline-flex items-center gap-1 rounded-lg bg-zinc-900 border border-zinc-800 p-1">
              <button
                type="button"
                onClick={() => setScale((s) => Math.max(0.75, +(s - 0.2).toFixed(2)))}
                className="p-1 text-zinc-300 hover:text-white"
                aria-label="Zoom out"
              >
                <ZoomOut className="w-4 h-4" />
              </button>
              <span className="px-1.5 text-xs font-mono text-zinc-300">
                {Math.round(scale * 100)}%
              </span>
              <button
                type="button"
                onClick={() => setScale((s) => Math.min(2.25, +(s + 0.2).toFixed(2)))}
                className="p-1 text-zinc-300 hover:text-white"
                aria-label="Zoom in"
              >
                <ZoomIn className="w-4 h-4" />
              </button>
            </div>

            <button
              type="button"
              onClick={onClose}
              className="p-1.5 rounded-lg bg-zinc-900 border border-zinc-800 text-zinc-300 hover:text-white focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#14b8a6]"
              aria-label="Close PDF viewer"
            >
              <X className="w-4 h-4" />
            </button>
          </div>
        </div>

        {/* Cited Passage Banner */}
        {highlightSnippet && (
          <div className="px-4 py-2 bg-[#14b8a6]/10 border-b border-[#14b8a6]/25 text-xs text-teal-100 flex items-start gap-2">
            <span className="px-1.5 py-0.5 rounded bg-[#14b8a6]/20 border border-[#14b8a6]/40 text-[10px] font-mono uppercase shrink-0 text-[#14b8a6]">
              Cited Passage
            </span>
            <span className="line-clamp-2 text-zinc-200 italic">&ldquo;{highlightSnippet}&rdquo;</span>
          </div>
        )}

        {/* Canvas Viewport */}
        <div className="flex-1 overflow-auto bg-zinc-950 p-6 flex justify-center items-start">
          {loadingDoc && (
            <div className="flex items-center gap-2.5 text-zinc-300 text-sm py-16">
              <Loader2 className="w-5 h-5 animate-spin text-[#14b8a6]" />
              <span>Loading PDF document...</span>
            </div>
          )}

          {error && (
            <div className="max-w-md my-12 rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-xs sm:text-sm text-rose-200 flex items-start gap-2.5">
              <AlertCircle className="w-4 h-4 text-rose-400 shrink-0 mt-0.5" />
              <span>{error}</span>
            </div>
          )}

          {!loadingDoc && !error && pdfDoc && (
            <div
              className="relative shadow-2xl border border-zinc-800 bg-white"
              style={{ width: canvasSize.width || 'auto', height: canvasSize.height || 'auto' }}
            >
              <canvas ref={canvasRef} className="block" />
              {highlightBoxes.map((box, idx) => (
                <div
                  key={idx}
                  style={{
                    left: `${box.left}px`,
                    top: `${box.top}px`,
                    width: `${box.width}px`,
                    height: `${box.height}px`,
                  }}
                  className="absolute pointer-events-none rounded-sm bg-[#14b8a6]/30 ring-1 ring-[#14b8a6]/70 mix-blend-multiply"
                />
              ))}
              {renderingPage && (
                <div className="absolute inset-0 bg-black/20 flex items-center justify-center">
                  <Loader2 className="w-5 h-5 animate-spin text-[#14b8a6]" />
                </div>
              )}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
