package com.bookstore.search;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class HybridRankerTest {
    final HybridRanker ranker = new HybridRanker();
    @Test void pinsExactTitlesBeforeBooksPresentInBothSources() {
        assertEquals(List.of(9, 2, 1), ranker.fuse(List.of(9, 2), List.of(2, 1), Set.of(9), 100));
    }
    @Test void deduplicatesSourcesAndBreaksTiesByKeywordThenSemanticRank() {
        assertEquals(List.of(7, 3, 5), ranker.fuse(List.of(3, 3, 7), List.of(5, 5, 7), Set.of(), 100));
    }
    @Test void capsTheFusedWindow() {
        assertEquals(List.of(1), ranker.fuse(List.of(1, 2), List.of(3), Set.of(), 1));
    }
}
