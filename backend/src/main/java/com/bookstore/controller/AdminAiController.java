package com.bookstore.controller;

import com.bookstore.ai.AiStatusService;
import com.bookstore.chat.ChatConfiguration;
import com.bookstore.search.*;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/admin/ai")
public class AdminAiController {
    private final SearchIndexService index;
    private final AiStatusService status;
    private final ChatConfiguration.Properties chat;
    private final SearchConfiguration.Properties semantic;
    private final boolean chatInitialized,semanticInitialized;
    private final String semanticKey;

    public AdminAiController(SearchIndexService index,AiStatusService status,ChatConfiguration.Properties chat,
            SearchConfiguration.Properties semantic,ObjectProvider<ChatClient> chats,ObjectProvider<VectorStore> stores,
            @Value("${app.search.semantic.api-key:}") String semanticKey) {
        this.index = index;this.status=status;
        this.chat = chat;
        this.semantic = semantic;
        this.semanticKey = semanticKey;
        chatInitialized = chats.getIfAvailable()!=null;
        semanticInitialized = stores.getIfAvailable()!=null;
    }
    @GetMapping public AiOverview info() {
        return new AiOverview(List.of(
                new AiFeature("CHAT","Google Gemini",chat.model(),null,chat.enabled(),!chat.apiKey().isBlank()||!semanticKey.isBlank(),chatInitialized,status.snapshot("CHAT")),
                new AiFeature("SEMANTIC","Google Gemini",GeminiEmbeddingModel.MODEL.replace("models/",""),768,semantic.enabled(),!semanticKey.isBlank(),semanticInitialized,status.snapshot("EMBEDDING"))),
                index.inspect(),index.syncState());
    }
    @GetMapping("/vector-sync")
    public SearchIndexService.SyncState syncState(){
        return index.syncState();
    }

    @PostMapping("/vector-sync") public ResponseEntity<SearchIndexService.SyncState> synchronize() { return ResponseEntity.accepted().body(index.startSynchronization()); }

    public record AiFeature(String id,String provider,String model,Integer dimensions,boolean enabled,boolean configured,
            boolean initialized,AiStatusService.LastOperation lastOperation) {}
    public record AiOverview(List<AiFeature> features,SearchIndexService.VectorInspection vectors,SearchIndexService.SyncState synchronization) {}
}
