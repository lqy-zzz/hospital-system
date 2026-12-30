package com.smarthis.module.pharmacy;

import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class HerbCatalog {
    private HerbCatalog() {}

    // 固定编码按顺序追加。仅新建字典时发放实训库存，重启不补货。
    public static void install(JdbcClient db) {
        int n = 0;
        for (var name :
                List.of("陈皮", "茯苓", "甘草", "黄芪", "党参", "当归", "白芍", "川芎", "金银花", "菊花", "山药", "枸杞子")) {
            var code = "LAB-HERB-" + (++n);
            if (db.sql(
                                    "select count(*) from drug where drug_code=? or"
                                            + " (pharmacy_type='TCM' and name=?)")
                            .params(code, name)
                            .query(Integer.class)
                            .single()
                    != 0) continue;
            db.sql(
                            """
insert into drug(drug_code,name,category,pharmacy_type,spec,unit,price,stock_qty,safety_stock)
values(?,?,'中药饮片','TCM','实训包装','包',?,100,10)
""")
                    .params(code, name, new BigDecimal("3.00"))
                    .update();
            db.sql(
                            "insert into drug_batch(drug_id,batch_no,expires_on,remaining) select"
                                    + " id,'LAB-01',?,100 from drug where drug_code=?")
                    .params(LocalDate.now().plusYears(1), code)
                    .update();
        }
    }
}
