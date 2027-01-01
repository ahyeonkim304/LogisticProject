package com.logis.wms.repository;

import com.logis.wms.entity.InventoryLog;
import com.logis.wms.enums.MovementType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface InventoryLogRepository extends JpaRepository<InventoryLog, Long> {

    boolean existsByLocation_Id(Long locationId);

    List<InventoryLog> findByReferenceTypeAndReferenceIdOrderByIdAsc(String referenceType, Long referenceId);

    @Query("SELECT COALESCE(SUM(l.quantity), 0) FROM InventoryLog l WHERE l.type = :type " +
           "AND (:accountId IS NULL OR l.product.account.id = :accountId)")
    long sumByType(@Param("type") MovementType type, @Param("accountId") Long accountId);

    // 기간(from 이상, to 미만)은 항상 값을 넣는다. PostgreSQL은 비어 있는 날짜의 형식을 알지 못해 오류를 낸다.
    String WHERE = "WHERE (:kw IS NULL OR UPPER(p.sku) LIKE :kw OR UPPER(p.name) LIKE :kw) " +
            "AND (:accId IS NULL OR p.account.id = :accId) AND (:type IS NULL OR l.type = :type) " +
            "AND (:ref IS NULL OR l.referenceType = :ref) AND l.createdAt >= :st AND l.createdAt < :et";

    @Query(value = "SELECT l FROM InventoryLog l JOIN FETCH l.product p LEFT JOIN FETCH l.location LEFT JOIN FETCH p.account "
            + WHERE + " ORDER BY l.createdAt DESC, l.id DESC",
           countQuery = "SELECT COUNT(l) FROM InventoryLog l JOIN l.product p " + WHERE)
    Page<InventoryLog> searchHistory(@Param("kw") String kw, @Param("accId") Long accId,
                                     @Param("type") MovementType type, @Param("ref") String ref,
                                     @Param("st") LocalDateTime st, @Param("et") LocalDateTime et,
                                     Pageable pageable);
}
