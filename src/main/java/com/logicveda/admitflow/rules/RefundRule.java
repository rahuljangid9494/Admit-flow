package com.logicveda.admitflow.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;

// BRD Section 11 Rule 5 & Acceptance #5.
public class RefundRule {
    public static final BigDecimal REGISTRATION_FEE = BigDecimal.valueOf(5_000);

    public BigDecimal calculateRefund(BigDecimal tuitionPaid, int completedMonths, int totalMonths, boolean directorApproved) {
        if (!directorApproved || totalMonths <= 0 || completedMonths * 2 >= totalMonths) return BigDecimal.ZERO;
        BigDecimal consumed = tuitionPaid.multiply(BigDecimal.valueOf(completedMonths))
            .divide(BigDecimal.valueOf(totalMonths), 2, RoundingMode.HALF_UP);
        return tuitionPaid.subtract(consumed).subtract(REGISTRATION_FEE).max(BigDecimal.ZERO);
    }
}
