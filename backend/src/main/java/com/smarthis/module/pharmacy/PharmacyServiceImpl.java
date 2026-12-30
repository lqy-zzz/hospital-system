package com.smarthis.module.pharmacy;

import static com.smarthis.common.BusinessException.*;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smarthis.common.*;
import com.smarthis.module.doctor.*;

import jakarta.validation.constraints.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class PharmacyServiceImpl implements PharmacyService {
    private final DrugMapper drugs;
    private final StockWriter stock;
    private final PrescriptionMapper rx;
    private final PrescriptionItemMapper lines;
    private final JdbcClient db;

    public PharmacyServiceImpl(
            DrugMapper drugs,
            StockWriter stock,
            PrescriptionMapper rx,
            PrescriptionItemMapper lines,
            JdbcClient db) {
        this.drugs = drugs;
        this.stock = stock;
        this.rx = rx;
        this.lines = lines;
        this.db = db;
    }

    @Override
    public void deduct(long id, int qty) {
        // 单项扣减仅在独立事务外重试，整张处方的失败由调用方统一回滚。
        for (int attempt = 0; ; attempt++) {
            try {
                stock.take(id, qty);
                return;
            } catch (BusinessException e) {
                if (e.code() != 409 || attempt >= 4 || found(drugs.selectById(id)).stockQty < qty)
                    throw e;
            }
        }
    }

    @Override
    public List<DrugView> list() {
        var scope = Actor.is("DOCTOR") && !PharmacyScope.canPrescribeTcm(db)
                ? "WEST" : PharmacyScope.forActor(db);
        return drugs.selectList(new QueryWrapper<Drug>().eq("enabled", 1)
                .eq(scope != null, "pharmacy_type", scope).orderByAsc("id")).stream()
                .map(d -> new DrugView(d, d.stockQty <= d.safetyStock))
                .toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Drug save(Supply input) {
        var scope = PharmacyScope.forActor(db);
        if (input.id() != null) {
            Drug drug = found(drugs.selectById(input.id()));
            PharmacyScope.requireAccess(scope, drug.pharmacyType);
            changed(drugs.replenish(drug.id, input.stockQty(), drug.version));
            return drugs.selectById(drug.id);
        }
        require(
                input.drugCode() != null
                        && input.name() != null
                        && input.category() != null
                        && input.spec() != null
                        && input.unit() != null
                        && input.price() != null,
                400,
                "请填写完整药品信息");
        Drug drug = new Drug();
        drug.drugCode = input.drugCode();
        drug.name = input.name();
        drug.category = input.category();
        drug.pharmacyType = input.pharmacyType() != null ? input.pharmacyType()
                : Objects.requireNonNullElse(scope, "WEST");
        PharmacyScope.requireAccess(scope, drug.pharmacyType);
        drug.spec = input.spec();
        drug.unit = input.unit();
        drug.price = input.price();
        drug.maxSingleDose = input.maxSingleDose();
        drug.stockQty = input.stockQty();
        drug.safetyStock = input.safetyStock();
        drugs.insert(drug);
        return drugs.selectById(drug.id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Drug assign(long id, Assignment input) {
        var drug = found(drugs.selectOne(new QueryWrapper<Drug>().eq("id", id).last("for update")));
        if (drug.pharmacyType.equals(input.pharmacyType())) return drug;
        require(db.sql("""
                select count(*) from prescription_item i join prescription p on p.id=i.prescription_id
                where i.drug_id=? and p.status in ('PENDING_REVIEW','RETURNED','PENDING_PAY','PAID')
                """).param(id).query(Integer.class).single() == 0, 409, "有未办结处方，请先完成后再调整药房");
        changed(drugs.update(null, new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<Drug>()
                .eq("id", id).set("pharmacy_type", input.pharmacyType())));
        return drugs.selectById(id);
    }

    @Override
    public List<Pending> pending() {
        var scope = PharmacyScope.forActor(db);
        return rx.selectList(new QueryWrapper<Prescription>().eq("status", "PAID")
                .eq(scope != null, "pharmacy_type", scope)).stream()
                .map(
                        p ->
                                db.sql("select name,patient_no from patient_profile where id=?")
                                        .param(p.patientId)
                                        .query(
                                                (rs, i) ->
                                                        new Pending(
                                                                rs.getString(1),
                                                                rs.getString(2),
                                                                p,
                                                                items(p.id)))
                                        .single())
                .toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Prescription dispense(long rxId) {
        var scope = PharmacyScope.forActor(db);
        changed(
                db.sql(
                                """
update prescription set status='DISPENSED', dispensed_at=CURRENT_TIMESTAMP, dispensed_by=?
where id=? and status='PAID' and audit_status <> 'BLOCK' and (? is null or pharmacy_type=?)
""")
                        .params(Actor.id(), rxId, scope, scope)
                        .update());
        var drugsToTake = items(rxId);
        require(!drugsToTake.isEmpty(), 409, "处方明细为空");
        for (var line : drugsToTake) stock.take(line.drugId, line.qty);
        return rx.selectById(rxId);
    }

    private List<PrescriptionItem> items(long id) {
        return lines.selectList(
                new QueryWrapper<PrescriptionItem>()
                        .eq("prescription_id", id)
                        .orderByAsc("drug_id"));
    }
}
