package com.smarthis.module.auth;

import static com.smarthis.common.BusinessException.*;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarthis.common.*;
import com.smarthis.module.patient.*;

import jakarta.validation.constraints.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class AuthServiceImpl implements AuthService {
    private final SysUserMapper users;
    private final PatientProfileMapper patients;
    private final org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder passwords;
    private final JwtService jwt;

    public AuthServiceImpl(
            SysUserMapper users,
            PatientProfileMapper patients,
            org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder passwords,
            JwtService jwt) {
        this.users = users;
        this.patients = patients;
        this.passwords = passwords;
        this.jwt = jwt;
    }

    @Override
    public Login login(Credentials input) {
        checkPasswordLength(input.password());
        var user = users.selectOne(new QueryWrapper<SysUser>().eq("username", input.username()));
        require(
                user != null
                        && user.enabled
                        && passwords.matches(input.password(), user.passwordHash),
                401,
                "账号或密码错误");
        return new Login(jwt.issue(user), user, profileId(user));
    }

    @Override
    public SysUser me() {
        return found(users.selectById(Actor.id()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysUser register(Account input) {
        var user = create(input, "PATIENT");
        PatientProfile p = new PatientProfile();
        p.patientNo = Actor.number("P");
        p.userId = user.id;
        p.name = input.realName();
        p.gender = "OTHER";
        p.phone = input.phone();
        patients.insert(p);
        return user;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysUser add(Account input) {
        require(
                input.role() != null
                        && Set.of("DOCTOR", "CASHIER", "PHARMACIST").contains(input.role()),
                400,
                "无效的员工角色");
        return create(input, input.role());
    }

    @Override
    public Page list(int page, int size) {
        require(page > 0 && size > 0 && size <= 100, 400, "分页参数错误");
        return new Page(
                users.selectCount(null),
                users.selectList(
                        new QueryWrapper<SysUser>()
                                .orderByAsc("id")
                                .last("limit " + size + " offset " + (page - 1L) * size)));
    }

    private Long profileId(SysUser user) {
        if (!"PATIENT".equals(user.role)) return null;
        var profile = patients.selectOne(new QueryWrapper<PatientProfile>().eq("user_id", user.id));
        return profile == null ? null : profile.id;
    }

    private static void checkPasswordLength(String password) {
        require(
                password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 72,
                400,
                "密码的 UTF-8 长度不能超过 72 字节");
    }

    private SysUser create(Account input, String role) {
        checkPasswordLength(input.password());
        var user = new SysUser();
        user.username = input.username();
        user.realName = input.realName();
        user.role = role;
        user.phone = input.phone();
        user.deptId = "PATIENT".equals(role) ? null : input.deptId();
        user.passwordHash = passwords.encode(input.password());
        users.insert(user);
        return users.selectById(user.id);
    }
}
