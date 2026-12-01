package com.bookstore.search;

import com.bookstore.CommerceApiTest;
import com.bookstore.entity.Book;
import com.bookstore.repository.BookRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.math.BigDecimal;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.config.import=", "spring.datasource.url=jdbc:h2:mem:ecobook_search_test;MODE=MySQL;DB_CLOSE_DELAY=-1", "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=", "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes", "ADMIN_EMAIL=", "ADMIN_PASSWORD=", "app.search.semantic.enabled=false"})
@AutoConfigureMockMvc
@ContextConfiguration(initializers = CommerceApiTest.TestDatabaseGuard.class)
class SemanticSearchApiTest {
    @Autowired MockMvc mvc;
    @Autowired BookRepository books;
    @MockitoBean SemanticSearchService semantic;
    Book first, second;
    Book save(String title,int price) {
        var b=new Book(); b.setTitle(title);b.setPrice(BigDecimal.valueOf(price));b.setStatus("ACTIVE");b.setStock(2);
        return books.saveAndFlush(b);
    }
    @BeforeEach void seed() {
        books.deleteAll(); first=save("Java",100); second=save("Other",50);
        when(semantic.candidates(anyString(),any(),eq(101))).thenReturn(new SemanticSearchService.CandidateResult(List.of(second.getId()),"READY"));
    }
    @Test void combinesBothSourcesPinsExactAndIgnoresLegacyMode() throws Exception {
        mvc.perform(get("/api/books").param("q","Java").param("mode","semantic").param("size","1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(first.getId()))
            .andExpect(jsonPath("$.totalItems").value(2)).andExpect(jsonPath("$.totalPages").value(2))
            .andExpect(jsonPath("$.search.mode").doesNotExist()).andExpect(jsonPath("$.limit").doesNotExist())
            .andExpect(jsonPath("$.search.effectiveSort").value("relevance"))
            .andExpect(jsonPath("$.search.totalRelation").value("CANDIDATE_WINDOW"))
            .andExpect(jsonPath("$.search.candidateLimit").value(100));
        verify(semantic).candidates(eq("Java"),any(),eq(101));
        mvc.perform(get("/api/books").param("q","Java").param("sort","featured").param("page","1").param("size","1"))
            .andExpect(jsonPath("$.items[0].id").value(second.getId())).andExpect(jsonPath("$.search.effectiveSort").value("relevance"));
    }
    @Test void explicitSortAndFinalLiveFiltersApplyBeforeTotals() throws Exception {
        when(semantic.candidates(anyString(),any(),eq(101))).thenAnswer(inv -> {
            org.junit.jupiter.api.Assertions.assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());
            second.setStatus("INACTIVE");books.saveAndFlush(second);
            return new SemanticSearchService.CandidateResult(List.of(second.getId()),"READY");
        });
        mvc.perform(get("/api/books").param("q","Java").param("sort","price_asc"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1))
            .andExpect(jsonPath("$.items[0].id").value(first.getId()));
    }
    @Test void explicitPriceSortOverridesExactPin() throws Exception {
        mvc.perform(get("/api/books").param("q","Java").param("sort","price_asc"))
            .andExpect(jsonPath("$.items[0].id").value(second.getId()));
    }
    @Test void degradedUsesOnlyKeywordsAndNeverReturnsUnrelatedCatalog() throws Exception {
        for(String state:List.of("DISABLED","NO_INDEX","UNAVAILABLE")) {
            when(semantic.candidates(anyString(),any(),eq(101))).thenReturn(new SemanticSearchService.CandidateResult(List.of(),state));
            mvc.perform(get("/api/books").param("q","Java"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.search.status").value("DEGRADED"))
                .andExpect(jsonPath("$.items[0].id").value(first.getId()));
            mvc.perform(get("/api/books").param("q","absent"))
                .andExpect(jsonPath("$.totalItems").value(0)).andExpect(jsonPath("$.search.status").value("DEGRADED"));
        }
    }
    @Test void browseHasExactCountsAndNeverCallsSemantic() throws Exception {
        mvc.perform(get("/api/books").param("q"," ").param("sort","price_asc").param("size","1").param("page","1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2))
            .andExpect(jsonPath("$.items[0].id").value(first.getId()))
            .andExpect(jsonPath("$.search.status").value("EMPTY_QUERY"))
            .andExpect(jsonPath("$.search.totalRelation").value("EXACT"));
        verifyNoInteractions(semantic);
    }
    @Test void validatesBeforeCallingSemantic() throws Exception {
        for(var params:List.of(Map.of("page","-1"),Map.of("size","49"),Map.of("sort","wrong"),Map.of("categoryId","-1"),Map.of("q","x".repeat(501)),Map.of("minPrice","200","maxPrice","100"))) {
            var req=get("/api/books").param("q","Java");params.forEach(req::param);
            mvc.perform(req).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(semantic);
    }
    @Test void capsAndMarksCandidateWindowAndKeepsPagesStable() throws Exception {
        for(int i=0;i<102;i++) save("Java "+i,100);
        when(semantic.candidates(anyString(),any(),eq(101))).thenReturn(new SemanticSearchService.CandidateResult(List.of(),"READY"));
        mvc.perform(get("/api/books").param("q","Java").param("size","48").param("page","2"))
            .andExpect(jsonPath("$.totalItems").value(100)).andExpect(jsonPath("$.totalPages").value(3))
            .andExpect(jsonPath("$.items.length()").value(4)).andExpect(jsonPath("$.search.truncated").value(true));
    }
}
