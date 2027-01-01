package com.logis.wms.controller;

import com.logis.auth.dto.SessionUser;
import com.logis.wms.dto.location.LocationRequestDto;
import com.logis.wms.dto.location.LocationResponseDto;
import com.logis.wms.service.LocationService;
import java.util.List;
import javax.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/locations")
@RequiredArgsConstructor
public class LocationController {

    private final LocationService locationService;

    @GetMapping
    public ResponseEntity<List<LocationResponseDto>> getLocations(@RequestParam(required = false) Long accountId, @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(locationService.getLocations(user.scope(accountId)));
    }

    @PostMapping
    public ResponseEntity<Void> create(@Valid @RequestBody LocationRequestDto dto, @SessionAttribute("user") SessionUser user) {
        locationService.createLocation(dto, user.ownerId());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}")
    public ResponseEntity<Void> update(@PathVariable Long id, @Valid @RequestBody LocationRequestDto dto, @SessionAttribute("user") SessionUser user) {
        locationService.updateLocation(id, dto, user.ownerId());
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/toggle")
    public ResponseEntity<Void> toggle(@PathVariable Long id, @SessionAttribute("user") SessionUser user) {
        locationService.toggleActive(id, user.ownerId());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id, @SessionAttribute("user") SessionUser user) {
        locationService.deleteLocation(id, user.ownerId());
        return ResponseEntity.noContent().build();
    }

}
