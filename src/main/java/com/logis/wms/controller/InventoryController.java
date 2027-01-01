package com.logis.wms.controller;

import com.logis.auth.dto.SessionUser;
import com.logis.wms.dto.inventory.InventoryLogDto;
import com.logis.wms.dto.inventory.StockAddRequestDto;
import com.logis.wms.dto.inventory.StockAdjustRequestDto;
import com.logis.wms.enums.MovementType;
import com.logis.wms.service.InventoryService;
import java.time.LocalDate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/inventory")
@RequiredArgsConstructor
public class InventoryController {

    private final InventoryService inventoryService;

    @GetMapping("/history")
    public ResponseEntity<Page<InventoryLogDto>> history(@RequestParam(required = false) String keyword, @RequestParam(required = false) Long accountId, @RequestParam(required = false) MovementType type, @RequestParam(required = false) String reference, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @PageableDefault(size = 20) Pageable pageable, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(inventoryService.getHistory(keyword, user.scope(accountId), type, reference, from, to,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize())));
    }

    @PostMapping("/register")
    public ResponseEntity<Void> register(@RequestBody StockAddRequestDto dto, @SessionAttribute("user") SessionUser user) {
        inventoryService.registerStock(dto, user.ownerId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/receive")
    public ResponseEntity<Void> receive(@RequestBody StockAddRequestDto dto, @SessionAttribute("user") SessionUser user) {
        inventoryService.receive(dto, user.ownerId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/adjust")
    public ResponseEntity<Void> adjust(@RequestBody StockAdjustRequestDto dto, @SessionAttribute("user") SessionUser user) {
        inventoryService.adjust(dto, user.ownerId());
        return ResponseEntity.noContent().build();
    }

}
