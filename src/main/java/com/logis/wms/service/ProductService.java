package com.logis.wms.service;

import com.logis.auth.entity.Account;
import com.logis.auth.service.AccountService;
import com.logis.wms.dto.product.ProductRequestDto;
import com.logis.wms.dto.product.ProductResponseDto;
import com.logis.wms.entity.Inventory;
import com.logis.wms.entity.Product;
import com.logis.wms.repository.InventoryRepository;
import com.logis.wms.repository.OrderItemRepository;
import com.logis.wms.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class ProductService {

    private static final Long NO_ORDER = -1L;
    private static final Long NEW_PRODUCT = -1L;

    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;
    private final OrderItemRepository orderItemRepository;
    private final AccountService accountService;

    // 키워드·화주로 상품을 조회한다. 현재고, 예약 수량, 로케이션을 함께 보여준다.
    @Transactional(readOnly = true)
    public Page<ProductResponseDto> getProducts(String keyword, Long accountId, Pageable pageable) {
        boolean search = keyword != null && !keyword.isBlank();
        Page<Product> page;
        if (accountId != null) {
            page = search ? productRepository.searchByKeywordAndAccount(keyword.trim(), accountId, pageable)
                          : productRepository.findByAccount_IdAndDeletedFalse(accountId, pageable);
        } else {
            page = search ? productRepository.searchByKeyword(keyword.trim(), pageable)
                          : productRepository.findByDeletedFalse(pageable);
        }
        return page.map(this::toDto);
    }

    // 선택 목록에 쓰는 전체 상품
    @Transactional(readOnly = true)
    public List<ProductResponseDto> getAllProducts(Long accountId) {
        List<Product> products = accountId != null
                ? productRepository.findByAccount_IdAndDeletedFalse(accountId)
                : productRepository.findByDeletedFalse();
        return products.stream().map(this::toDto).collect(Collectors.toList());
    }

    // SKU는 화주 안에서만 겹치지 않으면 된다
    public ProductResponseDto createProduct(ProductRequestDto dto, Long ownerId) {
        Account account = accountService.resolveShipper(ownerId, dto.getAccountId());
        String sku = dto.getSku().trim();
        productRepository.findFirstBySkuAndAccount_Id(sku, account.getId()).ifPresent(p -> {
            throw new IllegalArgumentException(Boolean.TRUE.equals(p.getDeleted())
                    ? "삭제한 상품이 쓰던 SKU라 다시 쓸 수 없습니다: " + sku : "이미 등록된 SKU입니다: " + sku);
        });
        if (productRepository.countSameCode(account.getId(), NEW_PRODUCT, sku) > 0)
            throw new IllegalArgumentException("다른 상품의 바코드나 SKU와 같은 SKU입니다: " + sku);
        Product product = new Product();
        product.setSku(sku);
        product.setAccount(account);
        product.setDeleted(false);
        apply(product, dto);
        return toDto(productRepository.save(product));
    }

    // SKU와 화주는 바꿀 수 없다
    public ProductResponseDto updateProduct(Long id, ProductRequestDto dto, Long ownerId) {
        Product product = findOwned(id, ownerId);
        apply(product, dto);
        return toDto(productRepository.save(product));
    }

    // 재고나 처리 중인 주문이 있으면 삭제할 수 없다
    public void deleteProduct(Long id, Long ownerId) {
        Product product = findOwned(id, ownerId);
        if (stockOf(id) != 0) throw new IllegalStateException("재고가 남아 있는 상품은 삭제할 수 없습니다.");
        if (orderItemRepository.sumReserved(id, NO_ORDER) > 0)
            throw new IllegalStateException("처리 중인 주문이 있는 상품은 삭제할 수 없습니다.");
        product.setDeleted(true);
    }

    // 삭제되지 않은 상품을 찾고, 화주라면 자기 상품인지 확인한다
    Product findOwned(Long id, Long ownerId) {
        if (id == null) throw new IllegalArgumentException("상품을 선택해 주세요.");
        Product product = productRepository.findById(id)
                .filter(p -> Boolean.FALSE.equals(p.getDeleted()))
                .orElseThrow(() -> new IllegalArgumentException("상품을 찾을 수 없습니다."));
        if (ownerId != null && (product.getAccount() == null || !ownerId.equals(product.getAccount().getId())))
            throw new IllegalStateException("접근 권한이 없습니다.");
        return product;
    }

    long stockOf(Long productId) {
        Long qty = inventoryRepository.sumQuantityByProductId(productId);
        return qty != null ? qty : 0;
    }

    private void apply(Product product, ProductRequestDto dto) {
        String barcode = dto.getBarcode() == null || dto.getBarcode().isBlank() ? null : dto.getBarcode().trim();
        if (barcode != null && product.getAccount() != null
                && productRepository.countSameCode(product.getAccount().getId(), product.getId() != null ? product.getId() : NEW_PRODUCT, barcode) > 0)
            throw new IllegalArgumentException("다른 상품이 쓰는 바코드입니다: " + barcode);
        product.setBarcode(barcode);
        product.setName(dto.getName());
        product.setCategory(dto.getCategory());
        product.setUnit(dto.getUnit());
        product.setDescription(dto.getDescription());
        product.setSafetyStock(dto.getSafetyStock() != null ? dto.getSafetyStock() : 0);
    }

    private ProductResponseDto toDto(Product p) {
        List<Inventory> stocks = inventoryRepository.findByProduct_IdOrderByIdAsc(p.getId());
        return new ProductResponseDto(p, stocks.stream().mapToLong(Inventory::getQuantity).sum(),
                orderItemRepository.sumReserved(p.getId(), NO_ORDER),
                stocks.stream().map(i -> i.getLocation().getCode() + " " + i.getQuantity()).collect(Collectors.toList()));
    }
}
