package com.enterprise.rag.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures Spring AI {@link TokenTextSplitter} and grounded {@link ChatClient} beans.
 */
@Configuration
public class RagConfig {

    private static final String DEFAULT_SYSTEM_PROMPT = """
            You are an enterprise knowledge retrieval assistant.
            Answer questions strictly using ONLY the provided document context excerpts.
            Do not use outside knowledge, assumptions, or unverified facts.
            If the provided context does not contain enough information to answer the question,
            explicitly state that the indexed documents do not contain the answer.
            Always cite the supporting sources inline using the format [Source N] or (fileName, Page X).
            """;

    @Bean
    public TokenTextSplitter tokenTextSplitter(
            @Value("${app.rag.chunk-size:500}") int chunkSize
    ) {
        return TokenTextSplitter.builder()
                .withChunkSize(chunkSize)
                .withMinChunkSizeChars(200)
                .withMinChunkLengthToEmbed(20)
                .withMaxNumChunks(10_000)
                .withKeepSeparator(true)
                .build();
    }

    @Bean
    public ChatClient chatClient(ChatClient.Builder chatClientBuilder) {
        return chatClientBuilder
                .defaultSystem(DEFAULT_SYSTEM_PROMPT)
                .build();
    }
}
