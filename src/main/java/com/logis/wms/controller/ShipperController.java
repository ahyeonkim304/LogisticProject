package com.logis.wms.controller;

import com.logis.auth.dto.SessionUser;
import com.logis.auth.service.AccountService;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/shippers")
@RequiredArgsConstructor
public class ShipperController {

    private final AccountService accountService;

    @GetMapping
    public ResponseEntity<List<Map<String, Object>>> shippers(@SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(accountService.getShippers().stream()
                .filter(a -> user.isAdmin() || a.getId().equals(user.getId()))
                .map(a -> Map.<String, Object>of("id", a.getId(), "name", a.getDisplayName()))
                .collect(Collectors.toList()));
    }

}
