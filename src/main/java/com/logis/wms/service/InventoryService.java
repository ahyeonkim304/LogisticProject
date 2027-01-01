package com.logis.wms.service;

import com.logis.wms.dto.inventory.InventoryLogDto;
import com.logis.wms.dto.inventory.StockAddRequestDto;
import com.logis.wms.dto.inventory.StockAdjustRequestDto;
import com.logis.wms.entity.Inventory;
import com.logis.wms.entity.InventoryLog;
import com.logis.wms.entity.Location;
import com.logis.wms.entity.Product;
import com.logis.wms.enums.LocationType;
import com.logis.wms.enums.MovementType;
import com.logis.wms.repository.InventoryLogRepository;
import com.logis.wms.repository.InventoryRepository;
import com.logis.wms.repository.LocationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Transactional
public class InventoryService {

    private static final int KST = 9;
    private static final int MAX_QUANTITY = 1_000_000;

    private final InventoryRepository inventoryRepository;
    private final InventoryLogRepository inventoryLogRepository;
    private final LocationRepository locationRepository;
    private final ProductService productService;

    // 상품을 로케이션에 처음 연결하고 시작 수량을 넣는다. 수량 0이면 연결만 한다.
    public void registerStock(StockAddRequestDto dto, Long ownerId) {
        Product product = productService.findOwned(dto.getProductId(), ownerId);
        Location location = findBin(product, dto.getLocationId());
        if (dto.getQuantity() < 0 || dto.getQuantity() > MAX_QUANTITY)
            throw new IllegalArgumentException("수량은 0 이상 1,000,000 이하로 입력해 주세요.");
        if (inventoryRepository.findByProduct_IdAndLocation_Id(product.getId(), location.getId()).isPresent())
            throw new IllegalStateException("이미 연결된 로케이션입니다. 수량을 늘리려면 상품 입고를 이용해 주세요.");
        inventoryRepository.save(newInventory(product, location, dto.getQuantity()));
        if (dto.getQuantity() > 0) saveLog(product, location, MovementType.INBOUND, dto.getQuantity(), "INITIAL", dto.getMemo());
    }

    // 상품 입고: 로케이션 재고를 늘린다. 연결된 적이 없는 빈이면 새로 연결한다.
    public void receive(StockAddRequestDto dto, Long ownerId) {
        Product product = productService.findOwned(dto.getProductId(), ownerId);
        Location location = findBin(product, dto.getLocationId());
        if (dto.getQuantity() < 1 || dto.getQuantity() > MAX_QUANTITY)
            throw new IllegalArgumentException("입고 수량은 1 이상 1,000,000 이하로 입력해 주세요.");
        Inventory inventory = inventoryRepository.findByProduct_IdAndLocation_Id(product.getId(), location.getId())
                .orElseGet(() -> newInventory(product, location, 0));
        inventory.setQuantity(inventory.getQuantity() + dto.getQuantity());
        inventoryRepository.save(inventory);
        saveLog(product, location, MovementType.INBOUND, dto.getQuantity(), "RECEIVING", dto.getMemo());
    }

    // 실사 결과나 파손처럼 입출고가 아닌 이유로 수량을 맞춘다
    public void adjust(StockAdjustRequestDto dto, Long ownerId) {
        Product product = productService.findOwned(dto.getProductId(), ownerId);
        if (dto.getQuantity() == 0 || Math.abs(dto.getQuantity()) > MAX_QUANTITY)
            throw new IllegalArgumentException("조정 수량은 0이 아닌 값으로 입력해 주세요.");
        if (dto.getReason() == null || dto.getReason().isBlank()) throw new IllegalArgumentException("조정 사유를 입력해 주세요.");
        if (dto.getLocationId() == null) throw new IllegalArgumentException("로케이션을 선택해 주세요.");
        Inventory inventory = inventoryRepository.findByProduct_IdAndLocation_Id(product.getId(), dto.getLocationId())
                .orElseThrow(() -> new IllegalStateException("이 로케이션에는 해당 상품이 연결되어 있지 않습니다."));
        int next = inventory.getQuantity() + dto.getQuantity();
        if (next < 0) throw new IllegalStateException("현재 수량(" + inventory.getQuantity() + "개)보다 많이 뺄 수 없습니다.");
        inventory.setQuantity(next);
        saveLog(product, inventory.getLocation(), MovementType.ADJUSTMENT, dto.getQuantity(), "ADJUST", dto.getReason());
    }

    // 재고 이력. 날짜는 한국 날짜로 받고, 저장된 UTC에 맞춰 조회한다.
    @Transactional(readOnly = true)
    public Page<InventoryLogDto> getHistory(String keyword, Long accountId, MovementType type, String reference,
                                            LocalDate from, LocalDate to, Pageable pageable) {
        String kw = keyword != null && !keyword.isBlank() ? "%" + keyword.trim().toUpperCase() + "%" : null;
        LocalDateTime st = (from != null ? from : LocalDate.of(2000, 1, 1)).atStartOfDay().minusHours(KST);
        LocalDateTime et = (to != null ? to.plusDays(1) : LocalDate.of(2100, 1, 1)).atStartOfDay().minusHours(KST);
        return inventoryLogRepository.searchHistory(kw, accountId, type, reference, st, et, pageable).map(InventoryLogDto::from);
    }

    // 재고는 사용 중인 빈에만 넣고, 상품과 빈의 화주가 같아야 한다
    private Location findBin(Product product, Long locationId) {
        if (locationId == null) throw new IllegalArgumentException("로케이션을 선택해 주세요.");
        Location location = locationRepository.findById(locationId)
                .orElseThrow(() -> new IllegalArgumentException("로케이션을 찾을 수 없습니다."));
        if (product.getAccount() == null) throw new IllegalStateException("화주가 없는 상품에는 재고를 넣을 수 없습니다.");
        if (location.getAccount() == null || !product.getAccount().getId().equals(location.getAccount().getId()))
            throw new IllegalStateException("상품과 로케이션의 화주가 다릅니다.");
        if (location.getType() != LocationType.BIN) throw new IllegalStateException("재고는 빈(BIN)에만 넣을 수 있습니다.");
        if (!Boolean.TRUE.equals(location.getActive())) throw new IllegalStateException("비활성 로케이션에는 재고를 넣을 수 없습니다.");
        return location;
    }

    private Inventory newInventory(Product product, Location location, int quantity) {
        Inventory inventory = new Inventory();
        inventory.setProduct(product);
        inventory.setLocation(location);
        inventory.setQuantity(quantity);
        return inventory;
    }

    private void saveLog(Product product, Location location, MovementType type, int quantity, String reference, String memo) {
        InventoryLog log = new InventoryLog();
        log.setProduct(product);
        log.setLocation(location);
        log.setType(type);
        log.setQuantity(quantity);
        log.setReferenceType(reference);
        log.setMemo(memo);
        log.setCreatedAt(LocalDateTime.now());
        inventoryLogRepository.save(log);
    }
}
