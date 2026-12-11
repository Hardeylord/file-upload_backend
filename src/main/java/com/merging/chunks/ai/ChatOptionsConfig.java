package com.merging.chunks.ai;

import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ChatOptionsConfig {

    private static final String OPENROUTER_API_KEY= System.getenv("OPEN_ROUTER_API_KEY");
    private static final String OPENROUTER_BASE_URL= System.getenv("OPEN_ROUTER_BASE_URL");

    @Bean("openRouterChatModel")
    OpenAiChatModel openRouterChatModel() {
        return build(OPENROUTER_BASE_URL, OPENROUTER_API_KEY, "nvidia/nemotron-3.5-lightning:free");
    }

    private OpenAiChatModel build(String baseUrl, String apiKey, String defaultModel ) {
        return OpenAiChatModel.builder()
                .options(OpenAiChatOptions.builder()
                        .baseUrl(baseUrl)
                        .apiKey(apiKey)
                        .model(defaultModel)
                        .build())
                .build();
    }
}
