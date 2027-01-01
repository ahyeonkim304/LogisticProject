package com.logis.wms.service;

import com.logis.auth.service.AccountService;
import com.logis.wms.dto.order.OrderResponseDto;
import com.logis.wms.dto.pallet.PalletCreateDto;
import com.logis.wms.dto.pallet.PalletResponseDto;
import com.logis.wms.dto.pallet.PickingItemDto;
import com.logis.wms.entity.Inventory;
import com.logis.wms.entity.InventoryLog;
import com.logis.wms.entity.Order;
import com.logis.wms.entity.OrderItem;
import com.logis.wms.entity.Pallet;
import com.logis.wms.entity.PalletOrder;
import com.logis.wms.entity.Product;
import com.logis.wms.enums.OrderStatus;
import com.logis.wms.enums.PalletStatus;
import com.logis.wms.repository.InventoryLogRepository;
import com.logis.wms.repository.InventoryRepository;
import com.logis.wms.repository.PalletOrderRepository;
import com.logis.wms.repository.PalletRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class PalletService {

    private final PalletRepository palletRepository;
    private final PalletOrderRepository palletOrderRepository;
    private final InventoryRepository inventoryRepository;
    private final InventoryLogRepository inventoryLogRepository;
    private final OrderService orderService;
    private final OutboundService outboundService;
    private final AccountService accountService;

    @Transactional(readOnly = true)
    public Page<PalletResponseDto> getPallets(boolean shipped, Long accountId, Pageable pageable) {
        List<PalletStatus> statuses = shipped ? List.of(PalletStatus.SHIPPED) : List.of(PalletStatus.CREATED, PalletStatus.PACKED);
        return palletRepository.search(accountId, statuses, pageable)
                .map(p -> new PalletResponseDto(p, palletOrderRepository.findByPalletId(p.getId()).size()));
    }

    @Transactional(readOnly = true)
    public PalletResponseDto getPallet(Long id, Long ownerId) {
        return detail(findOwned(id, ownerId));
    }

    // 팔레트를 만들고 PLT-날짜-번호 형식의 코드를 붙인다
    public PalletResponseDto createPallet(PalletCreateDto dto, Long ownerId) {
        Pallet pallet = new Pallet();
        pallet.setAccount(accountService.resolveShipper(ownerId, dto.getAccountId()));
        pallet.setName(blankToNull(dto.getName()));
        palletRepository.save(pallet);
        pallet.setPalletCode(String.format("PLT-%s-%04d",
                LocalDate.now(ZoneId.of("Asia/Seoul")).format(DateTimeFormatter.BASIC_ISO_DATE), pallet.getId()));
        return detail(pallet);
    }

    public PalletResponseDto renamePallet(Long id, String name, Long ownerId) {
        Pallet pallet = findActive(id, ownerId);
        pallet.setName(blankToNull(name));
        return detail(pallet);
    }

    public void deletePallet(Long id, Long ownerId) {
        Pallet pallet = findActive(id, ownerId);
        if (!palletOrderRepository.findByPalletId(id).isEmpty())
            throw new IllegalStateException("주문이 담긴 팔레트는 삭제할 수 없습니다. 주문을 먼저 빼 주세요.");
        palletRepository.delete(pallet);
    }

    // 입고 완료한 같은 화주의 주문만 담는다
    public PalletResponseDto addOrder(Long palletId, Long orderId, Long ownerId) {
        Pallet pallet = findActive(palletId, ownerId);
        Order order = orderService.findOwned(orderId, ownerId);
        if (order.getStatus() != OrderStatus.INBOUND_COMPLETED)
            throw new IllegalStateException("입고 완료한 주문만 담을 수 있습니다. (현재: " + order.getStatus().getLabel() + ")");
        if (order.getAccount() == null) throw new IllegalStateException("화주가 없는 주문은 담을 수 없습니다.");
        if (pallet.getAccount() == null && palletOrderRepository.findByPalletId(palletId).isEmpty()) pallet.setAccount(order.getAccount());
        if (pallet.getAccount() == null || !pallet.getAccount().getId().equals(order.getAccount().getId()))
            throw new IllegalStateException("팔레트와 주문의 화주가 다릅니다.");
        PalletOrder link = new PalletOrder();
        link.setPallet(pallet);
        link.setOrder(order);
        palletOrderRepository.save(link);
        order.setStatus(OrderStatus.READY_TO_SHIP);
        return detail(pallet);
    }

    // 팔레트에서 빼면 주문은 입고 완료로 돌아간다. 이미 출고된 주문은 연결만 끊는다.
    public PalletResponseDto removeOrder(Long palletId, Long orderId, Long ownerId) {
        Pallet pallet = findActive(palletId, ownerId);
        PalletOrder link = palletOrderRepository.findByPalletId(palletId).stream()
                .filter(po -> po.getOrder().getId().equals(orderId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("이 팔레트에 없는 주문입니다."));
        OrderStatus status = link.getOrder().getStatus();
        if (status != OrderStatus.OUTBOUND_COMPLETED && status != OrderStatus.SHIPPED) link.getOrder().setStatus(OrderStatus.INBOUND_COMPLETED);
        palletOrderRepository.delete(link);
        palletOrderRepository.flush();
        return detail(pallet);
    }

    // 출고 확정: 담긴 주문의 재고를 자동으로 차감하고 주문과 팔레트를 출하 완료로 바꾼다
    public PalletResponseDto ship(Long palletId, Long ownerId) {
        Pallet pallet = findActive(palletId, ownerId);
        Map<Long, Order> orders = new LinkedHashMap<>();
        for (PalletOrder link : palletOrderRepository.findByPalletId(palletId)) {
            Order order = link.getOrder();
            if (order.getStatus() != OrderStatus.READY_TO_SHIP)
                throw new IllegalStateException(order.getOrderNo() + " 주문이 출고 준비 상태가 아닙니다. 팔레트에서 빼고 다시 확인해 주세요. (현재: " + order.getStatus().getLabel() + ")");
            orders.put(order.getId(), order);
        }
        if (orders.isEmpty()) throw new IllegalStateException("팔레트에 담긴 주문이 없습니다.");
        outboundService.deduct(orders, "PALLET", palletId);
        orders.values().forEach(o -> o.setStatus(OrderStatus.SHIPPED));
        pallet.setStatus(PalletStatus.SHIPPED);
        pallet.setShippedAt(LocalDateTime.now());
        return detail(pallet);
    }

    private PalletResponseDto detail(Pallet pallet) {
        List<Order> orders = palletOrderRepository.findByPalletId(pallet.getId()).stream().map(PalletOrder::getOrder).collect(Collectors.toList());
        return new PalletResponseDto(pallet, orders.stream().map(OrderResponseDto::from).collect(Collectors.toList()),
                pallet.getStatus() == PalletStatus.SHIPPED ? shippedItems(pallet.getId()) : pickingList(orders));
    }

    // 상품마다 어느 로케이션에서 몇 개를 가져올지 정한다 (실제 차감과 같은 순서)
    private List<PickingItemDto> pickingList(List<Order> orders) {
        Map<Long, Integer> required = new TreeMap<>();
        Map<Long, Product> products = new TreeMap<>();
        orders.forEach(o -> o.getItems().forEach((OrderItem i) -> {
            required.merge(i.getProduct().getId(), i.getQuantity(), Integer::sum);
            products.put(i.getProduct().getId(), i.getProduct());
        }));
        List<PickingItemDto> list = new ArrayList<>();
        required.forEach((productId, quantity) -> {
            Product p = products.get(productId);
            int remaining = quantity;
            for (Inventory inv : inventoryRepository.findByProduct_IdOrderByIdAsc(productId)) {
                int pick = Math.min(remaining, inv.getQuantity());
                if (pick <= 0) continue;
                list.add(new PickingItemDto(p.getSku(), p.getName(), inv.getLocation().getCode(), inv.getLocation().getName(), pick));
                remaining -= pick;
            }
            if (remaining > 0) list.add(new PickingItemDto(p.getSku(), p.getName(), "재고 부족", "", remaining));
        });
        return list;
    }

    private List<PickingItemDto> shippedItems(Long palletId) {
        return inventoryLogRepository.findByReferenceTypeAndReferenceIdOrderByIdAsc("PALLET", palletId).stream()
                .map((InventoryLog l) -> new PickingItemDto(l.getProduct().getSku(), l.getProduct().getName(),
                        l.getLocation() != null ? l.getLocation().getCode() : "-", l.getLocation() != null ? l.getLocation().getName() : "", l.getQuantity()))
                .collect(Collectors.toList());
    }

    private Pallet findOwned(Long id, Long ownerId) {
        Pallet pallet = palletRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("팔레트를 찾을 수 없습니다."));
        if (ownerId != null && (pallet.getAccount() == null || !ownerId.equals(pallet.getAccount().getId())))
            throw new IllegalStateException("접근 권한이 없습니다.");
        return pallet;
    }

    private Pallet findActive(Long id, Long ownerId) {
        Pallet pallet = findOwned(id, ownerId);
        if (pallet.getStatus() == PalletStatus.SHIPPED) throw new IllegalStateException("이미 출하된 팔레트입니다.");
        return pallet;
    }

    private String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
