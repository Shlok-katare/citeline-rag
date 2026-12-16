package com.enterprise.rag.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.enterprise.rag.dto.rag.RagQueryRequest;
import com.enterprise.rag.dto.rag.RagQueryResponse;
import com.enterprise.rag.entity.QueryHistory;
import com.enterprise.rag.entity.Role;
import com.enterprise.rag.entity.User;
import com.enterprise.rag.repository.QueryHistoryRepository;
import com.enterprise.rag.repository.UserRepository;
import com.enterprise.rag.security.CustomUserDetails;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

@ExtendWith(MockitoExtension.class)
class RagQueryServiceTest {

    @Mock
    private VectorStore vectorStore;

    @Mock
    private QueryHistoryRepository queryHistoryRepository;

    @Mock
    private UserRepository userRepository;

    private ChatClient chatClient;
    private RagQueryService ragQueryService;
    private User regularUser;
    private CustomUserDetails userDetails;

    @BeforeEach
    void setUp() {
        chatClient = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        ragQueryService = new RagQueryService(
                vectorStore,
                chatClient,
                queryHistoryRepository,
                userRepository,
                new ObjectMapper(),
                5,
                0.35
        );

        regularUser = new User("Alice", "alice@enterprise.com", "hashed", Role.ROLE_USER);
        regularUser.setId(UUID.randomUUID());
        userDetails = new CustomUserDetails(regularUser);
    }

    @Test
    void queryKnowledgeBase_whenNoChunksRetrieved_returnsFallbackWithoutCallingLlm() {
        when(userRepository.findById(regularUser.getId())).thenReturn(Optional.of(regularUser));
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());
        when(queryHistoryRepository.save(any(QueryHistory.class))).thenAnswer(invocation -> {
            QueryHistory history = invocation.getArgument(0);
            history.setId(UUID.randomUUID());
            return history;
        });

        RagQueryResponse response = ragQueryService.queryKnowledgeBase(
                new RagQueryRequest("What is our remote work stipend?", null, null),
                userDetails
        );

        verifyNoInteractions(chatClient);
        assertEquals(0, response.retrievedChunksCount());
        assertTrue(response.citations().isEmpty());
        assertTrue(response.answer().contains("could not find any relevant information"));
    }

    @Test
    void queryKnowledgeBase_retrievesTopKAndReturnsCitedAnswer() {
        UUID docId = UUID.randomUUID();
        Document chunk1 = Document.builder()
                .id("chunk-1")
                .text("Employees receive 20 days of paid time off annually after probation.")
                .metadata(Map.of(
                        "documentId", docId.toString(),
                        "fileName", "hr-handbook.pdf",
                        "pageNumber", 4,
                        "chunkIndex", 2
                ))
                .score(0.91)
                .build();

        when(userRepository.findById(regularUser.getId())).thenReturn(Optional.of(regularUser));
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(chunk1));
        when(chatClient.prompt().user(anyString()).call().content())
                .thenReturn("Employees receive 20 days of paid time off annually [Source 1] (hr-handbook.pdf, Page 4).");
        when(queryHistoryRepository.save(any(QueryHistory.class))).thenAnswer(invocation -> {
            QueryHistory history = invocation.getArgument(0);
            history.setId(UUID.randomUUID());
            return history;
        });

        RagQueryResponse response = ragQueryService.queryKnowledgeBase(
                new RagQueryRequest("How many PTO days do employees get?", 5, null),
                userDetails
        );

        ArgumentCaptor<SearchRequest> searchCaptor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(searchCaptor.capture());
        assertEquals(5, searchCaptor.getValue().getTopK());

        assertEquals(1, response.retrievedChunksCount());
        assertEquals(1, response.citations().size());
        assertEquals("hr-handbook.pdf", response.citations().get(0).fileName());
        assertEquals(4, response.citations().get(0).pageNumber());
        assertEquals(0.91, response.citations().get(0).score());
        assertTrue(response.answer().contains("20 days of paid time off"));
        verify(queryHistoryRepository).save(any(QueryHistory.class));
    }
}
