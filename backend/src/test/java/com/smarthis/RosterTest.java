package com.smarthis;

import static org.assertj.core.api.Assertions.*;

import com.smarthis.module.resource.ClinicCatalog;
import com.smarthis.module.resource.RosterService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;

import java.time.LocalDate;
import java.util.concurrent.*;

@DirtiesContext
class RosterTest extends IntegrationTest {
    @Autowired JdbcClient db;
    @Autowired ClinicCatalog catalog;
    @Autowired RosterService roster;

    @Test
    void catalogIsIdempotentAndKeepsOverrides() {
        db.sql("update department set name='自定义口腔', enabled=0 where code='DENTAL'").update();
        catalog.upgrade();
        assertThat(db.sql("select count(*) from department").query(Integer.class).single())
                .isEqualTo(27);
        assertThat(
                        db.sql("select count(*) from department where dept_type='OUTPATIENT'")
                                .query(Integer.class)
                                .single())
                .isEqualTo(16);
        assertThat(
                        db.sql("select name from department where code='DENTAL' and enabled=0")
                                .query(String.class)
                                .single())
                .isEqualTo("自定义口腔");
        assertThat(
                        db.sql(
                                        """
select distinct d.code from exam_item e join department d on d.id=e.dept_id
where d.dept_type='EXAM'
""")
                                .query(String.class)
                                .list())
                .containsExactlyInAnyOrder(
                        "LAB_FAST",
                        "US_ABD",
                        "CT_ROOM",
                        "ECG_ROOM",
                        "MRI_ROOM",
                        "RADIOLOGY",
                        "ENDOSCOPY",
                        "SPECIAL_TEST");
        assertThat(
                        db.sql("select remain_quota from doctor_schedule where id=3")
                                .query(Integer.class)
                                .single())
                .isOne();
    }

    @Test
    void concurrentRunsBalanceShiftsAndRespectRestDaysAndManualSlots() throws Exception {
        var first = LocalDate.now().plusDays(30);
        long dept = db.sql("select id from department where code='EYE'").query(Long.class).single();
        db.sql("update sys_user set dept_id=? where id in (2,3)").param(dept).update();
        db.sql(
                        """
insert into doctor_schedule(doctor_id,dept_id,work_date,time_slot,total_quota,remain_quota,status)
values (2,?,?,'NIGHT',7,3,'CLOSED')
""")
                .params(dept, first.plusDays(6))
                .update();
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> run =
                    () -> {
                        start.await();
                        return roster.fill(dept, first);
                    };
            var a = pool.submit(run);
            var b = pool.submit(run);
            start.countDown();
            assertThat(a.get(15, TimeUnit.SECONDS) + b.get(15, TimeUnit.SECONDS)).isEqualTo(9);
        }
        assertThat(roster.fill(dept, first)).isZero();
        for (int day = 1; day < 12; day++) roster.fill(dept, first.plusDays(day));
        for (int day = 0; day < 12; day++) {
            assertThat(
                            db.sql(
                                            """
select count(*) from doctor_schedule where dept_id=? and work_date between ? and ?
group by doctor_id
""")
                                    .params(dept, first.plusDays(day), first.plusDays(day + 6))
                                    .query(Integer.class)
                                    .list())
                    .containsExactly(5, 5);
        }
        assertThat(
                        db.sql(
                                        """
select work_date from doctor_schedule where dept_id=? and status='OPEN'
group by work_date,time_slot having count(*)>1
""")
                                .param(dept)
                                .query(LocalDate.class)
                                .list())
                .isEmpty();
        assertThat(
                        db.sql(
                                        "select remain_quota from doctor_schedule where dept_id=?"
                                                + " and status='CLOSED'")
                                .param(dept)
                                .query(Integer.class)
                                .single())
                .isEqualTo(3);
        assertThat(
                        db.sql(
                                        "select distinct total_quota from doctor_schedule where"
                                                + " dept_id=? and status='OPEN'")
                                .param(dept)
                                .query(Integer.class)
                                .single())
                .isEqualTo(16);
    }

    @Test
    void personalDurationAndShiftEnd() {
        var samples = new java.util.IntSummaryStatistics();
        samples.accept(15);
        samples.accept(15);
        assertThat(com.smarthis.module.resource.RosterService.capacity(180, 10, 10, samples))
                .isEqualTo(16);
        samples.accept(15);
        assertThat(com.smarthis.module.resource.RosterService.capacity(180, 10, 10, samples))
                .isEqualTo(10);
        assertThat(com.smarthis.module.resource.RosterService.capacity(240, 0, 10, samples))
                .isEqualTo(16);
        var day = LocalDate.now();
        var end = com.smarthis.module.resource.ClinicHours.end("AM", 180, 180);
        assertThat(com.smarthis.module.resource.ClinicHours.expired(day, end, day.atTime(10, 59)))
                .isFalse();
        assertThat(com.smarthis.module.resource.ClinicHours.expired(day, end, day.atTime(11, 0)))
                .isTrue();
    }
}
