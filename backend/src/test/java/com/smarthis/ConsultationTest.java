package com.smarthis;

import static org.assertj.core.api.Assertions.*;

import com.smarthis.common.BusinessException;
import com.smarthis.common.ConsultationContextController;
import com.smarthis.module.billing.BillingService;
import com.smarthis.module.doctor.DoctorService;
import com.smarthis.module.registration.RegistrationService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.DirtiesContext;

import java.util.List;
import java.util.concurrent.*;

@DirtiesContext
class ConsultationTest extends IntegrationTest {
    @Autowired RegistrationService registrations;
    @Autowired DoctorService doctors;
    @Autowired BillingService billing;
    @Autowired ConsultationContextController context;
    @Autowired org.springframework.jdbc.core.simple.JdbcClient db;

    @Test
    void legacyConsultationsAreRecoveredInOrderWithoutMixingRecords() {
        try {
            signIn("4", "CASHIER");
            long first = paid(2);
            long next = paid(3);
            db.sql(
                            "update registration set status='IN_CONSULT',"
                                + " consult_start=CURRENT_TIMESTAMP where id in (?, ?)")
                    .params(first, next)
                    .update();
            signIn("2", "DOCTOR");
            doctors.record(new DoctorService.Note(first, "主诉", null, "演示", null));
            var current = context.current().data();
            assertThat(current.id()).isEqualTo(first);
            assertThat(current.patientId()).isEqualTo(2);
            assertThat(current.record().diagnosis()).isEqualTo("演示");
            doctors.finish(first);
            var remaining = context.current().data();
            assertThat(remaining.id()).isEqualTo(next);
            assertThat(remaining.patientId()).isEqualTo(3);
            assertThat(remaining.record()).isNull();
            assertThat(remaining.allergyTags()).isEqualTo("磺胺类");
            doctors.finish(next);
            assertThat(context.current().data()).isNull();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private long call(long id, CountDownLatch ready, CountDownLatch start)
            throws InterruptedException {
        signIn("2", "DOCTOR");
        try {
            ready.countDown();
            assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
            return doctors.call(id).id;
        } catch (BusinessException e) {
            assertThat(e.code()).isEqualTo(409);
            return 0L;
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void signIn(String id, String role) {
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken(id, null, "ROLE_" + role));
    }

    private long paid(long patient) {
        var reg = registrations.book(patient, 1);
        var bill =
                billing.pending(patient).stream()
                        .filter(b -> b.regId.equals(reg.id) && "REG".equals(b.bizType))
                        .findFirst()
                        .orElseThrow();
        billing.pay(bill.id, new BillingService.Payment("MOCK_CASH"));
        return reg.id;
    }

    @Test
    void twoWindowsCannotReplaceAnUnfinishedConsultation() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            signIn("4", "CASHIER");
            var ids = List.of(paid(1), paid(2));
            var ready = new CountDownLatch(2);
            var start = new CountDownLatch(1);
            var results =
                    ids.stream().map(id -> pool.submit(() -> call(id, ready, start))).toList();
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            long a = results.get(0).get(15, TimeUnit.SECONDS);
            long b = results.get(1).get(15, TimeUnit.SECONDS);
            assertThat(List.of(a, b)).containsOnlyOnce(0L);

            signIn("2", "DOCTOR");
            long winner = a == 0 ? b : a;
            long waiting = a == 0 ? ids.getFirst() : ids.getLast();
            assertThat(doctors.queue()).extracting(r -> r.id).containsExactly(waiting);
            assertThatThrownBy(() -> doctors.call(waiting))
                    .isInstanceOfSatisfying(
                            BusinessException.class, e -> assertThat(e.code()).isEqualTo(409));
            doctors.finish(winner);
            assertThat(doctors.call(waiting).id).isEqualTo(waiting);
            assertThatThrownBy(
                            () ->
                                    doctors.record(
                                            new DoctorService.Note(winner, "旧", null, "旧", null)))
                    .isInstanceOfSatisfying(
                            BusinessException.class, e -> assertThat(e.code()).isEqualTo(409));
            doctors.finish(waiting);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
