package com.bookstore.admin;

import com.bookstore.search.SearchIndexService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.time.Instant;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.hamcrest.Matchers.*;

@SpringBootTest(properties={"spring.config.import=","spring.datasource.url=jdbc:h2:mem:admin_ai;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver","spring.datasource.username=sa","spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop","app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=","ADMIN_PASSWORD=","app.search.semantic.enabled=false","app.ai.chat.enabled=false",
        "app.search.semantic.api-key=never-leak-this-key","app.ai.chat.model=configured-chat-model"})
@AutoConfigureMockMvc
class AdminAiApiTest {
    @Autowired MockMvc mvc;
    @MockitoBean SearchIndexService index;
    @Test void readingInfoUsesConfiguredModelWithoutExposingSecrets() throws Exception {
        when(index.inspect()).thenReturn(new SearchIndexService.VectorInspection(true,Instant.now(),2L,2L,2L,1L,0L,1L,0L,null));
        mvc.perform(get("/api/admin/ai").with(user("admin").roles("ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.features[0].model").value("configured-chat-model"))
                .andExpect(jsonPath("$.features[0].lastOperation.status").value("NEVER"))
                .andExpect(jsonPath("$.vectors.staleBooks").value(1))
                .andExpect(content().string(not(containsString("never-leak-this-key"))));
        verify(index,never()).startSynchronization();
        mvc.perform(get("/api/admin/ai").with(user("buyer").roles("CUSTOMER"))).andExpect(status().isForbidden());
    }
    @Test void lightweightStatusDoesNotInspectCatalogAndSyncReturns202() throws Exception {
        when(index.syncState()).thenReturn(new SearchIndexService.SyncState("IDLE",0,0,0,null,null,null));
        mvc.perform(get("/api/admin/ai/vector-sync").with(user("admin").roles("ADMIN"))).andExpect(status().isOk());
        verify(index,never()).inspect();
        mvc.perform(post("/api/admin/ai/vector-sync").with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest")).andExpect(status().isAccepted());
        verify(index).startSynchronization();
    }
}
