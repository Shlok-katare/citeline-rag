package com.enterprise.rag.rag;

import com.enterprise.rag.exception.BadRequestException;
import com.enterprise.rag.exception.DocumentProcessingException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Extracts PDF text page-by-page using Apache PDFBox and splits by section/heading boundaries
 * with configurable 10-15% character overlap.
 */
@Component
public class SectionAwareChunker {

    private static final Pattern NUMBERED_HEADING = Pattern.compile(
            "^(\\d+(?:\\.\\d+)*[\\.)]?\\s+[A-Z][\\w\\s,&:/()-]{2,80}|(?:Section|Chapter|Article|Appendix)\\s+[\\w\\d.:-]+(?:\\s+[\\w\\s,&:/()-]{1,60})?)$"
    );
    private static final Pattern ALL_CAPS_HEADING = Pattern.compile("^[A-Z][A-Z0-9\\s,&:/()-]{3,70}$");
    private static final Pattern TITLE_CASE_HEADING = Pattern.compile("^[A-Z][A-Za-z0-9\\s,&:/()-]{2,65}$");

    private final int maxChunkChars;
    private final double overlapRatio;

    public SectionAwareChunker(
            @Value("${app.rag.max-chunk-chars:1800}") int maxChunkChars,
            @Value("${app.rag.overlap-ratio:0.12}") double overlapRatio
    ) {
        this.maxChunkChars = Math.max(300, maxChunkChars);
        this.overlapRatio = Math.min(0.25, Math.max(0.10, overlapRatio));
    }

    public ParsedPdf extractAndChunk(byte[] pdfBytes, String fileName) {
        List<PageText> pages = extractPages(pdfBytes, fileName);
        List<ChunkDraft> chunks = chunkPages(pages, fileName);
        return new ParsedPdf(pages.size(), chunks);
    }

    public List<PageText> extractPages(byte[] pdfBytes, String fileName) {
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            if (document.isEncrypted()) {
                throw new BadRequestException("Encrypted or password-protected PDFs are not supported: " + fileName);
            }
            int pageCount = document.getNumberOfPages();
            if (pageCount <= 0) {
                throw new BadRequestException("PDF contains zero pages: " + fileName);
            }

            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);

