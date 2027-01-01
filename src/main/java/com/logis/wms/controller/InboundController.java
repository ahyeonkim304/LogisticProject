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
import com.logis.wms.dto.inbound.ScanRequestDto;
import com.logis.wms.service.InboundService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/inbound")
@RequiredArgsConstructor
public class InboundController {

    private final InboundService inboundService;
    private final OrderService orderService;

    @GetMapping("/pending")
    public ResponseEntity<Page<OrderResponseDto>> pending(@RequestParam(required = false) Long accountId, @RequestParam(required = false) String keyword, @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(orderService.getOrders(List.of(OrderStatus.INBOUND_PENDING), user.scope(accountId), keyword, pageable));
    }

    @GetMapping("/held")
    public ResponseEntity<Page<OrderResponseDto>> held(@RequestParam(required = false) Long accountId, @RequestParam(required = false) String keyword, @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(orderService.getOrders(List.of(OrderStatus.INBOUND_HOLD), user.scope(accountId), keyword, pageable));
    }

    @GetMapping("/completed")
    public ResponseEntity<Page<OrderResponseDto>> completed(@RequestParam(required = false) Long accountId, @RequestParam(required = false) String keyword, @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(orderService.getOrders(List.of(OrderStatus.INBOUND_COMPLETED), user.scope(accountId), keyword, pageable));
    }

    @PostMapping("/{id}/start")
    public ResponseEntity<OrderResponseDto> start(@PathVariable Long id, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(inboundService.startInbound(id, user.ownerId()));
    }

    @PostMapping("/{id}/complete")
    public ResponseEntity<OrderResponseDto> complete(@PathVariable Long id, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(inboundService.completeInbound(id, user.ownerId()));
    }

    @PostMapping("/{id}/hold")
    public ResponseEntity<OrderResponseDto> hold(@PathVariable Long id, @RequestBody(required = false) HoldReasonDto body, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(inboundService.holdInbound(id, body != null ? body.getReason() : null, user.ownerId()));
    }

    @PostMapping("/{id}/resume")
    public ResponseEntity<OrderResponseDto> resume(@PathVariable Long id, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(inboundService.resumeInbound(id, user.ownerId()));
    }

    @PostMapping("/{id}/scan")
    public ResponseEntity<OrderResponseDto> scan(@PathVariable Long id, @RequestBody ScanRequestDto dto, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(inboundService.scan(id, dto, user.ownerId()));
    }

}
