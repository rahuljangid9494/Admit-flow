package com.logicveda.admitflow.rules;

import java.util.*;

// BRD Section 7.4 & Rules doc (Star = 60, Regular = 120, deterministic, missing/absent -> lowest batch).
public class MeritAllocationRule {
    public static final int STAR_CAPACITY = 60;
    public static final int REGULAR_CAPACITY = 120;

    public record Candidate(String id, String course, String centre, Integer asatScore, boolean absent) {}
    public record BatchAssignment(String candidateId, String batchName) {}

    public List<BatchAssignment> allocate(List<Candidate> candidates, Comparator<Candidate> tieBreaker) {
        List<Candidate> scored = new ArrayList<>();
        List<Candidate> unscored = new ArrayList<>();
        for (Candidate c : candidates) {
            if (c.absent() || c.asatScore() == null) unscored.add(c);
            else scored.add(c);
        }
        scored.sort(Comparator.comparing(Candidate::asatScore, Comparator.reverseOrder())
            .thenComparing(tieBreaker)
            .thenComparing(Candidate::id));

        List<BatchAssignment> result = new ArrayList<>();
        int index = 0, regularBatchNum = 1, regularCount = 0;
        for (Candidate c : scored) {
            if (index < STAR_CAPACITY) {
                result.add(new BatchAssignment(c.id(), "STAR"));
            } else {
                if (regularCount >= REGULAR_CAPACITY) { regularBatchNum++; regularCount = 0; }
                result.add(new BatchAssignment(c.id(), "REG-" + regularBatchNum));
                regularCount++;
            }
            index++;
        }
        String lowestBatch = result.stream().noneMatch(b -> b.batchName().startsWith("REG-"))
            ? "LOWEST-PENDING-ASAT" : "REG-" + regularBatchNum;
        for (Candidate c : unscored) result.add(new BatchAssignment(c.id(), lowestBatch));
        return result;
    }
}
