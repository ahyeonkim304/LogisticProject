package com.logis.wms.repository;

import com.logis.wms.entity.Pallet;
import com.logis.wms.enums.PalletStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;

public interface PalletRepository extends JpaRepository<Pallet, Long> {

    @Query("SELECT p FROM Pallet p WHERE p.status IN :statuses AND (:accountId IS NULL OR p.account.id = :accountId)")
    Page<Pallet> search(@Param("accountId") Long accountId, @Param("statuses") Collection<PalletStatus> statuses, Pageable pageable);
}
