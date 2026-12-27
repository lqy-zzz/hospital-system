package com.smarthis.module.pharmacy;

import static com.smarthis.common.BusinessException.*;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class StockWriter {
    private final DrugMapper drugs;

    public StockWriter(DrugMapper drugs) {
        this.drugs = drugs;
    }

    @Transactional(rollbackFor = Exception.class)
    public void take(long id, int qty) {
        require(qty > 0, 400, "扣减量必须为正");
        var drug = found(drugs.selectById(id));
        require(drug.stockQty >= qty, 409, "库存不足");
        changed(drugs.deduct(id, qty, drug.version));
    }
}
