package com.logis.wms.dto.product;

import com.logis.wms.entity.Product;
import lombok.Getter;

import java.util.List;

@Getter
public class ProductResponseDto {
    private final Long id;
    private final Long accountId;
    private final String accountName;
    private final String sku;
    private final String name;
    private final String barcode;
    private final String category;
    private final String unit;
    private final String description;
    private final Integer safetyStock;
    private final long currentStock;
    private final long reserved;            // 아직 출고하지 않은 주문 수량
    private final List<String> locations;   // 예: "B-1 50"

    public ProductResponseDto(Product p, long currentStock, long reserved, List<String> locations) {
        this.id = p.getId();
        this.accountId = p.getAccount() != null ? p.getAccount().getId() : null;
        this.accountName = p.getAccount() != null ? p.getAccount().getDisplayName() : null;
        this.sku = p.getSku();
        this.name = p.getName();
        this.barcode = p.getBarcode();
        this.category = p.getCategory();
        this.unit = p.getUnit();
        this.description = p.getDescription();
        this.safetyStock = p.getSafetyStock() != null ? p.getSafetyStock() : 0;
        this.currentStock = currentStock;
        this.reserved = reserved;
        this.locations = locations;
    }

    // 새 주문에 쓸 수 있는 수량
    public long getAvailable() {
        return currentStock - reserved;
    }
}
