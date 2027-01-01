package com.logis.wms.service;

import com.logis.wms.dto.order.OrderResponseDto;
import com.logis.wms.entity.Inventory;
import com.logis.wms.entity.InventoryLog;
import com.logis.wms.entity.Order;
import com.logis.wms.entity.OrderItem;
import com.logis.wms.enums.MovementType;
import com.logis.wms.enums.OrderStatus;
import com.logis.wms.enums.PalletStatus;
import com.logis.wms.repository.InventoryLogRepository;
import com.logis.wms.repository.InventoryRepository;
import com.logis.wms.repository.PalletOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.TreeMap;

/** 팔레트 없이 주문을 하나씩 출고한다. 팔레트에 담긴 주문은 팔레트 출고로만 나간다. */
@Service
@RequiredArgsConstructor
@Transactional
public class OutboundService {

    private final OrderService orderService;
    private final PalletOrderRepository palletOrderRepository;
    private final InventoryRepository inventoryRepository;
    private final InventoryLogRepository inventoryLogRepository;

    public OrderResponseDto startOutbound(Long orderId, Long ownerId) {
        Order order = orderService.findOwned(orderId, ownerId);
        assertNotInPallet(order);
        if (order.getStatus() != OrderStatus.INBOUND_COMPLETED)
            throw new IllegalStateException("입고 완료 상태에서만 출고를 시작할 수 있습니다. (현재: " + order.getStatus().getLabel() + ")");
        order.setStatus(OrderStatus.OUTBOUND_PENDING);
        return OrderResponseDto.from(order);
    }

    // 재고를 차감하고 출고 완료로 바꾼다
    public OrderResponseDto completeOutbound(Long orderId, Long ownerId) {
        Order order = find(orderId, ownerId, OrderStatus.OUTBOUND_PENDING, "출고 대기 상태에서만 완료할 수 있습니다.");
        assertNotInPallet(order);
        deduct(Map.of(orderId, order), "ORDER", orderId);
        order.setStatus(OrderStatus.OUTBOUND_COMPLETED);
        return OrderResponseDto.from(order);
    }

    public OrderResponseDto holdOutbound(Long orderId, String reason, Long ownerId) {
        Order order = find(orderId, ownerId, OrderStatus.OUTBOUND_PENDING, "출고 대기 상태에서만 보류할 수 있습니다.");
        order.setHoldReason(reason);
        order.setStatus(OrderStatus.OUTBOUND_HOLD);
        return OrderResponseDto.from(order);
    }

    public OrderResponseDto resumeOutbound(Long orderId, Long ownerId) {
        Order order = find(orderId, ownerId, OrderStatus.OUTBOUND_HOLD, "출고 보류 상태가 아닙니다.");
        order.setStatus(OrderStatus.OUTBOUND_PENDING);
        order.setHoldReason(null);
        return OrderResponseDto.from(order);
    }

    public OrderResponseDto shipOrder(Long orderId, Long ownerId) {
        Order order = find(orderId, ownerId, OrderStatus.OUTBOUND_COMPLETED, "출고 완료 상태에서만 출하할 수 있습니다.");
        order.setStatus(OrderStatus.SHIPPED);
        return OrderResponseDto.from(order);
    }

    // 주문들의 상품 수량을 합쳐 먼저 등록된 로케이션부터 차감한다. 하나라도 부족하면 전체를 취소한다.
    void deduct(Map<Long, Order> orders, String refType, Long refId) {
        Map<Long, Integer> required = new TreeMap<>();
        Map<Long, String> skus = new TreeMap<>();
        for (Order order : orders.values()) {
            for (OrderItem item : order.getItems()) {
                if (item.getQuantity() == null || item.getQuantity() < 1) throw new IllegalStateException("수량이 잘못된 주문이 있습니다: " + order.getOrderNo());
                required.merge(item.getProduct().getId(), item.getQuantity(), Integer::sum);
                skus.put(item.getProduct().getId(), item.getProduct().getSku());
            }
        }
        if (required.isEmpty()) throw new IllegalStateException("출고할 상품이 없습니다.");
        required.forEach((productId, quantity) -> {
            int remaining = quantity;
            for (Inventory inv : inventoryRepository.findByProductIdForUpdate(productId)) {
                if (remaining == 0) break;
                int take = Math.min(remaining, inv.getQuantity());
                inv.setQuantity(inv.getQuantity() - take);
                remaining -= take;
                InventoryLog log = new InventoryLog();
                log.setProduct(inv.getProduct());
                log.setLocation(inv.getLocation());
                log.setType(MovementType.OUTBOUND);
                log.setQuantity(take);
                log.setReferenceType(refType);
                log.setReferenceId(refId);
                log.setCreatedAt(LocalDateTime.now());
                inventoryLogRepository.save(log);
            }
            if (remaining > 0) throw new IllegalStateException("재고가 부족해 출고하지 않았습니다: " + skus.get(productId) + " (부족 " + remaining + "개)");
        });
    }

    private void assertNotInPallet(Order order) {
        if (palletOrderRepository.existsByOrder_IdAndPallet_StatusNot(order.getId(), PalletStatus.SHIPPED))
            throw new IllegalStateException("팔레트에 담긴 주문입니다. 팔레트 출고에서 처리하거나 팔레트에서 먼저 빼 주세요.");
    }

    private Order find(Long id, Long ownerId, OrderStatus expected, String message) {
        Order order = orderService.findOwned(id, ownerId);
        if (order.getStatus() != expected) throw new IllegalStateException(message + " (현재: " + order.getStatus().getLabel() + ")");
        return order;
    }
}
