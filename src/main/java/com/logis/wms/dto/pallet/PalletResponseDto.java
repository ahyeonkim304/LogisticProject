package com.logis.wms.dto.pallet;

import com.logis.wms.dto.order.OrderResponseDto;
import com.logis.wms.entity.Pallet;
import com.logis.wms.enums.PalletStatus;
import lombok.Getter;

import java.time.LocalDateTime;
import java.util.List;

@Getter
public class PalletResponseDto {
    private final Long id;
    private final String palletCode;
    private final String name;
    private final Long accountId;
    private final String accountName;
    private final PalletStatus status;
    private final LocalDateTime createdAt;
    private final LocalDateTime shippedAt;
    private final int orderCount;
    private List<OrderResponseDto> orders;
    private List<PickingItemDto> pickingList;   // 출고 전에는 가져올 위치, 출고 후에는 실제로 뺀 위치

    public PalletResponseDto(Pallet p, int orderCount) {
        this.id = p.getId();
        this.palletCode = p.getPalletCode();
        this.name = p.getName();
        this.accountId = p.getAccount() != null ? p.getAccount().getId() : null;
        this.accountName = p.getAccount() != null ? p.getAccount().getDisplayName() : null;
        this.status = p.getStatus();
        this.createdAt = p.getCreatedAt();
        this.shippedAt = p.getShippedAt();
        this.orderCount = orderCount;
    }

    public PalletResponseDto(Pallet p, List<OrderResponseDto> orders, List<PickingItemDto> pickingList) {
        this(p, orders.size());
        this.orders = orders;
        this.pickingList = pickingList;
    }
}
