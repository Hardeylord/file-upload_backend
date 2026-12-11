package com.merging.chunks.controller;

import com.merging.chunks.filter.OAuth2FailureHandler;
import com.merging.chunks.repo.Store;
import com.merging.chunks.repo.VectorStoreRepo;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
public class TestController {
    private final OAuth2FailureHandler failureHandler;
    private final EmbeddingModel embeddingModel;
    private final VectorStoreRepo vectorStoreRepo;
    public TestController(OAuth2FailureHandler failureHandler, EmbeddingModel embeddingModel, VectorStoreRepo vectorStoreRepo) {
        this.failureHandler = failureHandler;
        this.embeddingModel = embeddingModel;
        this.vectorStoreRepo = vectorStoreRepo;
    }

//    @GetMapping("/debug/fail")
//    public void simulateFailure(HttpServletRequest req, HttpServletResponse res) throws Exception {
//        OAuth2Error error = new OAuth2Error("access_denied", "User denied access", null);
//        failureHandler.onAuthenticationFailure(req, res,
//                new OAuth2AuthenticationException(error, "simulated failure"));
//    }

    @GetMapping("/debug/fail")
    public Map<String, EmbeddingResponse> simulateFailure(@RequestParam("text") String query) {
        for (Store store : vectorStoreRepo.getAll()) {
            System.out.println(store.getId());
            float[] output = this.embeddingModel
                    .embedForResponse(List.of(store.getContent())).getResult().getOutput();
            vectorStoreRepo.saveEmbeddings(output, store.getId());
        }

        EmbeddingResponse embeddingResponse = this.embeddingModel.embedForResponse(List.of(query));
//        embeddingResponse.getResult().getOutput()
        return Map.of("embedding", embeddingResponse);
    }

}
