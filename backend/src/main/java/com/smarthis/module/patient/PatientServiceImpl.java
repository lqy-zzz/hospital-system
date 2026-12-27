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
    public List<PatientProfile> search(String keyword) {
        var query = new QueryWrapper<PatientProfile>();
        if (!keyword.isBlank())
            query.like("name", keyword)
                    .or()
                    .like("patient_no", keyword)
                    .or()
                    .like("phone", keyword);
        return patients.selectList(query.orderByAsc("id"));
    }

    @Override
    public PatientProfile detail(long id) {
        var p = found(patients.selectById(id));
        if (Actor.is("PATIENT")) require(Objects.equals(p.userId, Actor.id()), 403, "仅限本人");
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
        changed(patients.updateById(p));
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
        p.allergyTags = input.allergyTags();
        p.bloodType = input.bloodType();
        p.emergencyNote = input.emergencyNote();
        return p;
    }
}
