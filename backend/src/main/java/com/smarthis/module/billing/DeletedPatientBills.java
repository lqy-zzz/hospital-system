package com.smarthis.module.billing;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 仅清理团队实训库中旧版删除账号留下的账单。未绑定账号的窗口档案和普通停用账号不在范围内。 */
@Component
@Profile("team")
public class DeletedPatientBills {
    private final JdbcClient db;

    public DeletedPatientBills(JdbcClient db) {
        this.db = db;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional(rollbackFor = Exception.class)
    public void reconcile() {
        db.sql(
                        """
                        delete from billing_record where patient_id in (
                            select p.id from patient_profile p join sys_user u on u.id=p.user_id
                            where u.role='PATIENT' and u.enabled=0 and u.pending_review=0
                            and u.username like 'deleted-%' and u.password_hash='!'
                        )
                        """)
                .update();
    }
}
