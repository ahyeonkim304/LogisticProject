package com.logis.wms.service;

import com.logis.wms.dto.inbound.ScanRequestDto;
import com.logis.wms.dto.order.OrderResponseDto;
import com.logis.wms.entity.Order;
import com.logis.wms.entity.OrderItem;
import com.logis.wms.entity.OrderMeasurement;
import com.logis.wms.enums.OrderStatus;
import com.logis.wms.repository.OrderMeasurementRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;

/** 주문 입고 처리: 주문 내용과 재고를 확인해 출고할 수 있는 상태로 넘긴다. 재고 수량은 바꾸지 않는다. */
@Service
@RequiredArgsConstructor
@Transactional
public class InboundService {

    private final OrderService orderService;
    private final ProductService productService;
    private final PalletService palletService;
    private final OrderMeasurementRepository orderMeasurementRepository;

    public OrderResponseDto startInbound(Long orderId, Long ownerId) {
        Order order = find(orderId, ownerId, OrderStatus.ORDER_CREATED, "주문 생성 상태에서만 접수할 수 있습니다.");
        order.setStatus(OrderStatus.INBOUND_PENDING);
        return OrderResponseDto.from(order);
    }

    public OrderResponseDto completeInbound(Long orderId, Long ownerId) {
        Order order = find(orderId, ownerId, OrderStatus.INBOUND_PENDING, "입고 대기 상태에서만 완료할 수 있습니다.");
        validate(order);
        order.setStatus(OrderStatus.INBOUND_COMPLETED);
        return OrderResponseDto.from(order);
    }

    // 스캔한 상품과 수량이 주문과 똑같은지 확인하고 크기·무게를 기록한 뒤 입고 완료한다. 팔레트를 고르면 바로 담는다.
    public OrderResponseDto scan(Long orderId, ScanRequestDto dto, Long ownerId) {
        Order order = find(orderId, ownerId, OrderStatus.INBOUND_PENDING, "입고 대기 상태에서만 스캔할 수 있습니다.");
        validate(order);
        checkCounts(order, dto.getCounts());
        if (positive(dto.getWidth()) || positive(dto.getDepth()) || positive(dto.getHeight()) || positive(dto.getWeight())) {
            OrderMeasurement m = orderMeasurementRepository.findByOrderId(orderId).orElseGet(OrderMeasurement::new);
            m.setOrder(order);
            m.setWidth(dto.getWidth());
            m.setDepth(dto.getDepth());
            m.setHeight(dto.getHeight());
            m.setActualWeight(dto.getWeight());
            orderMeasurementRepository.save(m);
        }
        order.setStatus(OrderStatus.INBOUND_COMPLETED);
        if (dto.getPalletId() != null) palletService.addOrder(dto.getPalletId(), orderId, ownerId);
        return OrderResponseDto.from(order);
    }

    public OrderResponseDto holdInbound(Long orderId, String reason, Long ownerId) {
        Order order = find(orderId, ownerId, OrderStatus.INBOUND_PENDING, "입고 대기 상태에서만 보류할 수 있습니다.");
        order.setHoldReason(reason);
        order.setStatus(OrderStatus.INBOUND_HOLD);
        return OrderResponseDto.from(order);
    }

    public OrderResponseDto resumeInbound(Long orderId, Long ownerId) {
        Order order = find(orderId, ownerId, OrderStatus.INBOUND_HOLD, "입고 보류 상태가 아닙니다.");
        order.setStatus(OrderStatus.INBOUND_PENDING);
        order.setHoldReason(null);
        return OrderResponseDto.from(order);
    }

    private Order find(Long id, Long ownerId, OrderStatus expected, String message) {
        Order order = orderService.findOwned(id, ownerId);
        if (order.getStatus() != expected) throw new IllegalStateException(message + " (현재: " + order.getStatus().getLabel() + ")");
        return order;
    }

    // 예전에 잘못 등록된 주문도 여기서 걸러낸다
    private void validate(Order order) {
        if (order.getAccount() == null) throw new IllegalStateException("화주가 없는 주문입니다. 삭제 후 다시 등록해 주세요.");
        if (order.getItems().isEmpty()) throw new IllegalStateException("상품이 없는 주문입니다.");
        for (OrderItem item : order.getItems()) {
            if (item.getQuantity() == null || item.getQuantity() < 1) throw new IllegalStateException("수량이 잘못된 주문입니다.");
            long stock = productService.stockOf(item.getProduct().getId());
            if (stock < item.getQuantity())
                throw new IllegalStateException("재고가 부족합니다: " + item.getProduct().getSku() + " (현재 " + stock + "개, 필요 " + item.getQuantity() + "개)");
        }
    }

    private void checkCounts(Order order, Map<Long, Integer> counts) {
        Map<Long, Integer> left = new HashMap<>(counts == null ? Map.of() : counts);
        for (OrderItem item : order.getItems()) {
            Integer scanned = left.remove(item.getProduct().getId());
            if (!item.getQuantity().equals(scanned))
                throw new IllegalArgumentException("스캔한 수량이 주문과 다릅니다: " + item.getProduct().getSku()
                        + " (스캔 " + (scanned == null ? 0 : scanned) + "개, 주문 " + item.getQuantity() + "개)");
        }
        if (!left.isEmpty()) throw new IllegalArgumentException("주문에 없는 상품이 들어 있습니다.");
    }

    private boolean positive(Double v) {
        return v != null && v > 0;
    }
}
