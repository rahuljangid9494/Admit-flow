package com.logicveda.admitflow.rules;

import java.util.HashMap;
import java.util.Map;

// BRD Annexure A.2 & Rules doc Section 5 (D-11).
public class CategorySeatRule {
    public record SeatRequest(String requesterInstituteId, String targetInstituteId, String category) {}

    private final String instituteId;
    private final Map<String, Integer> remainingByCategory;

    public CategorySeatRule(String instituteId, Map<String, Integer> matrixLimits) {
        this.instituteId = instituteId;
        this.remainingByCategory = new HashMap<>(matrixLimits);
    }

    public boolean tryAllocate(SeatRequest request) {
        if (!instituteId.equals(request.requesterInstituteId()) || !instituteId.equals(request.targetInstituteId())) {
            throw new SecurityException("Cross-institute access denied");
        }
        int remaining = remainingByCategory.getOrDefault(request.category(), 0);
        if (remaining <= 0) return false;
        remainingByCategory.put(request.category(), remaining - 1);
        return true;
    }
}
