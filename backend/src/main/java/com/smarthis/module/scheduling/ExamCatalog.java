package com.smarthis.module.scheduling;

import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;

/** 增量填充实训目录。价格、准备时间和检查耗时均为课程演示参数。 */
public final class ExamCatalog {
    private ExamCatalog() {}

    private static void column(JdbcClient db, String table, String column, String definition) {
        boolean exists =
                db.sql("select * from " + table + " where 1=0")
                        .query(
                                (ResultSetExtractor<Boolean>)
                                        rs -> {
                                            var meta = rs.getMetaData();
                                            for (int i = 1; i <= meta.getColumnCount(); i++)
                                                if (meta.getColumnName(i).equalsIgnoreCase(column))
                                                    return true;
                                            return false;
                                        });
        if (!exists)
            db.sql("alter table " + table + " add column " + column + " " + definition).update();
    }

    public static void install(JdbcClient db) {
        column(db, "sys_user", "duty_date", "date");
        column(db, "department", "am_minutes", "int not null default 180");
        column(db, "department", "pm_minutes", "int not null default 180");
        column(db, "department", "return_percent", "int not null default 10");
        column(db, "prescription", "dose_count", "int");
        column(db, "prescription", "preparation", "varchar(200)");
        column(db, "exam_order", "appointment_date", "date");
        column(db, "exam_order", "refund_amount", "decimal(10,2)");
        column(db, "exam_order", "refund_reason", "varchar(200)");
        column(db, "exam_order", "refunded_at", "datetime");
        column(db, "exam_order", "refunded_by", "bigint");
        column(db, "exam_schedule_plan", "handover_from", "bigint");
        column(db, "exam_schedule_plan", "handover_at", "datetime");
        db.sql(
                        """
create table if not exists drug_batch (
 id bigint auto_increment primary key, drug_id bigint not null, batch_no varchar(48) not null,
 expires_on date not null, remaining int not null, unique(drug_id,batch_no)
)
""")
                .update();
        column(db, "exam_item", "category", "varchar(32) not null default '其他检查'");
        column(db, "exam_schedule_plan", "order_price", "decimal(10,2)");
        column(db, "prescription", "pharmacy_type", "varchar(8) not null default 'WEST'");
        column(db, "drug", "pharmacy_type", "varchar(8) not null default 'WEST'");
        column(db, "exam_schedule_plan", "input_order", "int");
        column(db, "exam_schedule_plan", "finished_at", "datetime");
        column(db, "exam_schedule_plan", "technician_id", "bigint");
        column(db, "exam_schedule_plan", "arrived_at", "datetime");
        column(db, "exam_schedule_plan", "missed_at", "datetime");
        column(db, "exam_schedule_plan", "call_round", "int not null default 0");
        column(db, "exam_schedule_plan", "called_at", "datetime");
        column(db, "exam_schedule_plan", "report_text", "varchar(2000)");
        column(db, "prescription", "reviewed_by", "bigint");
        column(db, "prescription", "reviewed_at", "datetime");
        column(db, "prescription", "review_note", "varchar(500)");
        column(db, "prescription", "replaces_id", "bigint");
        var rows =
                """
血液检验 LAB_FAST BLOOD_FAST 血常规 肝功能检查 肾功能检查 空腹血糖 血脂检查 糖化血红蛋白 电解质检查 凝血功能检查 甲状腺功能检查
体液及其他检验 LAB_FAST LAB 尿常规 尿沉渣检查 尿微量白蛋白 粪便常规 粪便隐血检查
超声检查 US_ABD US_ABD 心脏彩超 甲状腺彩超 乳腺彩超 泌尿系彩超 颈动脉彩超 下肢静脉彩超 盆腔彩超 浅表软组织超声
计算机断层扫描 CT_ROOM CT_CHEST 头颅平扫 鼻窦平扫 颈椎平扫 腰椎平扫 腹部平扫 盆腔平扫
磁共振检查 MRI_ROOM MRI_HEAD 颈椎磁共振平扫 腰椎磁共振平扫 膝关节磁共振平扫 肩关节磁共振平扫
放射检查 RADIOLOGY XR_CHEST 颈椎正侧位片 腰椎正侧位片 骨盆正位片 膝关节正侧位片 手部正斜位片
心电及心功能 ECG_ROOM ECG 动态心电图 动态血压监测 运动心电图 心率变异性分析
内镜检查 ENDOSCOPY END 胃镜检查 肠镜检查 鼻内镜检查 电子喉镜检查
专科检查 SPECIAL_TEST SPEC 肺功能检查 视力检查 眼压检查 眼底照相 视野检查 纯音测听 声导抗检查 嗅觉检查 色觉检查
""";
        for (String row : rows.lines().toList()) {
            String[] a = row.split(" ");
            db.sql("update exam_item set category=? where exam_code=? and category='其他检查'")
                    .params(a[0], a[2])
                    .update();
            for (int i = 3; i < a.length; i++) {
                var name = a[1].equals("CT_ROOM") ? a[i].replace("平扫", "CT平扫") : a[i];
                var code = a[2] + "_" + (i - 2);
                int time =
                        switch (a[1]) {
                            case "ENDOSCOPY" -> 20;
                            case "MRI_ROOM" -> 25;
                            case "US_ABD" -> 10;
                            case "LAB_FAST" -> 4;
                            case "RADIOLOGY" -> 5;
                            default -> 8;
                        };
                boolean fasting = List.of("空腹血糖", "胃镜检查").contains(name);
                db.sql(
                                """
insert into exam_item(exam_code,name,category,dept_id,duration_minutes,prep_minutes,requires_fasting,price)
select ?,?,?,id,?,?,?,? from department where code=? and dept_type='EXAM'
and not exists(select 1 from exam_item where exam_code=? or name=?)
""")
                        .params(
                                code,
                                name,
                                a[0],
                                time,
                                fasting ? 5 : 0,
                                fasting,
                                new java.math.BigDecimal(time * 8 + i),
                                a[1],
                                code,
                                name)
                        .update();
            }
        }
    }
}
