package com.smarthis.module.resource;

import static com.smarthis.common.BusinessException.require;

import com.smarthis.common.Actor;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.Objects;

/** 门诊工作范围。医生由服务器确定所属门诊，筛选不能替代业务权限校验。 */
public final class ClinicScope {
    private ClinicScope() {}

    public static Long resolve(JdbcClient db, Long requested) {
        if (Actor.is("DOCTOR")) {
            var own =
                    db.sql(
                                    """
select d.id from sys_user u join department d on d.id=u.dept_id
where u.id=? and u.role='DOCTOR' and u.enabled=1 and u.pending_review=0
and d.enabled=1 and d.dept_type='OUTPATIENT'
""")
                            .param(Actor.id())
                            .query(Long.class)
                            .optional()
                            .orElse(null);
            require(
                    own != null && (requested == null || Objects.equals(own, requested)),
                    403,
                    "仅可查看本人所属门诊");
            return own;
        }
        if (requested == null) return null;
        require(Actor.is("ADMIN") || Actor.is("CASHIER"), 403, "当前角色不能切换门诊科室");
        require(
                requested > 0
                        && db.sql(
                                        "select id from department where id=? and"
                                                + " dept_type='OUTPATIENT' and enabled=1")
                                .param(requested)
                                .query(Long.class)
                                .optional()
                                .isPresent(),
                400,
                "请选择已启用的门诊科室");
        return requested;
    }
}
