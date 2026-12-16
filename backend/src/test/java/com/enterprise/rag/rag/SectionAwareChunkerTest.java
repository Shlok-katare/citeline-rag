package com.enterprise.rag.rag;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.enterprise.rag.exception.BadRequestException;
import com.enterprise.rag.exception.DocumentProcessingException;
import com.enterprise.rag.rag.SectionAwareChunker.ChunkDraft;
import com.enterprise.rag.rag.SectionAwareChunker.PageText;
import com.enterprise.rag.rag.SectionAwareChunker.ParsedPdf;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

class SectionAwareChunkerTest {

    private final SectionAwareChunker chunker = new SectionAwareChunker(350, 0.12);

    @Test
    void chunkPages_splitsByHeadingsAndPreservesOverlapAndPageNumbers() {
        String longBody = "All vendor contracts exceeding fifty thousand dollars require CFO approval. ".repeat(8);
        List<PageText> pages = List.of(
                new PageText(1, "1. Procurement Policy\n" + longBody),
                new PageText(2, "2. Incident Escalation\nSecurity incidents must be reported within 2 hours.")
        );

        List<ChunkDraft> chunks = chunker.chunkPages(pages, "enterprise-policy.pdf");

        assertTrue(chunks.size() >= 3);
        assertEquals("1. Procurement Policy", chunks.get(0).sectionTitle());
        assertEquals(1, chunks.get(0).pageNumber());

        ChunkDraft lastChunk = chunks.get(chunks.size() - 1);
        assertEquals("2. Incident Escalation", lastChunk.sectionTitle());
        assertEquals(2, lastChunk.pageNumber());

        // Verify overlap exists between first two chunks of page 1
        String endOfFirst = chunks.get(0).content().substring(Math.max(0, chunks.get(0).content().length() - 25));
        assertTrue(chunks.get(1).content().contains(endOfFirst.trim().split("\\s+")[0]));
    }

    @Test
    void extractAndChunk_readsRealPdfBoxDocument() throws Exception {
        byte[] pdfBytes;
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 12);
                cs.newLineAtOffset(50, 700);
                cs.showText("Section 1 Access Controls");
                cs.newLineAtOffset(0, -20);
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                cs.showText("Multi-factor authentication is mandatory for all production users.");
                cs.endText();
            }
            doc.save(out);
            pdfBytes = out.toByteArray();
        }

        ParsedPdf parsed = chunker.extractAndChunk(pdfBytes, "controls.pdf");
        assertEquals(1, parsed.pageCount());
        assertTrue(!parsed.chunks().isEmpty());
        assertTrue(parsed.chunks().get(0).content().contains("Multi-factor authentication"));
    }

    @Test
    void extractAndChunk_rejectsEncryptedAndCorruptPdfs() throws Exception {
        byte[] encryptedBytes;
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            doc.addPage(new PDPage());
            StandardProtectionPolicy spp = new StandardProtectionPolicy("owner", "user", new AccessPermission());
            doc.protect(spp);
            doc.save(out);
            encryptedBytes = out.toByteArray();
        }

        assertThrows(BadRequestException.class, () -> chunker.extractAndChunk(encryptedBytes, "secret.pdf"));
        assertThrows(
                DocumentProcessingException.class,
                () -> chunker.extractAndChunk("not-a-pdf".getBytes(StandardCharsets.UTF_8), "corrupt.pdf")
        );
    }
}
