package com.admitflow;

import java.time.Instant;
import java.util.*;

final class AllotmentOrder {
    static final int DEFAULT_STAR_CAPACITY = 60;
    static final int DEFAULT_REGULAR_CAPACITY = 120;

    record Entry(UUID applicationId, Integer asatScore, Instant submittedAt) {}
    record Slot(UUID applicationId, int rank, Integer asatScore, String batchName) {}

    // Sort order (BRD Rule 3 / R10 / R13, matching TieBreakRule D-08 & D-09):
    // 1. Scored applicants before unscored/absent
    // 2. Higher ASAT score first
    // 3. Earlier submission time wins ties
    // 4. Application UUID ascending as final tie-breaker
    static final Comparator<Entry> BY_MERIT = Comparator
            .comparing((Entry e) -> e.asatScore() == null)
            .thenComparing(e -> e.asatScore() == null ? Integer.MIN_VALUE : e.asatScore(), Comparator.reverseOrder())
            .thenComparing(Entry::submittedAt)
            .thenComparing(e -> e.applicationId().toString());

    private AllotmentOrder() {}

    static List<Slot> rank(List<Entry> entries, int starCapacity, int regularCapacity) {
        if (starCapacity <= 0 || regularCapacity <= 0) {
            throw new IllegalArgumentException("Batch capacities must be positive");
        }
        List<Entry> sorted = new ArrayList<>(entries);
        sorted.sort(BY_MERIT);

        List<Slot> slots = new ArrayList<>(sorted.size());
        int scoredIndex = 0;
        int regularBatch = 0;
        int regularCount = 0;

        for (int i = 0; i < sorted.size(); i++) {
            Entry e = sorted.get(i);
            String batch;
            if (e.asatScore() != null) {
                if (scoredIndex < starCapacity) {
                    batch = "STAR";
                } else {
                    if (regularBatch == 0 || regularCount >= regularCapacity) {
                        regularBatch++;
                        regularCount = 0;
                    }
                    batch = "REG-" + regularBatch;
                    regularCount++;
                }
                scoredIndex++;
            } else {
                batch = regularBatch > 0 ? "REG-" + regularBatch : "LOWEST-PENDING-ASAT";
            }
            slots.add(new Slot(e.applicationId(), i + 1, e.asatScore(), batch));
        }
        return List.copyOf(slots);
    }
}
