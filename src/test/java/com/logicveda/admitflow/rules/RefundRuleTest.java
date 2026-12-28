package com.logicveda.admitflow.rules;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;

class RefundRuleTest {
    private final RefundRule rule = new RefundRule();

    @Test
    void threeOfTenMonthsRefundMatchesBrdAcceptance5() {
        assertEquals(0, rule.calculateRefund(BigDecimal.valueOf(150_000), 3, 10, true).compareTo(BigDecimal.valueOf(100_000)));
    }

    @Test
    void noRefundAfterHalfCourse() {
        assertEquals(0, rule.calculateRefund(BigDecimal.valueOf(150_000), 5, 10, true).compareTo(BigDecimal.ZERO));
    }
}
