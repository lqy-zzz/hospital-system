package com.smarthis.module.billing;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;

import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface BillingRecordMapper extends BaseMapper<BillingRecord> {
    default void create(
            com.smarthis.module.registration.Registration reg,
            String type,
            long businessId,
            java.math.BigDecimal amount) {
        BillingRecord bill = new BillingRecord();
        bill.billNo = com.smarthis.common.Actor.number("B");
        bill.regId = reg.id;
        bill.patientId = reg.patientId;
        bill.bizType = type;
        bill.bizId = businessId;
        bill.amount = amount;
        bill.status = "UNPAID";
        insert(bill);
    }
}
