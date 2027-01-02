package com.admitflow;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

class AllotmentOrderTest {

    @Test
    void ranksFiveApplicantsWithTieRuleAndUnscoredLast() {
        UUID a1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID a2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID a3 = UUID.fromString("00000000-0000-0000-0000-000000000003");
        UUID a4 = UUID.fromString("00000000-0000-0000-0000-000000000004");
        UUID a5 = UUID.fromString("00000000-0000-0000-0000-000000000005");

        Instant t1 = Instant.parse("2026-12-20T09:00:00Z");
        Instant t2 = Instant.parse("2026-12-20T10:00:00Z");

        var input = List.of(
                new AllotmentOrder.Entry(a5, null, t1),   // absent/unscored -> last
                new AllotmentOrder.Entry(a3, 195, t2),    // tied 195, later submission -> 3rd
                new AllotmentOrder.Entry(a1, 220, t2),    // highest score -> 1st
                new AllotmentOrder.Entry(a4, 195, t2),    // tied 195 + same time, higher UUID -> 4th
                new AllotmentOrder.Entry(a2, 195, t1)     // tied 195, earlier submission -> 2nd
        );

        var slots = AllotmentOrder.rank(input, 2, 2);

        assertThat(slots).extracting(AllotmentOrder.Slot::applicationId)
                .containsExactly(a1, a2, a3, a4, a5);
        assertThat(slots).extracting(AllotmentOrder.Slot::rank)
                .containsExactly(1, 2, 3, 4, 5);
        assertThat(slots).extracting(AllotmentOrder.Slot::batchName)
                .containsExactly("STAR", "STAR", "REG-1", "REG-1", "REG-1");
    }

    @Test
    void runningTwiceOnSameDataGivesIdenticalOrder() {
        Instant base = Instant.parse("2026-12-21T08:00:00Z");
        List<AllotmentOrder.Entry> firstInput = List.of(
                new AllotmentOrder.Entry(UUID.fromString("00000000-0000-0000-0000-000000000010"), 180, base.plusSeconds(20)),
                new AllotmentOrder.Entry(UUID.fromString("00000000-0000-0000-0000-000000000011"), 215, base.plusSeconds(30)),
                new AllotmentOrder.Entry(UUID.fromString("00000000-0000-0000-0000-000000000012"), 180, base.plusSeconds(10)),
                new AllotmentOrder.Entry(UUID.fromString("00000000-0000-0000-0000-000000000013"), 160, base.plusSeconds(5)),
                new AllotmentOrder.Entry(UUID.fromString("00000000-0000-0000-0000-000000000014"), null, base)
        );
        List<AllotmentOrder.Entry> reversedInput = new ArrayList<>(firstInput);
        Collections.reverse(reversedInput);

        var run1 = AllotmentOrder.rank(firstInput, 60, 120);
        var run2 = AllotmentOrder.rank(reversedInput, 60, 120);

        assertThat(run2).isEqualTo(run1);
    }

    @Test
    void putsTopSixtyInStarAndSplitsRegularBatchesAt120() {
        Instant t = Instant.parse("2026-12-22T09:00:00Z");
        List<AllotmentOrder.Entry> entries = new ArrayList<>();
        for (int i = 0; i < 185; i++) {
            entries.add(new AllotmentOrder.Entry(UUID.randomUUID(), 240 - (i % 200), t.plusSeconds(i)));
        }
        entries.add(new AllotmentOrder.Entry(UUID.randomUUID(), null, t));

        var slots = AllotmentOrder.rank(entries, 60, 120);

        assertThat(slots.subList(0, 60)).allSatisfy(s -> assertThat(s.batchName()).isEqualTo("STAR"));
        assertThat(slots.subList(60, 180)).allSatisfy(s -> assertThat(s.batchName()).isEqualTo("REG-1"));
        assertThat(slots.subList(180, 185)).allSatisfy(s -> assertThat(s.batchName()).isEqualTo("REG-2"));
        assertThat(slots.get(185).batchName()).isEqualTo("REG-2");
    }
}
