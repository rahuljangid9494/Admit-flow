package com.logicveda.admitflow.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Set;

// BRD Section 7.3 & 11; Rules doc (sibling adds, capped at 60%, registration fee excluded).
public class ScholarshipRule {
    public static final BigDecimal REGISTRATION_FEE = BigDecimal.valueOf(5_000);
    public static final BigDecimal MAX_COMBINED_RATE = BigDecimal.valueOf(0.60);
    public static final Set<String> ALLOWED_SLAB_CODES = Set.of("NONE", "SLAB_15", "SLAB_30", "SLAB_50");

    public BigDecimal slabRateFromScore(Integer asatScore) {
        if (asatScore == null) return BigDecimal.ZERO;
        if (asatScore >= 210) return BigDecimal.valueOf(0.50);
        if (asatScore >= 180) return BigDecimal.valueOf(0.30);
        if (asatScore >= 150) return BigDecimal.valueOf(0.15);
        return BigDecimal.ZERO;
    }

    public BigDecimal calculateTuitionDiscount(Integer asatScore, BigDecimal siblingAddOnRate, BigDecimal tuitionFee) {
        BigDecimal slab = slabRateFromScore(asatScore);
        BigDecimal sibling = siblingAddOnRate == null ? BigDecimal.ZERO : siblingAddOnRate;
        BigDecimal totalRate = slab.add(sibling);
        if (totalRate.compareTo(MAX_COMBINED_RATE) > 0) {
            totalRate = MAX_COMBINED_RATE;
        }
        return tuitionFee.multiply(totalRate).setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal netPayable(BigDecimal tuitionFee, Integer asatScore, BigDecimal siblingAddOnRate) {
        BigDecimal discount = calculateTuitionDiscount(asatScore, siblingAddOnRate, tuitionFee);
        return tuitionFee.subtract(discount).add(REGISTRATION_FEE);
    }
}
