package com.smarthis.module.resource;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.time.*;

@Component
public class ClinicHours {
    private final JdbcClient db;
    private final String testTime;

    public ClinicHours(JdbcClient db, @Value("${smarthis.booking-clock:}") String testTime) {
        this.db = db;
        this.testTime = testTime;
    }

    public static LocalTime end(String slot, int am, int pm) {
        return switch (slot) {
            case "AM" -> LocalTime.of(8, 0).plusMinutes(am);
            case "PM" -> LocalTime.of(14, 0).plusMinutes(pm);
            default -> LocalTime.of(21, 0);
        };
    }

    public static boolean expired(LocalDate date, LocalTime end, LocalDateTime now) {
        return !now.isBefore(date.atTime(end));
    }

    public LocalDateTime now() {
        return testTime.isBlank()
                ? LocalDateTime.now()
                : LocalDate.now().atTime(LocalTime.parse(testTime));
    }

    public void check(long scheduleId) {
        var available =
                db.sql(
                                """
select s.work_date,s.time_slot,d.am_minutes,d.pm_minutes from doctor_schedule s
join department d on d.id=s.dept_id where s.id=?
""")
                        .param(scheduleId)
                        .query(
                                (rs, i) ->
                                        !expired(
                                                rs.getDate(1).toLocalDate(),
                                                end(rs.getString(2), rs.getInt(3), rs.getInt(4)),
                                                now()))
                        .optional();
        com.smarthis.common.BusinessException.require(
                available.orElse(false), 409, "该班次已结束，请选择其他班次");
    }
}
