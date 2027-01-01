package com.logis.wms.repository;

import com.logis.wms.dto.dashboard.TopProductDto;
import com.logis.wms.entity.OrderItem;
import com.logis.wms.enums.OrderStatus;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {

    // 아직 출고하지 않은 주문이 잡아 둔 수량 (exclude 주문은 제외)
    @Query("SELECT COALESCE(SUM(oi.quantity), 0) FROM OrderItem oi WHERE oi.product.id = :productId " +
           "AND oi.order.deleted = false AND oi.order.id <> :exclude " +
           "AND oi.order.status NOT IN (com.logis.wms.enums.OrderStatus.OUTBOUND_COMPLETED, com.logis.wms.enums.OrderStatus.SHIPPED)")
    long sumReserved(@Param("productId") Long productId, @Param("exclude") Long exclude);

    @Query("SELECT COUNT(oi) FROM OrderItem oi WHERE oi.order.account.id = :accountId AND oi.order.deleted = false " +
           "AND oi.order.status NOT IN (com.logis.wms.enums.OrderStatus.OUTBOUND_COMPLETED, com.logis.wms.enums.OrderStatus.SHIPPED)")
    long countOpenByAccount(@Param("accountId") Long accountId);

    @Query("SELECT new com.logis.wms.dto.dashboard.TopProductDto(oi.product.name, oi.product.sku, SUM(oi.quantity)) " +
           "FROM OrderItem oi WHERE oi.order.status IN :statuses AND oi.order.deleted = false " +
           "GROUP BY oi.product.id, oi.product.name, oi.product.sku ORDER BY SUM(oi.quantity) DESC")
    List<TopProductDto> findTopOutboundProducts(@Param("statuses") List<OrderStatus> statuses, Pageable pageable);

    @Query("SELECT new com.logis.wms.dto.dashboard.TopProductDto(oi.product.name, oi.product.sku, SUM(oi.quantity)) " +
           "FROM OrderItem oi WHERE oi.order.status IN :statuses AND oi.order.deleted = false " +
           "AND oi.order.account.id = :accountId " +
           "GROUP BY oi.product.id, oi.product.name, oi.product.sku ORDER BY SUM(oi.quantity) DESC")
    List<TopProductDto> findTopOutboundProductsByAccount(@Param("statuses") List<OrderStatus> statuses,
                                                         @Param("accountId") Long accountId,
                                                         Pageable pageable);
}
