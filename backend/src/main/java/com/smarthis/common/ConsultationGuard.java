package com.smarthis.common;

import com.smarthis.module.doctor.DoctorService;

import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.aop.support.StaticMethodMatcherPointcutAdvisor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Role;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.lang.reflect.Method;

/** 同一医生的两个窗口可能叫不同的挂号，仅锁挂号行无法互斥。 */
@Component
@Role(BeanDefinition.ROLE_INFRASTRUCTURE)
final class ConsultationGuard extends StaticMethodMatcherPointcutAdvisor {
    ConsultationGuard(ObjectProvider<JdbcClient> db, ObjectProvider<TransactionTemplate> tx) {
        // 延迟取得事务组件，避免注册 Advisor 时提前创建数据源。
        super(
                (MethodInterceptor)
                        call ->
                                tx.getObject()
                                        .execute(status -> guardedCall(db.getObject(), call)));
        setClassFilter(DoctorService.class::isAssignableFrom);
    }

    @Override
    public boolean matches(Method method, Class<?> targetClass) {
        return method.getName().equals("call")
                && method.getParameterCount() == 1
                && method.getParameterTypes()[0] == long.class;
    }

    private static Object guardedCall(JdbcClient db, MethodInvocation call) {
        long doctorId = Actor.id();
        var dept =
                db.sql(
                                "select dept_id from sys_user where id=? and role='DOCTOR' and"
                                    + " enabled=1 for update")
                        .param(doctorId)
                        .query(Long.class)
                        .optional();
        BusinessException.require(dept.isPresent(), 403, "医生未分配科室或已停用");
        boolean busy =
                db.sql(
                                """
                                select id from registration
                                where doctor_id=? and dept_id=? and status='IN_CONSULT' limit 1
                                """)
                        .params(doctorId, dept.get())
                        .query(Long.class)
                        .optional()
                        .isPresent();
        BusinessException.require(!busy, 409, "已有进行中的接诊，请刷新并先完成当前接诊");
        // 原 call 的 REQUIRED 事务加入当前事务，仍由医生模块检查付款、排班和在岗状态。
        try {
            return call.proceed();
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }
}
