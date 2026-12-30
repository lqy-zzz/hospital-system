package com.smarthis.module.pharmacy;

import static com.smarthis.common.BusinessException.*;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class StockWriter {
    private final DrugMapper drugs;

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.jdbc.core.simple.JdbcClient db;

    public StockWriter(DrugMapper drugs) {
        this.drugs = drugs;
    }

    @Transactional(rollbackFor = Exception.class)
    public void take(long id, int qty) {
        require(qty > 0, 400, "扣减量必须为正");
        var drug = found(drugs.selectById(id));
        require(drug.stockQty >= qty, 409, "库存不足");
        changed(drugs.deduct(id, qty, drug.version));
        var batches =
                db.sql(
                                "select batch_no,expires_on,remaining from drug_batch where"
                                        + " drug_id=? and remaining>0 order by expires_on,id for"
                                        + " update")
                        .param(id)
                        .query(Drug.Batch.class)
                        .list();
        var today = java.time.LocalDate.now();
        int requested = qty, expired = 0;
        for (var batch : batches) {
            if (batch.expiresOn().isBefore(today)) {
                expired += batch.remaining();
                continue;
            }
            if (qty == 0) break;
            int used = Math.min(qty, batch.remaining());
            changed(
                    db.sql(
                                    "update drug_batch set remaining=remaining-? where drug_id=?"
                                            + " and batch_no=? and remaining>=?")
                            .params(used, id, batch.batchNo(), used)
                            .update());
            qty -= used;
        }
        // 未登记批次的升级前库存仍可使用。
        require(drug.stockQty >= expired + requested, 409, "有效期内可发库存不足");
    }
}
