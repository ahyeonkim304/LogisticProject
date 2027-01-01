package com.logis.wms.dto.inventory;

import lombok.Getter;
import lombok.NoArgsConstructor;

/** 재고 등록과 상품 입고에 함께 쓴다. */
@Getter
@NoArgsConstructor
public class StockAddRequestDto {
    private Long productId;
    private Long locationId;
    private int quantity;
    private String memo;
}
