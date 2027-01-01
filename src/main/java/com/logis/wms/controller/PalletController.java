package com.logis.wms.controller;

import com.logis.auth.dto.SessionUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import com.logis.wms.dto.pallet.PalletCreateDto;
import com.logis.wms.dto.pallet.PalletResponseDto;
import com.logis.wms.service.PalletService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/pallets")
@RequiredArgsConstructor
public class PalletController {

    private final PalletService palletService;

    @GetMapping
    public ResponseEntity<Page<PalletResponseDto>> getPallets(@RequestParam(defaultValue = "false") boolean shipped, @RequestParam(required = false) Long accountId, @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(palletService.getPallets(shipped, user.scope(accountId), pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<PalletResponseDto> getPallet(@PathVariable Long id, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(palletService.getPallet(id, user.ownerId()));
    }

    @PostMapping
    public ResponseEntity<PalletResponseDto> create(@RequestBody PalletCreateDto dto, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(palletService.createPallet(dto, user.ownerId()));
    }

    @PutMapping("/{id}")
    public ResponseEntity<PalletResponseDto> rename(@PathVariable Long id, @RequestBody PalletCreateDto dto, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(palletService.renamePallet(id, dto.getName(), user.ownerId()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, @SessionAttribute("user") SessionUser user) {
        palletService.deletePallet(id, user.ownerId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/orders/{orderId}")
    public ResponseEntity<PalletResponseDto> addOrder(@PathVariable Long id, @PathVariable Long orderId, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(palletService.addOrder(id, orderId, user.ownerId()));
    }

    @DeleteMapping("/{id}/orders/{orderId}")
    public ResponseEntity<PalletResponseDto> removeOrder(@PathVariable Long id, @PathVariable Long orderId, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(palletService.removeOrder(id, orderId, user.ownerId()));
    }

    @PostMapping("/{id}/outbound")
    public ResponseEntity<PalletResponseDto> ship(@PathVariable Long id, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(palletService.ship(id, user.ownerId()));
    }

}
