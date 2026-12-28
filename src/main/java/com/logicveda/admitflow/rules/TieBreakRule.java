package com.logicveda.admitflow.rules;

import java.time.Instant;
import java.util.Comparator;

// Assumption D-08 & D-09: Proposed earlier submission timestamp tie-breaker pending client approval.
public class TieBreakRule {
    public record Submission(String applicantId, int asatScore, Instant submittedAt) {}

    public static Comparator<Submission> comparator() {
        return Comparator.comparingInt(Submission::asatScore).reversed()
            .thenComparing(Submission::submittedAt)
            .thenComparing(Submission::applicantId);
    }
}
