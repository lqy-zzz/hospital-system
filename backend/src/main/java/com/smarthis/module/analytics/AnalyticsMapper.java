package com.smarthis.module.analytics;

import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface AnalyticsMapper {
    @Select(
            """
            select cast(paid_at as date) as day_of_payment, biz_type, sum(amount) as amount
            from billing_record where status='PAID' and paid_at>=#{start}
            group by cast(paid_at as date), biz_type order by day_of_payment
            """)
    List<DailyRevenue> revenue(java.time.LocalDate start);
}
