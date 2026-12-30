package com.smarthis;

import static org.assertj.core.api.Assertions.*;

import com.smarthis.common.BusinessException;
import com.smarthis.common.ConsultationContextController;
import com.smarthis.module.billing.BillingService;
import com.smarthis.module.doctor.DoctorService;
import com.smarthis.module.registration.RegistrationService;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.DirtiesContext;

import java.util.List;
import java.util.concurrent.*;

@DirtiesContext
class CrossClinicTest extends IntegrationTest {
    @Autowired RegistrationService registrations;
    @Autowired DoctorService doctors;
    @Autowired BillingService billing;
    @Autowired ConsultationContextController context;
    @Autowired org.springframework.jdbc.core.simple.JdbcClient db;

    @BeforeEach
    void desk() {
        signIn("4", "CASHIER");
    }

    @AfterEach
    void logout() {
        SecurityContextHolder.clearContext();
    }

    private void signIn(String id, String role) {
        SecurityContextHolder.getContext()
                .setAuthentication(new TestingAuthenticationToken(id, null, "ROLE_" + role));
    }

    private long paid(long patient, long slot) {
        var reg = registrations.book(patient, slot);
        var bill =
                billing.pending(patient).stream()
                        .filter(b -> b.regId.equals(reg.id))
                        .findFirst()
                        .orElseThrow();
        billing.pay(bill.id, new BillingService.Payment("MOCK_CASH"));
        return reg.id;
    }

    private long race(CountDownLatch ready, CountDownLatch go, String actor, Callable<Long> task)
            throws Exception {
        try {
            signIn(actor, actor.equals("4") ? "CASHIER" : "DOCTOR");
            ready.countDown();
            assertThat(go.await(10, TimeUnit.SECONDS)).isTrue();
            return task.call();
        } catch (BusinessException ex) {
            assertThat(ex.code()).isEqualTo(409);
            if (actor.equals("4"))
                assertThat(ex.getMessage()).isEqualTo("该患者在本日此时段已有有效挂号，请先完成就诊或退号");
            return 0;
        } finally {
            logout();
        }
    }

    private List<Long> parallel(String first, Callable<Long> a, String second, Callable<Long> b)
            throws Exception {
        var ready = new CountDownLatch(2);
        var go = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var x = pool.submit(() -> race(ready, go, first, a));
            var y = pool.submit(() -> race(ready, go, second, b));
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            return List.of(x.get(15, TimeUnit.SECONDS), y.get(15, TimeUnit.SECONDS));
        }
    }

    @Test
    void twoDepartmentsSeeOnlyTheirOwnPatients() throws Exception {
        long a = paid(1, 2), b = paid(2, 4);
        signIn("2", "DOCTOR");
        assertThat(doctors.queue()).extracting(r -> r.id).containsExactly(a);
        assertThatThrownBy(() -> doctors.call(b))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.code()).isEqualTo(409));
        signIn("3", "DOCTOR");
        assertThat(doctors.queue()).extracting(r -> r.id).containsExactly(b);
        assertThatThrownBy(() -> doctors.call(a)).isInstanceOf(BusinessException.class);
        assertThat(parallel("2", () -> doctors.call(a).id, "3", () -> doctors.call(b).id))
                .containsExactly(a, b);
        assertThat(context.current().data().patientId()).isEqualTo(2);
        doctors.finish(b);
        signIn("2", "DOCTOR");
        assertThat(context.current().data().patientId()).isOne();
        doctors.finish(a);
    }

    @Test
    void patientCannotBeCalledByTwoDoctorsAcrossPeriods() throws Exception {
        long a = paid(3, 1), b = paid(3, 4);
        var result = parallel("2", () -> doctors.call(a).id, "3", () -> doctors.call(b).id);
        assertThat(result).containsOnlyOnce(0L);
        boolean first = result.get(0) != 0;
        signIn(first ? "2" : "3", "DOCTOR");
        doctors.finish(first ? a : b);
        signIn(first ? "3" : "2", "DOCTOR");
        doctors.call(first ? b : a);
        doctors.finish(first ? b : a);
    }

    @Test
    void simultaneousMorningBookingsTakeOnlyOneSlotAndCanBeRebookedAfterCancellation()
            throws Exception {
        int before = remaining();
        var result =
                parallel(
                        "4",
                        () -> registrations.book(2, 1).id,
                        "4",
                        () -> registrations.book(2, 3).id);
        assertThat(result).containsOnlyOnce(0L);
        assertThat(remaining()).isEqualTo(before - 1);
        long winner = result.get(0) + result.get(1);
        assertThat(billing.pending(2L).stream().filter(b -> b.regId.equals(winner))).hasSize(1);
        registrations.cancel(winner);
        assertThat(remaining()).isEqualTo(before);
        long next = paid(2, 1);
        signIn("2", "DOCTOR");
        doctors.call(next);
        signIn("4", "CASHIER");
        assertThatThrownBy(() -> registrations.book(2, 3))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("本日此时段");
        signIn("2", "DOCTOR");
        doctors.finish(next);
        signIn("4", "CASHIER");
        registrations.cancel(registrations.book(2, 3).id);
    }

    private int remaining() {
        return db.sql("select sum(remain_quota) from doctor_schedule where id in (1,3)")
                .query(Integer.class)
                .single();
    }
}
