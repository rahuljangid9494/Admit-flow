package com.logicveda.admitflow.rules;

import org.junit.jupiter.api.Test;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class EligibilityRuleTest {
    private final EligibilityRule rule = new EligibilityRule();

    @Test
    void jee2YrUsesExcelExample_ASC26458_class10Required() {
        assertTrue(rule.evaluate("JEE 2-Yr (XI)", Set.of("CLASS_10")).eligible());
    }

    @Test
    void jeeRepeaterUsesExcelExample_ASC26435_rejectsWithoutPcm() {
        assertFalse(rule.evaluate("JEE Repeater", Set.of("CLASS_12_PCB")).eligible());
    }
}
