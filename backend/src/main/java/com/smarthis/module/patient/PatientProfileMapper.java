package com.smarthis.module.patient;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PatientProfileMapper extends BaseMapper<PatientProfile> {
    /** 窗口独立建档没有账号。关联档案按原账号 ID 判断，不能按手机号关联到新账号。 */
    static QueryWrapper<PatientProfile> directory() {
        return new QueryWrapper<PatientProfile>()
                .and(q -> q.isNull("user_id").or().inSql(
                        "user_id", "select id from sys_user where role='PATIENT' and enabled=1"));
    }
}
