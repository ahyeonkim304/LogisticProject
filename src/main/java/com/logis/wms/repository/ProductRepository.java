package com.logis.wms.repository;

import com.logis.wms.dto.dashboard.SafetyStockAlertDto;
import com.logis.wms.entity.Product;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {

    Page<Product> findByDeletedFalse(Pageable pageable);
    List<Product> findByDeletedFalse();
    Optional<Product> findBySkuAndDeletedFalse(String sku);

    // 스캔했을 때 두 상품이 나오지 않도록, 같은 화주 안에서 바코드나 SKU가 겹치는 다른 상품을 찾는다
    @Query("SELECT COUNT(p) FROM Product p WHERE p.account.id = :accountId AND p.deleted = false AND p.id <> :selfId " +
           "AND (UPPER(p.barcode) = UPPER(:code) OR UPPER(p.sku) = UPPER(:code))")
    long countSameCode(@Param("accountId") Long accountId, @Param("selfId") Long selfId, @Param("code") String code);

    @Query("SELECT p FROM Product p WHERE p.deleted = false AND (p.sku LIKE %:kw% OR p.name LIKE %:kw% OR p.barcode LIKE %:kw%)")
    Page<Product> searchByKeyword(@Param("kw") String keyword, Pageable pageable);

    Page<Product> findByAccount_IdAndDeletedFalse(Long accountId, Pageable pageable);
    List<Product> findByAccount_IdAndDeletedFalse(Long accountId);
    Optional<Product> findFirstBySkuAndAccount_Id(String sku, Long accountId);
    Optional<Product> findBySkuAndAccount_IdAndDeletedFalse(String sku, Long accountId);

    @Query("SELECT p FROM Product p WHERE p.account.id = :accountId AND p.deleted = false " +
           "AND (p.sku LIKE %:kw% OR p.name LIKE %:kw% OR p.barcode LIKE %:kw%)")
    Page<Product> searchByKeywordAndAccount(@Param("kw") String keyword,
                                            @Param("accountId") Long accountId,
                                            Pageable pageable);

    @Query("SELECT new com.logis.wms.dto.dashboard.SafetyStockAlertDto(p.id, p.name, p.sku, " +
           "COALESCE((SELECT SUM(i.quantity) FROM Inventory i WHERE i.product = p), 0L), p.safetyStock) " +
           "FROM Product p WHERE p.deleted = false AND p.safetyStock IS NOT NULL AND p.safetyStock > 0 " +
           "AND COALESCE((SELECT SUM(i.quantity) FROM Inventory i WHERE i.product = p), 0L) < p.safetyStock " +
           "ORDER BY (p.safetyStock - COALESCE((SELECT SUM(i.quantity) FROM Inventory i WHERE i.product = p), 0L)) DESC")
    List<SafetyStockAlertDto> findSafetyStockAlerts();

    @Query("SELECT new com.logis.wms.dto.dashboard.SafetyStockAlertDto(p.id, p.name, p.sku, " +
           "COALESCE((SELECT SUM(i.quantity) FROM Inventory i WHERE i.product = p), 0L), p.safetyStock) " +
           "FROM Product p WHERE p.account.id = :accountId AND p.deleted = false " +
           "AND p.safetyStock IS NOT NULL AND p.safetyStock > 0 " +
           "AND COALESCE((SELECT SUM(i.quantity) FROM Inventory i WHERE i.product = p), 0L) < p.safetyStock " +
           "ORDER BY (p.safetyStock - COALESCE((SELECT SUM(i.quantity) FROM Inventory i WHERE i.product = p), 0L)) DESC")
    List<SafetyStockAlertDto> findSafetyStockAlertsByAccount(@Param("accountId") Long accountId);
}
