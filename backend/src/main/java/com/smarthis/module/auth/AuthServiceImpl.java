package com.smarthis.module.auth;

import static com.smarthis.common.BusinessException.*;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarthis.common.*;
import com.smarthis.module.patient.*;
import com.smarthis.module.resource.RosterService;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class AuthServiceImpl implements AuthService {
    private final SysUserMapper users;
    private final RosterService roster;
    private final PatientProfileMapper patients;
    private final org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder passwords;
    private final JwtService jwt;
    private final JdbcClient db;
    private final PatientSmsService sms;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int RESET_MINUTES = 15;
    // 删除登录凭据后保留原 ID 供历史业务引用。此标记不是有效的 BCrypt 值。
    private static final String REMOVED = "!";
    private static final Map<String, String> STAFF =
            Map.of(
                    "DOCTOR",
                    "OUTPATIENT",
                    "CASHIER",
                    "CASHIER",
                    "TECH",
                    "EXAM",
                    "PHARMACIST",
                    "PHARMACY");

    public AuthServiceImpl(
            SysUserMapper users,
            PatientProfileMapper patients,
            org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder passwords,
            JwtService jwt,
            JdbcClient db,
            PatientSmsService sms,
            RosterService roster) {
        this.roster = roster;
        this.sms = sms;
        this.db = db;
        this.users = users;
        this.patients = patients;
        this.passwords = passwords;
        this.jwt = jwt;
    }

    @Override
    public Login login(Credentials input) {
        checkPasswordLength(input.password());
        var user = users.selectOne(accounts().eq("username", input.username()));
        require(
                user != null && passwords.matches(input.password(), user.passwordHash),
                401,
                "账号或密码错误");
        require(!user.pendingReview, 403, "员工申请待审核，请联系管理员核对岗位和科室");
        require(user.enabled, 401, "账号或密码错误");
        return new Login(jwt.issue(user), user, profileId(user));
    }

    @Override
    public SysUser me() {
        return found(users.selectById(Actor.id()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysUser register(Account input) {
        checkPasswordLength(input.password());
        require(
                !input.username().matches("1[3-9][0-9]{9}")
                        || input.username().equals(input.phone()),
                400,
                "手机登录名必须与验证手机号一致");
        sms.verifySignup(input.phone(), input.code());
        var user = create(input, "PATIENT", false);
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
        require(input.role() != null && STAFF.containsKey(input.role()), 400, "无效的员工角色");
        return create(input, input.role(), false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysUser signup(Signup input) {
        var account =
                new Account(
                        input.phone(),
                        input.password(),
                        input.realName().strip(),
                        input.phone(),
                        input.role(),
                        null,
                        input.code());
        if ("PATIENT".equals(input.role())) return register(account);
        require(STAFF.containsKey(input.role()), 400, "请选择患者或员工岗位");
        return create(account, input.role(), true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void review(long id, Review input) {
        var user = found(users.selectById(id));
        require(
                user.pendingReview && !user.enabled && STAFF.containsKey(user.role),
                409,
                "申请已处理或账号不属于待审核员工");
        if (!input.approve()) {
            // 仅撤销尚未启用的申请，允许更正资料后重新申请。
            changed(
                    db.sql(
                                    "delete from sys_user where id=? and pending_review=1 and"
                                            + " enabled=0 and role=?")
                            .param(id)
                            .param(user.role)
                            .update());
            return;
        }
        require(input.deptId() != null, 400, "请分配科室");
        require(
                db.sql(
                                "select id from department where id=? and enabled=1 and dept_type=?"
                                        + " for update")
                        .param(input.deptId())
                        .param(STAFF.get(user.role))
                        .query(Long.class)
                        .optional()
                        .isPresent(),
                400,
                "科室未开放或与申请岗位不匹配");
        changed(
                db.sql(
                                "update sys_user set enabled=1, pending_review=0, dept_id=? where"
                                        + " id=? and role=? and pending_review=1 and enabled=0")
                        .param(input.deptId())
                        .param(id)
                        .param(user.role)
                        .update());
        if ("DOCTOR".equals(user.role)) roster.fill(input.deptId(), java.time.LocalDate.now());
    }

    private QueryWrapper<SysUser> accounts() {
        return new QueryWrapper<SysUser>().ne("password_hash", REMOVED);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAccount(long id, DeleteAccount input) {
        var user = found(users.selectOne(accounts().eq("id", id).last("for update")));
        require(id != Actor.id() && !"ADMIN".equals(user.role), 403, "不能删除管理员或当前账号");
        require(!user.pendingReview, 409, "请通过驳回申请处理待审核账号");
        require(user.username.equals(input.username()), 409, "账号不匹配，请刷新列表后重新确认");
        if ("DOCTOR".equals(user.role)) {
            // 先锁定并关闭可用号源，若尚有患者则整笔回滚。
            db.sql(
                            """
update doctor_schedule set status='CLOSED', version=version+1
where doctor_id=? and work_date>=current_date and status in ('OPEN','FULL')
""")
                    .param(id)
                    .update();
            requireNoVisit("doctor_id=?", id);
        } else if ("TECH".equals(user.role)) {
            if (user.deptId != null)
                com.smarthis.module.scheduling.ExamStaff.leave(db, user.deptId, id);
            require(
                    db.sql(
                                    "select id from exam_schedule_plan where technician_id=? and"
                                            + " status='CALLED' for update")
                            .param(id)
                            .query(Long.class)
                            .list()
                            .isEmpty(),
                    409,
                    "请先完成已叫号的检查");
        } else if ("PATIENT".equals(user.role)) {
            requireNoVisit("patient_id in (select id from patient_profile where user_id=?)", id);
        }
        changed(
                db.sql(
                                """
update sys_user set enabled=0, username=?, phone=null, password_hash=?,
  credential_version=credential_version+1, reset_code_hash=null,
  reset_expires_at=null, on_duty_status='OFF_DUTY'
where id=? and role<>'ADMIN' and pending_review=0
""")
                        .params("deleted-" + UUID.randomUUID(), REMOVED, id)
                        .update());
        if ("PATIENT".equals(user.role)) {
            db.sql(
                            "delete from billing_record where patient_id in (select id from"
                                    + " patient_profile where user_id=?)")
                    .param(id)
                    .update();
        }
    }

    private void requireNoVisit(String condition, long id) {
        require(
                db.sql(
                                "select id from registration where "
                                        + condition
                                        + " and (status in"
                                        + " ('WAITING','IN_CONSULT','WAIT_EXAM','RETURN_WAIT') or"
                                        + " exists(select 1 from prescription p where"
                                        + " p.reg_id=registration.id and p.status in"
                                        + " ('PENDING_REVIEW','RETURNED'))) limit 1 for update")
                        .param(id)
                        .query(Long.class)
                        .optional()
                        .isEmpty(),
                409,
                "仍有未结束的就诊或待审处方，请先完成处理");
    }

    private static String digest(String code) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(code.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ResetCode issueReset(long id) {
        byte[] random = new byte[16];
        RANDOM.nextBytes(random);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        int rows =
                db.sql(
                                "update sys_user set reset_code_hash=?, reset_expires_at=? where"
                                    + " id=? and role<>'ADMIN' and enabled=1 and pending_review=0")
                        .param(digest(code))
                        .param(LocalDateTime.now().plusMinutes(RESET_MINUTES))
                        .param(id)
                        .update();
        require(rows == 1, 409, "仅已启用的非管理员账号可申请重置码");
        return new ResetCode(code, RESET_MINUTES);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void reset(Reset input) {
        checkPasswordLength(input.password());
        String hash = digest(input.code());
        String invalid = "账号或重置码无效，请核对或重新申请";
        String eligible =
                " where username=? and reset_code_hash=? and reset_expires_at>? "
                        + "and enabled=1 and pending_review=0 and role<>'ADMIN'";
        // 先验证重置码再执行 BCrypt，最终写入时按同一条件原子消费。
        require(
                db.sql("select id from sys_user" + eligible)
                        .param(input.username())
                        .param(hash)
                        .param(LocalDateTime.now())
                        .query(Long.class)
                        .optional()
                        .isPresent(),
                400,
                invalid);
        int rows =
                db.sql(
                                "update sys_user set password_hash=?,"
                                    + " credential_version=credential_version+1,reset_code_hash=null,"
                                    + " reset_expires_at=null"
                                        + eligible)
                        .param(passwords.encode(input.password()))
                        .param(input.username())
                        .param(hash)
                        .param(LocalDateTime.now())
                        .update();
        require(rows == 1, 400, invalid);
    }

    @Override
    public Page list(int page, int size) {
        require(page > 0 && size > 0 && size <= 100, 400, "分页参数错误");
        return new Page(
                users.selectCount(accounts()),
                users.selectList(
                        accounts()
                                .orderByAsc("id")
                                .last("limit " + size + " offset " + (page - 1L) * size)));
    }

    private Long profileId(SysUser user) {
        if (!"PATIENT".equals(user.role)) return null;
        var profile = patients.selectOne(new QueryWrapper<PatientProfile>().eq("user_id", user.id));
        return profile == null ? null : profile.id;
    }

    static void checkPasswordLength(String password) {
        require(
                password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 72,
                400,
                "密码的 UTF-8 长度不能超过 72 字节");
    }

    private SysUser create(Account input, String role, boolean pending) {
        checkPasswordLength(input.password());
        require(input.username().equals(input.username().strip()), 400, "账号首尾不能有空格");
        if (input.username().matches("1[3-9][0-9]{9}")) {
            require(
                    users.selectCount(
                                    new QueryWrapper<SysUser>()
                                            .eq("phone", input.username())
                                            .or()
                                            .eq("username", input.username()))
                            == 0,
                    409,
                    "手机号已登记，请使用原账号登录或联系管理员");
        }
        var user = new SysUser();
        user.enabled = !pending;
        user.pendingReview = pending;
        user.username = input.username();
        user.realName = input.realName();
        user.role = role;
        user.phone = input.phone();
        user.deptId = "PATIENT".equals(role) ? null : input.deptId();
        if ("TECH".equals(role)) user.onDutyStatus = "OFF_DUTY";
        user.passwordHash = passwords.encode(input.password());
        users.insert(user);
        return users.selectById(user.id);
    }
}
