package com.logicveda.admitflow.rules;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;

class ScholarshipRuleTest {
    private final ScholarshipRule rule = new ScholarshipRule();

    @Test
    void asat182Gets30PercentOnTuitionOnly_brdAcceptance2() {
        BigDecimal tuition = BigDecimal.valueOf(145_000);
        assertEquals(0, rule.calculateTuitionDiscount(182, BigDecimal.ZERO, tuition).compareTo(BigDecimal.valueOf(43_500)));
        assertEquals(0, rule.netPayable(tuition, 182, BigDecimal.ZERO).compareTo(BigDecimal.valueOf(106_500)));
    }

    @Test
    void siblingAddsToSlabAndCapsAt60Percent() {
        BigDecimal tuition = BigDecimal.valueOf(200_000);
        assertEquals(0, rule.calculateTuitionDiscount(215, BigDecimal.valueOf(0.20), tuition).compareTo(BigDecimal.valueOf(120_000)));
    }
}
