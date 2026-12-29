package com.smarthis.common;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarthis.module.auth.*;

import org.springframework.boot.*;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("!team & (dev | test)")
public class DataInitializer implements ApplicationRunner {
    private final SysUserMapper users;
    private final BCryptPasswordEncoder passwords;

    public DataInitializer(SysUserMapper users, BCryptPasswordEncoder passwords) {
        this.users = users;
        this.passwords = passwords;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        ensure(1, "admin", "系统管理员", "ADMIN", null);
        ensure(2, "dr_zhang", "张明远医生", "DOCTOR", 1L);
        ensure(3, "dr_li", "李清岚医生", "DOCTOR", 2L);
        ensure(4, "cashier1", "王慧收费员", "CASHIER", 8L);
        ensure(5, "pharm1", "陈安药师", "PHARMACIST", 7L);
        ensure(6, "patient1", "赵测试", "PATIENT", null);
    }

    private void ensure(long seedId, String username, String name, String role, Long dept) {
        var user = users.selectOne(new QueryWrapper<SysUser>().eq("username", username));
        if (user == null) {
            user = new SysUser();
            // 恢复缺失的种子账号时保留排班和患者档案的关联。
            if (users.selectById(seedId) == null) user.id = seedId;
            user.username = username;
            user.realName = name;
            user.role = role;
            user.deptId = dept;
            user.onDutyStatus = role.equals("PATIENT") ? "OFF_DUTY" : "ON_DUTY";
            user.passwordHash = passwords.encode("123456");
            users.insert(user);
        } else if (user.passwordHash.contains("DEMO_PLACEHOLDER")) {
            user.passwordHash = passwords.encode("123456");
            users.updateById(user);
        }
    }
}
