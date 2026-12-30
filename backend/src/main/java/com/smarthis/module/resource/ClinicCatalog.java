package com.smarthis.module.resource;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 在建表和初始配置之后升级存量库。保留编号、人员、队列和管理员自定义设置。 */
@Component
@EnableScheduling
public class ClinicCatalog {
    private final JdbcClient db;
    private final RosterService roster;

    public ClinicCatalog(JdbcClient db, RosterService roster) {
        this.db = db;
        this.roster = roster;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional(rollbackFor = Exception.class)
    public void upgrade() {
        if (!exists("GENERAL")) {
            rename("INTERNAL", "呼吸与全科门诊", "呼吸内科");
            rename("CARDIO", "心内科门诊", "心血管内科");
            rename("LAB_FAST", "空腹检验科", "检验科");
            rename("US_ABD", "腹部B超室", "B超室");
            rename("CT_ROOM", "影像CT室", "CT室");
            rename("PHARMACY", "门诊西药房", "西药房");
        }
        clinic("GENERAL", "全科门诊", 1, 1, 10);
        clinic("PEDIATRICS", "儿科门诊", 1, 3, 12);
        clinic("EMERGENCY", "急诊科", 1, 6, 15);
        clinic("DERM", "皮肤科门诊", 1, 7, 10);
        clinic("GASTRO", "消化内科", 2, 4, 12);
        clinic("NEURO", "神经内科", 2, 7, 15);
        clinic("SURGERY", "普通外科", 3, 1, 12);
        clinic("ORTHO", "骨科", 3, 3, 15);
        clinic("UROLOGY", "泌尿外科", 3, 5, 12);
        clinic("OBGYN", "妇产科", 3, 7, 15);
        clinic("EYE", "眼科", 4, 1, 10);
        clinic("ENT", "耳鼻喉科", 4, 3, 10);
        clinic("DENTAL", "口腔科", 4, 5, 20);
        clinic("TCM", "中医科", 4, 7, 15);
        add("TCM_PHARMACY", "中药房", "PHARMACY", 1, 9, 6);
        add("MRI_ROOM", "核磁共振室", "EXAM", 2, 9, 25);
        add("RADIOLOGY", "放射科", "EXAM", 1, 10, 5);
        db.sql(
                        """
                        insert into exam_item(exam_code,name,dept_id,duration_minutes,price)
                        select 'MRI_HEAD','头颅磁共振平扫',id,25,480.00 from department
                        where code='MRI_ROOM' and dept_type='EXAM'
                        and not exists(select 1 from exam_item where exam_code='MRI_HEAD')
                        """)
                .update();
        db.sql(
                        """
update exam_item set dept_id=(select id from department where code='RADIOLOGY')
where exam_code='XR_CHEST' and not exists(select 1 from department where code='ENDOSCOPY') and dept_id=(select id from department where code='CT_ROOM')
and exists(select 1 from department where code='RADIOLOGY' and dept_type='EXAM')
""")
                .update();
        add("ENDOSCOPY", "内镜中心", "EXAM", 3, 6, 20);
        add("SPECIAL_TEST", "专科检查室", "EXAM", 4, 6, 10);
        com.smarthis.module.scheduling.ExamCatalog.install(db);
        com.smarthis.module.pharmacy.HerbCatalog.install(db);
        roster.fill();
    }

    @Scheduled(cron = "0 0 0 * * *")
    public void nextDay() {
        roster.fill();
    }

    private boolean exists(String code) {
        return db.sql("select id from department where code=?")
                .param(code)
                .query(Long.class)
                .optional()
                .isPresent();
    }

    private void rename(String code, String original, String name) {
        if (db.sql("select count(*) from department where name=?")
                        .param(name)
                        .query(Integer.class)
                        .single()
                == 0)
            db.sql("update department set name=? where code=? and name=?")
                    .params(name, code, original)
                    .update();
    }

    private void clinic(String code, String name, int floor, int zone, int minutes) {
        add(code, name, "OUTPATIENT", floor, zone, minutes);
    }

    private void add(String code, String name, String type, int floor, int zone, int minutes) {
        if (db.sql("select count(*) from department where code=? or name=?")
                        .params(code, name)
                        .query(Integer.class)
                        .single()
                == 0)
            db.sql(
                            """
insert into department(code,name,dept_type,floor_no,zone_index,avg_service_minutes)
values(?,?,?,?,?,?)
""")
                    .params(code, name, type, floor, zone, minutes)
                    .update();
    }
}
