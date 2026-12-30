package com.smarthis.module.auth;

import static com.smarthis.common.BusinessException.require;

import com.smarthis.common.BusinessException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Service
public class PatientSmsService {
    private static final int TTL = 300;
    private static final int COOLDOWN = 60;
    private static final int MAX_ATTEMPTS = 5;
    private static final String INVALID = "验证码错误或已失效，请核对手机号和验证码";
    private final SecureRandom random = new SecureRandom();
    private final Map<Destination, Ticket> tickets = new HashMap<>();
    private final JdbcClient db;
    private final BCryptPasswordEncoder passwords;
    private final Clock clock;

    @Autowired
    public PatientSmsService(JdbcClient db, BCryptPasswordEncoder passwords) {
        this(db, passwords, Clock.systemUTC());
    }

    PatientSmsService(JdbcClient db, BCryptPasswordEncoder passwords, Clock clock) {
        this.db = db;
        this.passwords = passwords;
        this.clock = clock;
    }

    record Message(String demoCode, int expiresInSeconds, int resendAfterSeconds) {}

    record Account(String username) {}

    private record Patient(long id, String username, int version) {}

    private enum Purpose {
        SIGNUP,
        RESET
    }

    private record Destination(String phone, Purpose purpose) {}

    private record Ticket(Patient patient, String code, Instant issued, int remaining) {}

    // 不使用患者档案中的联系电话。历史账号可能共用号码，无法唯一匹配时交由管理员核验。
    private Patient patient(String phone) {
        return db.sql(
                        """
select u.id, u.username, u.credential_version from sys_user u
where u.phone=? and u.role in ('PATIENT','DOCTOR','CASHIER','PHARMACIST','TECH') and u.enabled=1 and u.pending_review=0
and not exists (select 1 from sys_user other_user where other_user.phone=u.phone and other_user.id<>u.id)
""")
                .param(phone)
                .query(
                        (rs, n) ->
                                new Patient(
                                        rs.getLong("id"),
                                        rs.getString("username"),
                                        rs.getInt("credential_version")))
                .optional()
                .orElseThrow(() -> new BusinessException(400, "无法使用该手机号自助找回，请核对注册手机号或联系管理员"));
    }

    public Message send(String phone) {
        return send(phone, null);
    }

    public Message send(String phone, String boundAccount) {
        return issue(new Destination(phone, Purpose.RESET), eligible(phone, boundAccount));
    }

    private Patient eligible(String phone, String boundAccount) {
        var account = patient(phone);
        require(
                boundAccount == null || Long.toString(account.id()).equals(boundAccount),
                403,
                "请使用原浏览器或管理员重置码");
        return account;
    }

    private void requireUnusedPhone(String phone) {
        require(phone != null && phone.matches("1[3-9][0-9]{9}"), 400, "请填写 11 位手机号码");
        require(
                db.sql("select count(*) from sys_user where phone=? or username=?")
                                .param(phone)
                                .param(phone)
                                .query(Long.class)
                                .single()
                        == 0,
                409,
                "手机号已登记，请使用原账号登录或联系管理员");
    }

    public Message sendSignup(String phone) {
        requireUnusedPhone(phone);
        return issue(new Destination(phone, Purpose.SIGNUP), null);
    }

    void verifySignup(String phone, String code) {
        requireUnusedPhone(phone);
        require(code != null && code.matches("[0-9]{6}"), 400, "请填写 6 位注册验证码");
        consume(new Destination(phone, Purpose.SIGNUP), null, code);
    }

    private Message issue(Destination key, Patient patient) {
        synchronized (tickets) {
            var now = clock.instant();
            tickets.values().removeIf(t -> !now.isBefore(t.issued().plusSeconds(TTL)));
            var old = tickets.get(key);
            if (old != null && java.util.Objects.equals(old.patient(), patient)) {
                long seconds =
                        (java.time.Duration.between(now, old.issued().plusSeconds(COOLDOWN))
                                                .toMillis()
                                        + 999)
                                / 1000;
                if (seconds > 0) throw new BusinessException(429, "请稍后再获取验证码", seconds);
            }
            String code;
            do {
                code = Integer.toString(100000 + random.nextInt(900000));
            } while (old != null && code.equals(old.code()));
            tickets.put(key, new Ticket(patient, code, now, MAX_ATTEMPTS));
            return new Message(code, TTL, COOLDOWN);
        }
    }

    private void consume(Destination key, Patient patient, String code) {
        synchronized (tickets) {
            var ticket = tickets.get(key);
            require(
                    ticket != null
                            && java.util.Objects.equals(ticket.patient(), patient)
                            && clock.instant().isBefore(ticket.issued().plusSeconds(TTL)),
                    400,
                    INVALID);
            require(ticket.remaining() > 0, 400, "验证码已作废，请重新获取");
            if (!ticket.code().equals(code)) {
                int left = ticket.remaining() - 1;
                tickets.put(key, new Ticket(patient, ticket.code(), ticket.issued(), left));
                throw new BusinessException(400, left == 0 ? "验证码已作废，请重新获取" : INVALID);
            }
            tickets.remove(key);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public Account reset(String phone, String code, String password) {
        return reset(phone, code, password, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public Account reset(String phone, String code, String password, String boundAccount) {
        AuthServiceImpl.checkPasswordLength(password);
        var patient = eligible(phone, boundAccount);
        consume(new Destination(phone, Purpose.RESET), patient, code);
        int changed =
                db.sql(
                                """
update sys_user set password_hash=?, credential_version=credential_version+1,
    reset_code_hash=null, reset_expires_at=null
where id=? and phone=? and role in ('PATIENT','DOCTOR','CASHIER','PHARMACIST','TECH') and enabled=1 and pending_review=0
    and credential_version=?
""")
                        .param(passwords.encode(password))
                        .param(patient.id())
                        .param(phone)
                        .param(patient.version())
                        .update();
        require(changed == 1, 409, "账号已发生变化，请重新获取验证码");
        return new Account(patient.username());
    }
}
