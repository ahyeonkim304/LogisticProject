package com.logis.wms.controller;

import com.logis.auth.dto.SessionUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import com.logis.wms.dto.common.HoldReasonDto;
import com.logis.wms.dto.order.BulkOrderResult;
import com.logis.wms.dto.order.OrderCreateDto;
import com.logis.wms.dto.order.OrderResponseDto;
import com.logis.wms.enums.OrderStatus;
import com.logis.wms.service.OrderService;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @GetMapping
    public ResponseEntity<Page<OrderResponseDto>> getOrders(@RequestParam(required = false) List<OrderStatus> status, @RequestParam(required = false) String keyword, @RequestParam(required = false) Long accountId, @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(orderService.getOrders(status, user.scope(accountId), keyword, pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<OrderResponseDto> getOrder(@PathVariable Long id, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(orderService.getOrder(id, user.ownerId()));
    }

    @PostMapping
    public ResponseEntity<OrderResponseDto> create(@Valid @RequestBody OrderCreateDto dto, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(orderService.createOrder(dto, user.ownerId()));
    }

    @PutMapping("/{id}")
    public ResponseEntity<OrderResponseDto> update(@PathVariable Long id, @Valid @RequestBody OrderCreateDto dto, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(orderService.updateOrder(id, dto, user.ownerId()));
    }

    @PostMapping("/bulk")
    public ResponseEntity<BulkOrderResult> bulkCreate(@RequestParam("file") MultipartFile file, @RequestParam(required = false) Long accountId, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(orderService.bulkCreateOrders(file, user.ownerId(), accountId));
    }

    @GetMapping("/template")
    public ResponseEntity<byte[]> template() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("주문 업로드 양식.xlsx", StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(orderService.createTemplate());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, @SessionAttribute("user") SessionUser user) {
        orderService.deleteOrder(id, user.ownerId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/hold")
    public ResponseEntity<Void> hold(@PathVariable Long id, @RequestBody(required = false) HoldReasonDto body, @SessionAttribute("user") SessionUser user) {
        orderService.holdOrder(id, body != null ? body.getReason() : null, user.ownerId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/resume")
    public ResponseEntity<Void> resume(@PathVariable Long id, @SessionAttribute("user") SessionUser user) {
        orderService.resumeOrder(id, user.ownerId());
        return ResponseEntity.noContent().build();
    }

}
