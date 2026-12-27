package com.smarthis.module.pharmacy;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.smarthis.common.BusinessException;

import org.junit.jupiter.api.Test;

class StockWriterTest {
    @Test
    void staleVersionIsAConflictEvenWithStockRemaining() {
        var mapper = mock(DrugMapper.class);
        var drug = new Drug();
        drug.id = 7L;
        drug.version = 42;
        drug.stockQty = 3;
        when(mapper.selectById(7L)).thenReturn(drug);
        when(mapper.deduct(7L, 1, 42)).thenReturn(0);
        assertThatThrownBy(() -> new StockWriter(mapper).take(7L, 1))
                .isInstanceOfSatisfying(
                        BusinessException.class, ex -> assertThat(ex.code()).isEqualTo(409));
        verify(mapper).deduct(7L, 1, 42);
    }
}
