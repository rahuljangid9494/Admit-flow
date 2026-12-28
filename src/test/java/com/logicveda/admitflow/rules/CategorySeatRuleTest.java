package com.logicveda.admitflow.rules;

import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class CategorySeatRuleTest {
    @Test
    void enforcesMatrixAndBlocksCrossInstituteAccess() {
        var rule = new CategorySeatRule("ASCENT_KOTA", Map.of("GEN", 1));
        assertTrue(rule.tryAllocate(new CategorySeatRule.SeatRequest("ASCENT_KOTA", "ASCENT_KOTA", "GEN")));
        assertFalse(rule.tryAllocate(new CategorySeatRule.SeatRequest("ASCENT_KOTA", "ASCENT_KOTA", "GEN")));
        assertThrows(SecurityException.class, () ->
            rule.tryAllocate(new CategorySeatRule.SeatRequest("OTHER_INST", "ASCENT_KOTA", "GEN"))
        );
    }
}
