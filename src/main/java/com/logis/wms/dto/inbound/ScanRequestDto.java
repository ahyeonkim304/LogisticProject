package com.logis.wms.dto.inbound;

import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.Map;

@Getter
@NoArgsConstructor
public class ScanRequestDto {
    private Map<Long, Integer> counts;   // 상품 번호별로 스캔한 수량
    private Double width;
    private Double depth;
    private Double height;
    private Double weight;
    private Long palletId;
}
