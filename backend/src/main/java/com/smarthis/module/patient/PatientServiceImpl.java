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
            ExamOrderMapper orders) {
        this.patients = patients;
        this.regs = regs;
        this.notes = notes;
        this.rx = rx;
        this.orders = orders;
    }

    @Override
    public List<Summary> search(String keyword) {
        var query = PatientProfileMapper.directory();
        if (keyword != null && !keyword.isBlank()) {
            var text = keyword.trim();
            query.and(
                    q ->
                            q.like("name", text)
                                    .or()
                                    .like("patient_no", text)
                                    .or()
                                    .like("phone", text));
        }
        return patients.selectList(query.orderByAsc("id")).stream()
                .map(
                        p ->
                                new Summary(
                                        p.id,
                                        p.patientNo,
                                        p.name,
                                        p.gender,
                                        p.birthDate,
                                        p.phone,
                                        maskIdCard(p.idCardMasked),
                                        normalizeTags(p.allergyTags)))
                .toList();
    }

    @Override
    public PatientProfile detail(long id) {
        var p = found(patients.selectById(id));
        if (Actor.is("PATIENT")) require(Objects.equals(p.userId, Actor.id()), 403, "仅限本人");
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
        return new History(
                regs.selectList(
                        new QueryWrapper<Registration>().eq("patient_id", id).orderByDesc("id")),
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
     * 统一规范化证件号：绝不保存或回显明文、半遮蔽内容。
     * 仅完整脱敏格式（首尾各 4 位 + 中间全星号，或短值全星号）幂等保留；
     * 其余输入一律按首尾各 4 位遮蔽，长度不超过 8 的值全部遮蔽。
     * 建档、编辑写入前与详情、检索读取时共用本规则。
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
