package com.logis.wms.repository;

import com.logis.wms.entity.PalletOrder;
import com.logis.wms.enums.PalletStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PalletOrderRepository extends JpaRepository<PalletOrder, Long> {

    List<PalletOrder> findByPalletId(Long palletId);

    boolean existsByOrder_IdAndPallet_StatusNot(Long orderId, PalletStatus status);
}
