package com.smarthis.module.patient;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 修复旧实训库中账号删除后残留的账单和未结束的接诊。 */
@Component
@Profile("team")
public class DeletedPatientCleanup {
    // 按原账号判断。窗口档案、暂时停用的账号以及同手机号的新账号均不匹配。
    public static final String REMOVED_PROFILE_IDS =
            """
            select p.id from patient_profile p join sys_user u on u.id=p.user_id
            where u.role='PATIENT' and u.enabled=0 and u.pending_review=0
            and u.username like 'deleted-%' and u.password_hash='!'
            """;

    private final JdbcClient db;

    public DeletedPatientCleanup(JdbcClient db) {
        this.db = db;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional(rollbackFor = Exception.class)
    public void reconcile() {
        db.sql("delete from billing_record where patient_id in (" + REMOVED_PROFILE_IDS + ")")
                .update();
        // 已开始接诊的号源已消耗，不回补余号，也不修改完诊记录。
        db.sql(
                        """
                        update registration set status='CANCELLED'
                        where status in ('IN_CONSULT','WAIT_EXAM','RETURN_WAIT') and patient_id in (
                        """
                                + REMOVED_PROFILE_IDS
                                + ")")
                .update();
    }
}
