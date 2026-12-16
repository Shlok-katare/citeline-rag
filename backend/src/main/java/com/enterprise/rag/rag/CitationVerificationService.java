package com.enterprise.rag.rag;

import com.enterprise.rag.dto.rag.ClaimVerificationDto;
import com.enterprise.rag.rag.RerankerService.RetrievalCandidate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * Verifies each declarative claim in an LLM response against its cited source chunk(s)
 * and computes real verified vs unsupported claim counts.
 */
@Service
public class CitationVerificationService {

    private static final Pattern CITATION_PATTERN = Pattern.compile("\\[([^\\],]+),\\s*p\\.\\s*(\\d+)\\]");
    private static final Pattern NUMBER_PATTERN = Pattern.compile("\\d+(?:\\.\\d+)?");

    public VerificationResult verifyAnswer(String answer, List<RetrievalCandidate> retrievedChunks) {
        if (answer == null || answer.isBlank()) {
            return new VerificationResult("", 0, 0, List.of());
        }
        if (retrievedChunks == null || retrievedChunks.isEmpty()) {
            return new VerificationResult(answer, 0, 0, List.of());
        }

        List<String> sentences = splitIntoSentences(answer);
        List<ClaimVerificationDto> claims = new ArrayList<>();
        List<String> verifiedSentences = new ArrayList<>();
        int verifiedCount = 0;
        int unsupportedCount = 0;

        for (String sentence : sentences) {
            if (sentence.isBlank()) {
                continue;
            }
            if (sentence.toLowerCase(Locale.ROOT).contains("couldn't find this in the available documents")) {
                verifiedSentences.add(sentence);
                continue;
            }

            List<CitationRef> refs = extractCitations(sentence);
            if (refs.isEmpty()) {
                unsupportedCount++;
                claims.add(new ClaimVerificationDto(sentence, false, null, "Missing citation"));
                continue;
            }

            RetrievalCandidate matchedChunk = findBestSupportedChunk(sentence, refs, retrievedChunks);
            if (matchedChunk != null) {
                verifiedCount++;
                String refLabel = matchedChunk.docName() + ", p. " + matchedChunk.pageNumber();
                claims.add(new ClaimVerificationDto(sentence, true, refLabel, "Supported by cited chunk"));
                verifiedSentences.add(sentence);
            } else {
                unsupportedCount++;
                String firstRef = refs.get(0).docName() + ", p. " + refs.get(0).pageNumber();
                claims.add(new ClaimVerificationDto(sentence, false, firstRef, "Cited passage did not support claim"));
            }
        }

        String finalAnswer = verifiedSentences.isEmpty()
                ? "I couldn't find this in the available documents"
                : String.join(" ", verifiedSentences);

        return new VerificationResult(finalAnswer, verifiedCount, unsupportedCount, claims);
    }

    private RetrievalCandidate findBestSupportedChunk(
            String sentence,
            List<CitationRef> refs,
            List<RetrievalCandidate> retrievedChunks
    ) {
        String claimWithoutCitations = CITATION_PATTERN.matcher(sentence).replaceAll("").trim();
        List<String> claimTerms = Bm25RetrieverService.tokenize(claimWithoutCitations);
        Set<String> claimNumbers = extractNumbers(claimWithoutCitations);

        for (CitationRef ref : refs) {
            for (RetrievalCandidate chunk : retrievedChunks) {
                boolean nameMatches = chunk.docName() != null
                        && (chunk.docName().equalsIgnoreCase(ref.docName())
                        || chunk.docName().toLowerCase(Locale.ROOT).contains(ref.docName().toLowerCase(Locale.ROOT)));
                boolean pageMatches = chunk.pageNumber() == ref.pageNumber();

                if (!nameMatches || !pageMatches) {
                    continue;
                }

                if (isSupportedByText(claimTerms, claimNumbers, chunk.text())) {
                    return chunk;
                }
            }
        }
        return null;
    }

    private boolean isSupportedByText(List<String> claimTerms, Set<String> claimNumbers, String chunkText) {
        if (chunkText == null || chunkText.isBlank()) {
            return false;
        }
        String lowerChunk = chunkText.toLowerCase(Locale.ROOT);
        Set<String> chunkTokens = new HashSet<>(Bm25RetrieverService.tokenize(lowerChunk));

        if (!claimNumbers.isEmpty()) {
            Set<String> chunkNumbers = extractNumbers(lowerChunk);
            for (String num : claimNumbers) {
                if (!chunkNumbers.contains(num)) {
                    return false;
                }
            }
        }

        if (claimTerms.isEmpty()) {
            return true;
        }
        long overlap = claimTerms.stream().filter(chunkTokens::contains).count();
        double ratio = (double) overlap / claimTerms.size();
        return ratio >= 0.20 || overlap >= 2;
    }

    private List<CitationRef> extractCitations(String sentence) {
        List<CitationRef> refs = new ArrayList<>();
        Matcher matcher = CITATION_PATTERN.matcher(sentence);
        while (matcher.find()) {
            String docName = matcher.group(1).trim();
            int page = Integer.parseInt(matcher.group(2).trim());
            refs.add(new CitationRef(docName, page));
        }
        return refs;
    }

    private List<String> splitIntoSentences(String text) {
        List<String> result = new ArrayList<>();
        String normalized = text.replace("\r\n", "\n");
        StringBuilder current = new StringBuilder();
        int bracketDepth = 0;

        for (int i = 0; i < normalized.length(); i++) {
            char ch = normalized.charAt(i);
            if (ch == '[') {
                bracketDepth++;
            } else if (ch == ']' && bracketDepth > 0) {
                bracketDepth--;
            }

            if (ch == '\n' && bracketDepth == 0) {
                String trimmed = current.toString().trim();
                if (!trimmed.isEmpty()) {
                    result.add(trimmed);
                }
                current.setLength(0);
                continue;
            }

            current.append(ch);

            if (bracketDepth == 0 && (ch == '.' || ch == '!' || ch == '?')) {
                boolean atEnd = (i + 1 >= normalized.length());
                if (!atEnd && Character.isWhitespace(normalized.charAt(i + 1))) {
                    int nextNonSpace = i + 1;
                    while (nextNonSpace < normalized.length() && Character.isWhitespace(normalized.charAt(nextNonSpace))) {
                        nextNonSpace++;
                    }
                    if (nextNonSpace < normalized.length()) {
                        char nextChar = normalized.charAt(nextNonSpace);
                        if (Character.isUpperCase(nextChar) || Character.isDigit(nextChar)
                                || nextChar == '[' || nextChar == '"' || nextChar == '\'') {
                            String trimmed = current.toString().trim();
                            if (!trimmed.isEmpty()) {
                                result.add(trimmed);
                            }
                            current.setLength(0);
                        }
                    }
                }
            }
        }

        String tail = current.toString().trim();
        if (!tail.isEmpty()) {
            result.add(tail);
        }
        return result;
    }

    private Set<String> extractNumbers(String text) {
        Set<String> nums = new HashSet<>();
        Matcher m = NUMBER_PATTERN.matcher(text);
        while (m.find()) {
            nums.add(m.group());
        }
        return nums;
    }

    private record CitationRef(String docName, int pageNumber) {
    }

    public record VerificationResult(
            String verifiedAnswer,
            int verifiedClaimsCount,
            int unsupportedClaimsCount,
            List<ClaimVerificationDto> claims
    ) {
    }
}