            List<PageText> pages = new ArrayList<>(pageCount);
            for (int page = 1; page <= pageCount; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(document);
                pages.add(new PageText(page, text != null ? text : ""));
            }
            return pages;
        } catch (InvalidPasswordException ex) {
            throw new BadRequestException("Password-protected PDFs cannot be ingested: " + fileName);
        } catch (BadRequestException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new DocumentProcessingException("Corrupt or unreadable PDF file: " + fileName, ex);
        }
    }

    public List<ChunkDraft> chunkPages(List<PageText> pages, String fileName) {
        List<ChunkDraft> result = new ArrayList<>();
        String currentSection = stripExtension(fileName);
        int chunkIndex = 0;

        for (PageText page : pages) {
            String rawText = page.text();
            if (rawText == null || rawText.isBlank()) {
                continue;
            }

            List<SectionSegment> segments = splitPageByHeadings(rawText, currentSection);
            for (SectionSegment segment : segments) {
                currentSection = segment.sectionTitle();
                String body = segment.content().trim();
                if (body.isBlank()) {
                    continue;
                }

                List<String> subChunks = splitWithOverlap(body);
                for (String subChunk : subChunks) {
                    if (!subChunk.isBlank()) {
                        result.add(new ChunkDraft(page.pageNumber(), currentSection, chunkIndex++, subChunk));
                    }
                }
            }
        }
        return result;
    }

    private List<SectionSegment> splitPageByHeadings(String pageText, String initialSection) {
        List<SectionSegment> segments = new ArrayList<>();
        String activeSection = initialSection;
        StringBuilder buffer = new StringBuilder();

        String[] lines = pageText.replace("\r\n", "\n").replace("\r", "\n").split("\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                if (buffer.length() > 0 && buffer.charAt(buffer.length() - 1) != '\n') {
                    buffer.append('\n');
                }
                continue;
            }

            if (isLikelyHeading(line)) {
                if (buffer.toString().trim().length() > 0) {
                    segments.add(new SectionSegment(activeSection, buffer.toString().trim()));
                    buffer.setLength(0);
                }
                activeSection = cleanHeading(line);
                buffer.append(activeSection).append('\n');
            } else {
                buffer.append(line).append('\n');
            }
        }

        if (buffer.toString().trim().length() > 0) {
            segments.add(new SectionSegment(activeSection, buffer.toString().trim()));
        }
        return segments;
    }

    private List<String> splitWithOverlap(String text) {
        String normalized = text.replaceAll("[ \\t]+", " ").trim();
        if (normalized.length() <= maxChunkChars) {
            return List.of(normalized);
        }

        List<String> chunks = new ArrayList<>();
        int overlapChars = Math.max(80, (int) Math.round(maxChunkChars * overlapRatio));
        int stepTarget = Math.max(200, maxChunkChars - overlapChars);

        int start = 0;
        while (start < normalized.length()) {
            int end = Math.min(normalized.length(), start + maxChunkChars);
            if (end < normalized.length()) {
                int breakPos = findNaturalBreak(normalized, start + stepTarget, end);
                if (breakPos > start + 100) {
                    end = breakPos;
                }
            }

            String piece = normalized.substring(start, end).trim();
            if (!piece.isEmpty()) {
                chunks.add(piece);
            }
            if (end >= normalized.length()) {
                break;
            }

            int nextStart = Math.max(start + 1, end - overlapChars);
            int wordBoundary = normalized.indexOf(' ', nextStart);
            if (wordBoundary > nextStart && wordBoundary < end) {
                nextStart = wordBoundary + 1;
            }
            start = nextStart;
        }
        return chunks;
    }

    private int findNaturalBreak(String text, int minPos, int maxPos) {
        int safeMin = Math.max(0, Math.min(minPos, maxPos));
        int newline = text.lastIndexOf('\n', maxPos);
        if (newline >= safeMin) {
            return newline;
        }
        int period = text.lastIndexOf(". ", maxPos);
        if (period >= safeMin) {
            return period + 1;
        }
        int space = text.lastIndexOf(' ', maxPos);
        return space >= safeMin ? space : maxPos;
    }

    private boolean isLikelyHeading(String line) {
        if (line.length() < 4 || line.length() > 85) {
            return false;
        }
        if (line.endsWith(".") || line.endsWith(",") || line.endsWith(";")) {
            return false;
        }
        if (NUMBERED_HEADING.matcher(line).matches() || ALL_CAPS_HEADING.matcher(line).matches()) {
            return true;
        }
        if (line.endsWith(":") && line.split("\\s+").length <= 8) {
            return true;
        }
        if (TITLE_CASE_HEADING.matcher(line).matches()) {
            String[] words = line.split("\\s+");
            if (words.length >= 2 && words.length <= 7) {
                long capitalized = 0;
                for (String w : words) {
                    if (!w.isEmpty() && Character.isUpperCase(w.charAt(0))) {
                        capitalized++;
                    }
                }
                return capitalized >= Math.ceil(words.length * 0.7);
            }
        }
        return false;
    }

    private String cleanHeading(String line) {
        String cleaned = line.endsWith(":") ? line.substring(0, line.length() - 1).trim() : line.trim();
        return cleaned.length() > 240 ? cleaned.substring(0, 240) : cleaned;
    }

    private String stripExtension(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return "General";
        }
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    public record PageText(int pageNumber, String text) {
    }

    public record SectionSegment(String sectionTitle, String content) {
    }

    public record ChunkDraft(int pageNumber, String sectionTitle, int chunkIndex, String content) {
    }

    public record ParsedPdf(int pageCount, List<ChunkDraft> chunks) {
    }
}
