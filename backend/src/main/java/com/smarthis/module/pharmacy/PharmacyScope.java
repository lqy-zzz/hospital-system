package com.smarthis.module.pharmacy;

import com.smarthis.common.Actor;
import com.smarthis.common.BusinessException;
import org.springframework.jdbc.core.simple.JdbcClient;

public final class PharmacyScope {
    private PharmacyScope() {}

    static String forActor(JdbcClient db) {
        if (!Actor.is("PHARMACIST")) return null;
        return db.sql("""
                select case d.code when 'TCM_PHARMACY' then 'TCM' else 'WEST' end
                from sys_user u join department d on d.id=u.dept_id
                where u.id=? and u.enabled=1 and u.pending_review=0
                and d.enabled=1 and d.dept_type='PHARMACY'
                """).param(Actor.id()).query(String.class).optional().orElseThrow(
                        () -> new BusinessException(403, "请联系管理员分配可用药房"));
    }

    public static boolean canPrescribeTcm(JdbcClient db) {
        return db.sql("""
                select u.id from sys_user u join department d on d.id=u.dept_id
                where u.id=? and d.code='TCM' and d.enabled=1 and u.enabled=1
                """).param(Actor.id()).query(Long.class).optional().isPresent();
    }

    static void requireAccess(String scope, String pharmacyType) {
        BusinessException.require(scope == null || scope.equals(pharmacyType),
                403, "仅可处理本药房的药品和处方");
    }
}
