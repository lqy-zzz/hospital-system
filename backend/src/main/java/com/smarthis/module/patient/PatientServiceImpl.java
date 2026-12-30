package com.smarthis.module.patient;

import static com.smarthis.common.BusinessException.*;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarthis.common.*;
import com.smarthis.module.doctor.*;
import com.smarthis.module.registration.*;
import com.smarthis.module.scheduling.*;

import jakarta.validation.constraints.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class PatientServiceImpl implements PatientService {
    private final org.springframework.jdbc.core.simple.JdbcClient db;
    private final PatientProfileMapper patients;
    private final RegistrationMapper regs;
    private final MedicalRecordMapper notes;
    private final PrescriptionMapper rx;
    private final ExamOrderMapper orders;

    public PatientServiceImpl(
            PatientProfileMapper patients,
            RegistrationMapper regs,
            MedicalRecordMapper notes,
            PrescriptionMapper rx,
            ExamOrderMapper orders,
            org.springframework.jdbc.core.simple.JdbcClient db) {
        this.db = db;
        this.patients = patients;
        this.regs = regs;
        this.notes = notes;
        this.rx = rx;
        this.orders = orders;
    }

    @Override
    public List<Summary> search(String keyword) {
        boolean cashier = Actor.is("CASHIER"), doctor = Actor.is("DOCTOR");
        String text = keyword == null ? "" : keyword.strip();
        if (cashier && text.isEmpty()) return List.of();
        var query = PatientProfileMapper.directory();
        if (!text.isEmpty()) {
            if (cashier || doctor)
                query.and(
                        q -> q.eq("name", text).or().eq("patient_no", text).or().eq("phone", text));
            else
                query.and(
                        q ->
                                q.like("name", text)
                                        .or()
                                        .like("patient_no", text)
                                        .or()
                                        .like("phone", text));
        } else if (doctor) {
            query.apply("id in (" + RELATED.replace(":doctor", "{0}") + ")", Actor.id());
        }
        boolean identifiersOnly = cashier || (doctor && !text.isEmpty());
        if (identifiersOnly) query.select("id", "patient_no", "name", "gender", "phone");
        var rows = patients.selectList(query.orderByAsc("id"));
        if (rows.isEmpty()) return List.of();
        var ids = rows.stream().map(p -> p.id).toList();
        Set<Long> allowed =
                doctor && identifiersOnly
                        ? new HashSet<>(
                                db.sql(RELATED + " and r.patient_id in (:ids)")
                                        .param("doctor", Actor.id())
                                        .param("ids", ids)
                                        .query(Long.class)
                                        .list())
                        : Set.of();
        Map<Long, List<String>> active = new HashMap<>();
        if (cashier) {
            db.sql(
                            """
select distinct r.patient_id, s.time_slot from registration r
join doctor_schedule s on s.id=r.schedule_id
where r.patient_id in (:ids) and s.work_date=current_date
and r.status in ('WAITING','IN_CONSULT','WAIT_EXAM','RETURN_WAIT') order by r.patient_id, s.time_slot
""")
                    .param("ids", ids)
                    .query(
                            rs -> {
                                active.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>())
                                        .add(rs.getString(2));
                            });
        }
        return rows.stream()
                .map(
                        p ->
                                new Summary(
                                        p.id,
                                        p.patientNo,
                                        p.name,
                                        p.gender,
                                        identifiersOnly ? null : p.birthDate,
                                        identifiersOnly ? maskPhone(p.phone) : p.phone,
                                        identifiersOnly ? null : maskIdCard(p.idCardMasked),
                                        identifiersOnly ? null : normalizeTags(p.allergyTags),
                                        !cashier && (!identifiersOnly || allowed.contains(p.id)),
                                        active.getOrDefault(p.id, List.of())))
                .toList();
    }

    // 今日本人候诊、进行中的本人接诊（含跨日）以及本人已完成的历史接诊。
    private static final String RELATED =
            """
select distinct r.patient_id from registration r
join doctor_schedule s on s.id=r.schedule_id and s.doctor_id=r.doctor_id and s.dept_id=r.dept_id
join sys_user u on u.id=r.doctor_id and u.enabled=1 and u.role='DOCTOR'
where r.doctor_id=:doctor and (r.status='COMPLETED' or
    (u.dept_id=r.dept_id and (r.status in ('IN_CONSULT','WAIT_EXAM','RETURN_WAIT') or
    (r.status='WAITING' and s.work_date=current_date))))
""";

    private static String maskPhone(String phone) {
        if (phone == null || phone.isBlank()) return null;
        return phone.matches("[0-9]{11}")
                ? phone.substring(0, 3) + "****" + phone.substring(7)
                : "****";
    }

    @Override
    public PatientProfile detail(long id) {
        var p = found(patients.selectById(id));
        if (Actor.is("PATIENT")) require(Objects.equals(p.userId, Actor.id()), 403, "仅限本人");
        if (Actor.is("DOCTOR"))
            require(
                    db.sql(RELATED + " and r.patient_id=:patient")
                            .param("doctor", Actor.id())
                            .param("patient", id)
                            .query(Long.class)
                            .optional()
                            .isPresent(),
                    403,
                    "仅限本人候诊或接诊的患者");
        p.idCardMasked = maskIdCard(p.idCardMasked);
        return p;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PatientProfile create(Profile input) {
        var p = copy(input);
        p.patientNo = Actor.number("P");
        patients.insert(p);
        return patients.selectById(p.id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PatientProfile update(long id, Profile input) {
        detail(id);
        var p = copy(input);
        p.id = id;
        // 已打开的维护窗口也不能写回已归档的患者资料。
        changed(patients.update(p, PatientProfileMapper.directory().eq("id", id)));
        return patients.selectById(id);
    }

    @Override
    public History history(long id) {
        detail(id);
        var visits = new QueryWrapper<Registration>().eq("patient_id", id).orderByDesc("id");
        if (Actor.is("DOCTOR")) visits.eq("doctor_id", Actor.id());
        return new History(
                regs.selectList(visits),
                notes.selectList(new QueryWrapper<MedicalRecord>().eq("patient_id", id)),
                rx.selectList(new QueryWrapper<Prescription>().eq("patient_id", id)),
                orders.selectList(new QueryWrapper<ExamOrder>().eq("patient_id", id)));
    }

    private PatientProfile copy(Profile input) {
        var p = new PatientProfile();
        p.name = input.name();
        p.gender = input.gender();
        p.birthDate = input.birthDate();
        p.phone = input.phone();
        p.allergyTags = normalizeTags(input.allergyTags());
        p.bloodType = input.bloodType();
        p.emergencyNote = input.emergencyNote();
        p.idCardMasked = maskIdCard(input.idCardMasked());
        return p;
    }

    private static String normalizeTags(String tags) {
        return tags == null || tags.isBlank() ? "" : tags.trim();
    }

    /**
     * 统一规范化证件号：绝不保存或回显明文、半遮蔽内容。 仅完整脱敏格式（首尾各 4 位 + 中间全星号，或短值全星号）幂等保留； 其余输入一律按首尾各 4 位遮蔽，长度不超过 8
     * 的值全部遮蔽。 建档、编辑写入前与详情、检索读取时共用本规则。
     */
    private static String maskIdCard(String raw) {
        if (raw == null || raw.isBlank()) return null;
        var value = raw.trim();
        if (value.length() <= 8) return "*".repeat(value.length());
        return value.substring(0, 4)
                + "*".repeat(value.length() - 8)
                + value.substring(value.length() - 4);
    }
}
