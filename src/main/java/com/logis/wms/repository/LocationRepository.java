package com.logis.wms.repository;

import com.logis.wms.entity.Location;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface LocationRepository extends JpaRepository<Location, Long> {

    List<Location> findAllByOrderByTypeAscCodeAsc();
    List<Location> findByAccount_IdOrderByTypeAscCodeAsc(Long accountId);

    boolean existsByParent_Id(Long parentId);
    boolean existsByAccount_IdAndCode(Long accountId, String code);
    boolean existsByAccount_IdAndCodeAndIdNot(Long accountId, String code, Long id);

    // 존별 빈 사용률. 한 빈에 상품이 여러 개 있어도 빈은 한 번만 센다. (accountId가 0이면 전체 화주)
    @Query(value =
        "SELECT CASE WHEN :accountId = 0 THEN COALESCE(a.company_name, a.username, '화주 없음') || ' · ' || z.name ELSE z.name END AS zone_name, " +
        "COUNT(DISTINCT b.id) AS total_bins, " +
        "COUNT(DISTINCT CASE WHEN i.quantity > 0 THEN b.id END) AS occupied_bins " +
        "FROM location b " +
        "JOIN location rack ON b.parent_id = rack.id " +
        "JOIN location z ON rack.parent_id = z.id " +
        "LEFT JOIN account a ON a.id = b.account_id " +
        "LEFT JOIN inventory i ON i.location_id = b.id " +
        "WHERE b.type = 'BIN' AND z.type = 'ZONE' AND (:accountId = 0 OR b.account_id = :accountId) " +
        "GROUP BY z.id, z.name, a.company_name, a.username ORDER BY 1",
        nativeQuery = true)
    List<Object[]> findZoneCapacityRaw(@Param("accountId") long accountId);
}
