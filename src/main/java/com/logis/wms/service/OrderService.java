package com.logis.wms.service;

import com.logis.auth.entity.Account;
import com.logis.auth.service.AccountService;
import com.logis.wms.dto.order.BulkOrderResult;
import com.logis.wms.dto.order.OrderCreateDto;
import com.logis.wms.dto.order.OrderItemDto;
import com.logis.wms.dto.order.OrderResponseDto;
import com.logis.wms.entity.Order;
import com.logis.wms.entity.OrderItem;
import com.logis.wms.entity.Product;
import com.logis.wms.enums.OrderStatus;
import com.logis.wms.repository.InventoryRepository;
import com.logis.wms.repository.OrderItemRepository;
import com.logis.wms.repository.OrderRepository;
import com.logis.wms.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

@Service
@RequiredArgsConstructor
@Transactional
public class OrderService {

    private static final int MAX_QUANTITY = 1_000_000;
    // 출고 작업 전이라 내용을 바꾸거나 지울 수 있는 상태
    private static final Set<OrderStatus> EDITABLE = EnumSet.of(OrderStatus.ORDER_CREATED, OrderStatus.INBOUND_PENDING);
    private static final Set<OrderStatus> HOLDABLE = EnumSet.of(OrderStatus.ORDER_CREATED, OrderStatus.INBOUND_PENDING, OrderStatus.INBOUND_COMPLETED);

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final ProductRepository productRepository;
    private final InventoryRepository inventoryRepository;
    private final ProductService productService;
    private final AccountService accountService;

    @Transactional(readOnly = true)
    public Page<OrderResponseDto> getOrders(Collection<OrderStatus> statuses, Long accountId, String keyword, Pageable pageable) {
        String kw = keyword != null && !keyword.isBlank() ? "%" + keyword.trim().toUpperCase() + "%" : null;
        Collection<OrderStatus> target = statuses == null || statuses.isEmpty() ? Arrays.asList(OrderStatus.values()) : statuses;
        return orderRepository.searchOrders(kw, accountId, target, pageable).map(OrderResponseDto::from);
    }

    @Transactional(readOnly = true)
    public OrderResponseDto getOrder(Long id, Long ownerId) {
        return OrderResponseDto.from(findOwned(id, ownerId));
    }

    // 주문을 등록한다. 가용재고(현재고 − 미출고 주문 수량)가 부족하면 받지 않는다.
    public OrderResponseDto createOrder(OrderCreateDto dto, Long ownerId) {
        Account account = accountService.resolveShipper(ownerId, dto.getAccountId());
        return OrderResponseDto.from(save(new Order(), dto, account));
    }

    public OrderResponseDto updateOrder(Long id, OrderCreateDto dto, Long ownerId) {
        Order order = findOwned(id, ownerId);
        if (!EDITABLE.contains(order.getStatus()))
            throw new IllegalStateException("입고 대기 상태의 주문만 수정할 수 있습니다. (현재: " + order.getStatus().getLabel() + ")");
        if (order.getAccount() == null) throw new IllegalStateException("화주가 없는 주문은 수정할 수 없습니다. 삭제 후 다시 등록해 주세요.");
        return OrderResponseDto.from(save(order, dto, order.getAccount()));
    }

