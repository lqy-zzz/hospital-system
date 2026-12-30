package com.smarthis.module.scheduling;

import static com.smarthis.common.BusinessException.*;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;

public final class ExamStaff {
    private ExamStaff() {}

    public static List<Long> onDuty(JdbcClient db, long room) {
        require(
                db.sql(
                                "select id from department where id=? and enabled=1 and"
                                        + " dept_type='EXAM' for update")
                        .param(room)
                        .query(Long.class)
                        .optional()
                        .isPresent(),
                409,
                "检查室已暂停服务");
        return db.sql(
                        """
select id from sys_user where dept_id=? and role='TECH' and enabled=1 and pending_review=0
and on_duty_status='ON_DUTY' and duty_date=current_date order by id for update
""")
                .param(room)
                .query(Long.class)
                .list();
    }

    public static void leave(JdbcClient db, long room, long user) {
        var available = onDuty(db, room);
        require(
                db.sql(
                                "select id from exam_schedule_plan where dept_id=? and"
                                        + " technician_id=? and status='CALLED' for update")
                        .params(room, user)
                        .query(Long.class)
                        .list()
                        .isEmpty(),
                409,
                "还有本人已叫号的检查，请先完成或交接");
        if (available.contains(user) && available.size() == 1)
            require(
                    db.sql("select s.id " + ExamQueues.PAID + " and s.dept_id=? for update")
                            .param(room)
                            .query(Long.class)
                            .list()
                            .isEmpty(),
                    409,
                    "仍有已缴费项目，须由同室同事上班接替，或完成检查、办理改约或退费");
    }

    public static void requireStaff(JdbcClient db, long order) {
        var rooms =
                db.sql(
                                "select distinct dept_id from exam_schedule_plan where"
                                        + " exam_order_id=? and status='PENDING' order by dept_id")
                        .param(order)
                        .query(Long.class)
                        .list();
        for (long room : rooms) require(!onDuty(db, room).isEmpty(), 409, "检查室当前无人值班，请稍后缴费或联系窗口");
    }
}
