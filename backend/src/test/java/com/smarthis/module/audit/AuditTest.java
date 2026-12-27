package com.smarthis.module.audit;

import static org.assertj.core.api.Assertions.*;

import com.smarthis.IntegrationTest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.*;

class AuditTest extends IntegrationTest {
    @Autowired AuditService audit;

    private AuditService.Report check(long patient, long... drugs) {
        return audit.check(
                patient,
                Arrays.stream(drugs).mapToObj(id -> new AuditService.Item(id, 1)).toList());
    }

    @Test
    void penicillinAllergy() {
        var report = check(1, 1);
        assertThat(report.status()).isEqualTo("BLOCK");
        assertThat(report.hits()).extracting("ruleType").containsExactly("ALLERGY");
        assertThat(report.elapsedMs()).isNotNegative();
    }

    @Test
    void interactionInEitherOrder() {
        assertThat(check(2, 5, 4).status()).isEqualTo("BLOCK");
        assertThat(check(2, 4, 5).hits()).extracting("ruleType").containsExactly("INTERACTION");
    }

    @Test
    void duplicateCategory() {
        var report = check(2, 6, 7);
        assertThat(report.status()).isEqualTo("WARN");
        assertThat(report.hits()).extracting("ruleType").containsExactly("DUPLICATE");
    }

    @Test
    void overdose() {
        var report = audit.check(2, List.of(new AuditService.Item(7L, 3)));
        assertThat(report.status()).isEqualTo("WARN");
        assertThat(report.hits()).extracting("ruleType").containsExactly("OVERDOSE");
    }

    @Test
    void splitRowsCannotEvadeLimit() {
        assertThat(check(2, 7, 7, 7).hits()).extracting("ruleType").contains("OVERDOSE");
    }

    @Test
    void safePrescription() {
        assertThat(check(2, 1).status()).isEqualTo("PASS");
        assertThat(check(2, 7, 7).hits()).isEmpty();
    }

    @Test
    void blockTakesPrecedence() {
        assertThat(check(1, 6, 7, 1).status()).isEqualTo("BLOCK");
    }
}
