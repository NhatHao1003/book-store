package com.bookstore.recommendation;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static com.bookstore.recommendation.RecommendationDtos.RecommendationResponse;

@RestController
public class RecommendationController {
    private final RecommendationService recommendations;

    public RecommendationController(RecommendationService recommendations) {
        this.recommendations = recommendations;
    }

    @GetMapping("/api/recommendations")
    public ResponseEntity<RecommendationResponse> recommend(
            @RequestParam(required = false) List<Integer> preferredCategoryIds,
            Authentication authentication) {
        Long accountId = authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof Long id ? id : null;
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore().cachePrivate())
                .body(recommendations.recommend(accountId, preferredCategoryIds));
    }
}
