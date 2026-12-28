package com.logicveda.admitflow.rules;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class MeritAllocationRuleTest {
    private final MeritAllocationRule rule = new MeritAllocationRule();

    @Test
    void starTakesTop60AndAbsentGoesToLowestBatch() {
        List<MeritAllocationRule.Candidate> list = new ArrayList<>();
        for (int i = 1; i <= 70; i++) {
            list.add(new MeritAllocationRule.Candidate("S" + i, "JEE Repeater", "Indra Vihar", 300 - i, false));
        }
        list.add(new MeritAllocationRule.Candidate("ABS-1", "JEE Repeater", "Indra Vihar", null, true));
        var assignments = rule.allocate(list, Comparator.comparing(MeritAllocationRule.Candidate::id));
        assertEquals("STAR", assignments.get(0).batchName());
        assertEquals("STAR", assignments.get(59).batchName());
        assertEquals("REG-1", assignments.get(60).batchName());
        assertEquals("REG-1", assignments.get(assignments.size() - 1).batchName());
    }
}
