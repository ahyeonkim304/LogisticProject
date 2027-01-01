package com.logis.wms.dto.order;

import java.time.LocalDateTime;
import com.logis.wms.entity.Order;
import com.logis.wms.enums.OrderStatus;
import java.util.List;
import java.util.stream.Collectors;
import lombok.Getter;

@Getter
public class OrderResponseDto {

    private final Long id;
    private final String orderNo;
    private final OrderStatus status;
    private final String customerName;
    private final String holdReason;
    private final OrderStatus prevStatus;
    private final Long accountId;
    private final String accountName;
    private final String memo;
    private final LocalDateTime createdAt;
    private final LocalDateTime updatedAt;
    private final List<OrderItemDto> items;

    private OrderResponseDto(Order o) {
        this.id           = o.getId();
        this.orderNo      = o.getOrderNo();
        this.status       = o.getStatus();
        this.customerName = o.getCustomerName();
        this.holdReason   = o.getHoldReason();
        this.prevStatus   = o.getPrevStatus();
        this.accountId    = o.getAccount() != null ? o.getAccount().getId() : null;
        this.accountName  = o.getAccount() != null ? o.getAccount().getDisplayName() : null;
        this.memo         = o.getMemo();
        this.createdAt    = o.getCreatedAt();
        this.updatedAt    = o.getUpdatedAt();
        this.items = o.getItems().stream()
                .map(OrderItemDto::from)
                .collect(Collectors.toList());
    }

    public static OrderResponseDto from(Order o) {
        return new OrderResponseDto(o);
    }

    public String getStatusLabel() {
        return status == null ? "" : status.getLabel();
    }
}
