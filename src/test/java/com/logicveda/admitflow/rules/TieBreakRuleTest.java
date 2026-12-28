package com.logicveda.admitflow.rules;

import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class TieBreakRuleTest {
    @Test
    void earlierSubmissionWinsTie_d08() {
        var earlier = new TieBreakRule.Submission("APP-1", 198, Instant.parse("2026-12-15T09:00:00Z"));
        var later = new TieBreakRule.Submission("APP-2", 198, Instant.parse("2026-12-15T10:30:00Z"));
        var sorted = List.of(later, earlier).stream().sorted(TieBreakRule.comparator()).toList();
        assertEquals("APP-1", sorted.get(0).applicantId());
    }
}
