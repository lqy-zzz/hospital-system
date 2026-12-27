package com.smarthis.module.pharmacy;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface DrugMapper extends BaseMapper<Drug> {
    @Update(
            """
            UPDATE drug SET stock_qty = stock_qty - #{qty}, version = version + 1
            WHERE id = #{id} AND enabled = 1 AND stock_qty >= #{qty} AND version = #{version}
            """)
    int deduct(long id, int qty, int version);

    @Update(
            """
            UPDATE drug SET stock_qty = stock_qty + #{qty}, version = version + 1
            WHERE id = #{id} AND version = #{version}
            """)
    int replenish(long id, int qty, int version);
}
