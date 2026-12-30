package com.smarthis.module.analytics;

import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface AnalyticsMapper {
    @Select(
            """
select cast(paid_at as date) as day_of_payment, biz_type, sum(amount) as amount
from billing_record
where status='PAID' and paid_at>=#{start} and paid_at<#{end}
and (#{deptId} is null or reg_id in (select id from registration where dept_id=#{deptId}))
group by cast(paid_at as date), biz_type order by cast(paid_at as date)
""")
    List<DailyRevenue> revenue(java.time.LocalDate start, java.time.LocalDate end, Long deptId);
}
