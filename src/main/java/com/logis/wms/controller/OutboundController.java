package com.logis.wms.controller;

import com.logis.auth.dto.SessionUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import com.logis.wms.dto.common.HoldReasonDto;
import com.logis.wms.dto.order.OrderResponseDto;
import com.logis.wms.enums.OrderStatus;
import com.logis.wms.service.OrderService;
import java.util.List;
import com.logis.wms.service.OutboundService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/outbound")
@RequiredArgsConstructor
public class OutboundController {

    private final OutboundService outboundService;
    private final OrderService orderService;

    @GetMapping("/ready")
    public ResponseEntity<Page<OrderResponseDto>> ready(@RequestParam(required = false) Long accountId, @RequestParam(required = false) String keyword, @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(orderService.getOrders(List.of(OrderStatus.INBOUND_COMPLETED), user.scope(accountId), keyword, pageable));
    }

    @GetMapping("/pending")
    public ResponseEntity<Page<OrderResponseDto>> pending(@RequestParam(required = false) Long accountId, @RequestParam(required = false) String keyword, @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(orderService.getOrders(List.of(OrderStatus.OUTBOUND_PENDING), user.scope(accountId), keyword, pageable));
    }

    @GetMapping("/held")
    public ResponseEntity<Page<OrderResponseDto>> held(@RequestParam(required = false) Long accountId, @RequestParam(required = false) String keyword, @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(orderService.getOrders(List.of(OrderStatus.OUTBOUND_HOLD), user.scope(accountId), keyword, pageable));
    }

    @GetMapping("/completed")
    public ResponseEntity<Page<OrderResponseDto>> completed(@RequestParam(required = false) Long accountId, @RequestParam(required = false) String keyword, @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(orderService.getOrders(List.of(OrderStatus.OUTBOUND_COMPLETED), user.scope(accountId), keyword, pageable));
    }

    @GetMapping("/shipped")
    public ResponseEntity<Page<OrderResponseDto>> shipped(@RequestParam(required = false) Long accountId, @RequestParam(required = false) String keyword, @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(orderService.getOrders(List.of(OrderStatus.SHIPPED), user.scope(accountId), keyword, pageable));
    }

    @PostMapping("/{id}/start")
    public ResponseEntity<OrderResponseDto> start(@PathVariable Long id, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(outboundService.startOutbound(id, user.ownerId()));
    }

    @PostMapping("/{id}/complete")
    public ResponseEntity<OrderResponseDto> complete(@PathVariable Long id, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(outboundService.completeOutbound(id, user.ownerId()));
    }

    @PostMapping("/{id}/hold")
    public ResponseEntity<OrderResponseDto> hold(@PathVariable Long id, @RequestBody(required = false) HoldReasonDto body, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(outboundService.holdOutbound(id, body != null ? body.getReason() : null, user.ownerId()));
    }

    @PostMapping("/{id}/resume")
    public ResponseEntity<OrderResponseDto> resume(@PathVariable Long id, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(outboundService.resumeOutbound(id, user.ownerId()));
    }

    @PostMapping("/{id}/ship")
    public ResponseEntity<OrderResponseDto> ship(@PathVariable Long id, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(outboundService.shipOrder(id, user.ownerId()));
    }

}
