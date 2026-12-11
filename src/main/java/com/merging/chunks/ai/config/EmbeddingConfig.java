package com.merging.chunks.ai.config;

import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.ai.openai.OpenAiImageModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration
public class EmbeddingConfig {

    private static final String OPENROUTER_API_KEY= System.getenv("OPEN_ROUTER_API_KEY");
    private static final String OPENROUTER_BASE_URL= System.getenv("OPEN_ROUTER_BASE_URL");

    @Bean("open_router_embedd")
    @Primary
    public EmbeddingModel embeddingModel () {
        return new OpenAiEmbeddingModel(
                MetadataMode.EMBED,
                OpenAiEmbeddingOptions.builder()
                        .apiKey(OPENROUTER_API_KEY)
                        .baseUrl(OPENROUTER_BASE_URL)
                        .model("perplexity/pplx-embed-v1-0.6b")
                        .dimensions(1024)
                        .build());
    }
}
