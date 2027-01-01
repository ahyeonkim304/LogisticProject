package com.logis.wms.repository;

import com.logis.wms.entity.Order;
import com.logis.wms.enums.OrderStatus;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, Long> {

    List<Order> findByStatusAndDeletedFalse(OrderStatus status);
    long countByStatusAndDeletedFalse(OrderStatus status);
    long countByAccount_IdAndStatusAndDeletedFalse(Long accountId, OrderStatus status);

    // 팔레트에 없는데 출고 준비로 남은 예전 주문을 입고 완료로 돌려 다시 처리할 수 있게 한다
    @Modifying
    @Query("UPDATE Order o SET o.status = com.logis.wms.enums.OrderStatus.INBOUND_COMPLETED " +
           "WHERE o.status = com.logis.wms.enums.OrderStatus.READY_TO_SHIP " +
           "AND NOT EXISTS (SELECT po.id FROM PalletOrder po WHERE po.order = o)")
    int releaseReadyWithoutPallet();

    @Query("SELECT o FROM Order o WHERE o.deleted = false " +
           "AND (:accountId IS NULL OR o.account.id = :accountId) AND o.status IN :statuses " +
           "AND (:kw IS NULL OR UPPER(o.orderNo) LIKE :kw OR UPPER(o.customerName) LIKE :kw)")
    Page<Order> searchOrders(@Param("kw") String kw, @Param("accountId") Long accountId,
                             @Param("statuses") Collection<OrderStatus> statuses, Pageable pageable);
}
