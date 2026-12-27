package com.smarthis.module.scheduling;

import static org.assertj.core.api.Assertions.*;

import com.smarthis.IntegrationTest;
import com.smarthis.common.BusinessException;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.*;

class SchedulingTest extends IntegrationTest {
    @Autowired SchedulingService scheduling;
    @Autowired JdbcClient db;
    final List<String> codes = List.of("CT_CHEST", "US_ABD", "BLOOD_FAST", "ECG");

    @Test
    void fastingBeforeImaging() {
        var route = scheduling.optimize(codes, Map.of()).optimizedOrder();
        assertThat(route)
                .containsSubsequence("BLOOD_FAST", "US_ABD")
                .containsSubsequence("BLOOD_FAST", "CT_CHEST");
    }

    @Test
    void shortQueueFirst() {
        assertThat(scheduling.optimize(codes, Map.of()).optimizedOrder()).startsWith("ECG");
    }

    @Test
    void cycleRejected() {
        db.sql(
                        "insert into exam_dependency(before_exam_code,after_exam_code,reason)"
                                + " values('CT_CHEST','ECG','cycle')")
                .update();
        try {
            assertThatThrownBy(() -> scheduling.optimize(codes, Map.of()))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("环");
        } finally {
            db.sql("delete from exam_dependency where reason='cycle'").update();
        }
    }

    @Test
    void actualSavings() {
        var result = scheduling.optimize(codes, Map.of());
        assertThat(result.naiveOrder()).isEqualTo(codes);
        assertThat(result.optimizedMinutes()).isLessThanOrEqualTo(result.naiveMinutes());
        assertThat(result.savedMinutes())
                .isEqualTo(result.naiveMinutes() - result.optimizedMinutes())
                .isPositive();
        assertThat(result.steps().getLast().endOffsetMin()).isEqualTo(result.optimizedMinutes());
    }

    @Test
    void walkingAndGap() {
        var steps = scheduling.optimize(List.of("BLOOD_FAST", "US_ABD"), Map.of(4L, 0)).steps();
        assertThat(steps.getLast().walkMinutes()).isEqualTo(4);
        assertThat(steps.getLast().startOffsetMin())
                .isGreaterThanOrEqualTo(steps.getFirst().endOffsetMin() + 5);
    }

    @Test
    void overrideIsLocal() {
        assertThat(scheduling.optimize(codes, Map.of(6L, 90)).optimizedOrder())
                .startsWith("BLOOD_FAST");
        assertThat(scheduling.optimize(codes, Map.of()).optimizedOrder()).startsWith("ECG");
    }

    @Test
    void mandatoryGapCannotBeShortenedByAnEmptyQueue() {
        String changeGap =
                "update exam_dependency set min_gap_minutes=? where before_exam_code='BLOOD_FAST'"
                        + " and after_exam_code='US_ABD'";
        db.sql(changeGap).param(90).update();
        try {
            var steps = scheduling.optimize(List.of("BLOOD_FAST", "US_ABD"), Map.of(4L, 0)).steps();
            assertThat(steps.getLast().startOffsetMin() - steps.getFirst().endOffsetMin())
                    .isEqualTo(90);
        } finally {
            db.sql(changeGap).param(5).update();
        }
    }

    @Test
    void everyLegalSeedOrderIsAnUpperBound() {
        for (var order :
                List.of(
                        List.of("BLOOD_FAST", "ECG", "CT_CHEST", "US_ABD"),
                        List.of("BLOOD_FAST", "ECG", "US_ABD", "CT_CHEST"),
                        List.of("BLOOD_FAST", "US_ABD", "ECG", "CT_CHEST"),
                        List.of("ECG", "BLOOD_FAST", "US_ABD", "CT_CHEST"),
                        List.of("ECG", "BLOOD_FAST", "CT_CHEST", "US_ABD"))) {
            var route = scheduling.optimize(order, Map.of());
            assertThat(route.optimizedMinutes()).isLessThanOrEqualTo(route.naiveMinutes());
        }
    }

    @Test
    void invalidCodes() {
        assertThatThrownBy(() -> scheduling.optimize(List.of("unknown"), Map.of()))
                .isInstanceOf(BusinessException.class);
    }
}