    // 엑셀 한 행이 주문 한 건이다. 잘못된 행은 건너뛰고 이유를 알려준다.
    public BulkOrderResult bulkCreateOrders(MultipartFile file, Long ownerId, Long requestedId) {
        Account account = accountService.resolveShipper(ownerId, requestedId);
        List<String> errors = new ArrayList<>();
        int success = 0;
        try (Workbook wb = WorkbookFactory.create(file.getInputStream())) {
            Sheet sheet = wb.getSheetAt(0);
            DataFormatter text = new DataFormatter();
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null || (text.formatCellValue(row.getCell(0)) + text.formatCellValue(row.getCell(1))).isBlank()) continue;
                try {
                    String sku = text.formatCellValue(row.getCell(1)).trim();
                    Product product = productRepository.findBySkuAndAccount_IdAndDeletedFalse(sku, account.getId())
                            .orElseThrow(() -> new IllegalArgumentException("등록되지 않은 SKU입니다: " + sku));
                    OrderItemDto item = new OrderItemDto();
                    item.setProductId(product.getId());
                    item.setQuantity(readQuantity(row.getCell(2)));
                    OrderCreateDto dto = new OrderCreateDto();
                    dto.setCustomerName(text.formatCellValue(row.getCell(0)).trim());
                    dto.setMemo(text.formatCellValue(row.getCell(3)).trim());
                    dto.setItems(List.of(item));
                    save(new Order(), dto, account);
                    success++;
                } catch (IllegalArgumentException | IllegalStateException e) {
                    errors.add((i + 1) + "행: " + e.getMessage());
                }
            }
        } catch (IOException | RuntimeException e) {
            throw new IllegalArgumentException("엑셀 파일을 읽을 수 없습니다. 양식을 내려받아 다시 작성해 주세요.");
        }
        return new BulkOrderResult(success, errors.size(), errors);
    }

    // 엑셀 업로드 양식
    public byte[] createTemplate() {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("주문");
            String[] heads = {"고객명", "SKU", "수량", "메모"};
            Row head = sheet.createRow(0);
            for (int i = 0; i < heads.length; i++) {
                head.createCell(i).setCellValue(heads[i]);
                sheet.setColumnWidth(i, 20 * 256);
            }
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("양식을 만들지 못했습니다.");
        }
    }

    public void deleteOrder(Long id, Long ownerId) {
        Order order = findOwned(id, ownerId);
        if (!EDITABLE.contains(order.getStatus()))
            throw new IllegalStateException("입고 대기 상태의 주문만 삭제할 수 있습니다. (현재: " + order.getStatus().getLabel() + ")");
        order.setDeleted(true);
    }

    // 주문을 보류하고 원래 상태를 기억한다. 팔레트에 담긴 주문은 먼저 팔레트에서 빼야 한다.
    public void holdOrder(Long id, String reason, Long ownerId) {
        Order order = findOwned(id, ownerId);
        if (!HOLDABLE.contains(order.getStatus()))
            throw new IllegalStateException("이 상태에서는 보류할 수 없습니다. (현재: " + order.getStatus().getLabel() + ")");
        order.setPrevStatus(order.getStatus());
        order.setHoldReason(reason);
        order.setStatus(OrderStatus.ORDER_HOLD);
    }

    public void resumeOrder(Long id, Long ownerId) {
        Order order = findOwned(id, ownerId);
        if (order.getStatus() != OrderStatus.ORDER_HOLD) throw new IllegalStateException("주문 보류 상태가 아닙니다.");
        order.setStatus(order.getPrevStatus() != null ? order.getPrevStatus() : OrderStatus.INBOUND_PENDING);
        order.setPrevStatus(null);
        order.setHoldReason(null);
    }

    // 삭제되지 않은 주문을 찾고, 화주라면 자기 주문인지 확인한다
    Order findOwned(Long id, Long ownerId) {
        Order order = orderRepository.findById(id)
                .filter(o -> Boolean.FALSE.equals(o.getDeleted()))
                .orElseThrow(() -> new IllegalArgumentException("주문을 찾을 수 없습니다."));
        if (ownerId != null && (order.getAccount() == null || !ownerId.equals(order.getAccount().getId())))
            throw new IllegalStateException("접근 권한이 없습니다.");
        return order;
    }

    private Order save(Order order, OrderCreateDto dto, Account account) {
        if (dto.getCustomerName() == null || dto.getCustomerName().isBlank()) throw new IllegalArgumentException("고객명을 입력해 주세요.");
        // 같은 상품은 합치고, 여러 주문이 동시에 들어와도 서로 막히지 않게 상품 번호 순으로 확인한다
        Map<Long, Integer> quantities = new TreeMap<>();
        for (OrderItemDto item : dto.getItems()) {
            if (item.getProductId() == null) throw new IllegalArgumentException("상품을 선택해 주세요.");
            if (item.getQuantity() == null || item.getQuantity() < 1 || item.getQuantity() > MAX_QUANTITY)
                throw new IllegalArgumentException("수량은 1 이상 1,000,000 이하로 입력해 주세요.");
            quantities.merge(item.getProductId(), item.getQuantity(), Integer::sum);
        }
        if (quantities.isEmpty()) throw new IllegalArgumentException("상품을 1개 이상 담아 주세요.");

        List<OrderItem> items = new ArrayList<>();
        quantities.forEach((productId, quantity) -> {
            Product product = productService.findOwned(productId, account.getId());
            inventoryRepository.findByProductIdForUpdate(productId);   // 같은 재고를 두 주문이 동시에 잡지 못하게 잠근다
            long available = productService.stockOf(productId)
                    - orderItemRepository.sumReserved(productId, order.getId() != null ? order.getId() : -1L);
            if (available < quantity)
                throw new IllegalStateException("가용재고가 부족합니다: " + product.getSku() + " (가능 " + Math.max(available, 0) + "개, 요청 " + quantity + "개)");
            OrderItem item = new OrderItem();
            item.setOrder(order);
            item.setProduct(product);
            item.setQuantity(quantity);
            items.add(item);
        });

        order.setAccount(account);
        order.setCustomerName(dto.getCustomerName().trim());
        order.setMemo(dto.getMemo());
        order.getItems().clear();
        order.getItems().addAll(items);
        if (order.getId() != null) return order;
        order.setDeleted(false);
        order.setStatus(OrderStatus.INBOUND_PENDING);
        Order saved = orderRepository.save(order);
        saved.setOrderNo("ORD-" + String.format("%08d", saved.getId()));
        return saved;
    }

    private Integer readQuantity(Cell cell) {
        try {
            double value = cell.getCellType() == CellType.NUMERIC ? cell.getNumericCellValue() : Double.parseDouble(cell.getStringCellValue().trim());
            if (value != Math.rint(value)) throw new NumberFormatException();
            return (int) value;
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("수량은 숫자(정수)로 입력해 주세요.");
        }
    }
}
