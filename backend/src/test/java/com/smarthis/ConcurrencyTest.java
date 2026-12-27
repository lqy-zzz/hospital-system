package com.smarthis;

import static org.assertj.core.api.Assertions.*;

import com.smarthis.common.BusinessException;
import com.smarthis.module.pharmacy.PharmacyService;
import com.smarthis.module.registration.RegistrationService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.DirtiesContext;

import java.util.*;
import java.util.concurrent.*;

@DirtiesContext
class ConcurrencyTest extends IntegrationTest {
    @Autowired JdbcClient db;
    @Autowired RegistrationService registrations;
    @Autowired PharmacyService pharmacy;

    private int race(int count, Runnable action) throws Exception {
        var ready = new CountDownLatch(count);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(count)) {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                results.add(
                        pool.submit(
                                () -> {
                                    ready.countDown();
                                    assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                                    try {
                                        action.run();
                                        return 1;
                                    } catch (BusinessException e) {
                                        assertThat(e.code()).isEqualTo(409);
                                        return 0;
                                    }
                                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            int success = 0;
            for (var result : results) success += result.get(20, TimeUnit.SECONDS);
            return success;
        }
    }

    @Test
    void fiftyRequestsOneSlot() throws Exception {
        assertThat(race(50, () -> registrations.book(1, 3))).isOne();
        assertThat(
                        db.sql("select remain_quota from doctor_schedule where id=3")
                                .query(Integer.class)
                                .single())
                .isZero();
        assertThat(
                        db.sql("select count(*) from registration where schedule_id=3")
                                .query(Integer.class)
                                .single())
                .isOne();
        assertThat(
                        db.sql("select count(*) from billing_record where biz_type='REG'")
                                .query(Integer.class)
                                .single())
                .isOne();
    }

    @Test
    void simultaneousDispenseOfSamePaidPrescriptionOnlyChargesStockOnce() throws Exception {
        db.sql(
                        """
insert into prescription (rx_no,reg_id,patient_id,doctor_id,total_amount,status)
values ('RX-RACE',1,1,2,26.00,'PAID')
""")
                .update();
        long rxId =
                db.sql("select id from prescription where rx_no='RX-RACE'")
                        .query(Long.class)
                        .single();
        db.sql(
                        """
insert into prescription_item (prescription_id,drug_id,drug_name,qty,unit_price,dosage_usage,subtotal)
select ?,id,name,1,price,'演示',price from drug where id=2
""")
                .param(rxId)
                .update();
        int initial = db.sql("select stock_qty from drug where id=2").query(Integer.class).single();
        int successes =
                race(
                        20,
                        () -> {
                            var auth = new TestingAuthenticationToken("5", null, "ROLE_PHARMACIST");
                            SecurityContextHolder.getContext().setAuthentication(auth);
                            try {
                                pharmacy.dispense(rxId);
                            } finally {
                                SecurityContextHolder.clearContext();
                            }
                        });
        assertThat(successes).isOne();
        assertThat(db.sql("select stock_qty from drug where id=2").query(Integer.class).single())
                .isEqualTo(initial - 1);
        assertThat(
                        db.sql("select status from prescription where id=?")
                                .param(rxId)
                                .query(String.class)
                                .single())
                .isEqualTo("DISPENSED");
    }

    @Test
    void twentyRequestsThreeBoxes() throws Exception {
        assertThat(race(20, () -> pharmacy.deduct(7, 1))).isEqualTo(3);
        assertThat(db.sql("select stock_qty from drug where id=7").query(Integer.class).single())
                .isZero();
        assertThat(db.sql("select version from drug where id=7").query(Integer.class).single())
                .isEqualTo(3);
    }
}
