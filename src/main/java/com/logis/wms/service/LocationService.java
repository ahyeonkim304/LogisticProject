package com.logis.wms.service;

import com.logis.auth.entity.Account;
import com.logis.auth.service.AccountService;
import com.logis.wms.dto.location.LocationRequestDto;
import com.logis.wms.dto.location.LocationResponseDto;
import com.logis.wms.entity.Location;
import com.logis.wms.enums.LocationType;
import com.logis.wms.repository.InventoryLogRepository;
import com.logis.wms.repository.InventoryRepository;
import com.logis.wms.repository.LocationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class LocationService {

    private final LocationRepository locationRepository;
    private final AccountService accountService;
    private final InventoryRepository inventoryRepository;
    private final InventoryLogRepository inventoryLogRepository;

    // 로케이션 목록을 타입·코드 순으로 정렬하여 반환한다
    @Transactional(readOnly = true)
    public List<LocationResponseDto> getLocations(Long accountId) {
        List<Location> list = (accountId != null)
                ? locationRepository.findByAccount_IdOrderByTypeAscCodeAsc(accountId)
                : locationRepository.findAllByOrderByTypeAscCodeAsc();
        return list.stream().map(LocationResponseDto::from).collect(Collectors.toList());
    }

    // 새 로케이션을 만든다. 코드는 화주 안에서 겹칠 수 없다.
    public void createLocation(LocationRequestDto dto, Long ownerId) {
        Account account = accountService.resolveShipper(ownerId, dto.getAccountId());
        String code = normalizeCode(dto.getCode());
        if (locationRepository.existsByAccount_IdAndCode(account.getId(), code))
            throw new IllegalArgumentException("이미 사용 중인 코드입니다: " + code);
        Location loc = new Location();
        loc.setAccount(account);
        loc.setCode(code);
        loc.setName(dto.getName());
        loc.setType(dto.getType());
        loc.setParent(findParent(dto, account.getId(), null));
        loc.setActive(true);
        locationRepository.save(loc);
    }

    // 코드·이름·상위를 수정한다. 화주와 유형은 바꿀 수 없다.
    public void updateLocation(Long id, LocationRequestDto dto, Long ownerId) {
        Location loc = findAndVerify(id, ownerId);
        Long accountId = loc.getAccount() != null ? loc.getAccount().getId() : null;
        String code = normalizeCode(dto.getCode());
        if (locationRepository.existsByAccount_IdAndCodeAndIdNot(accountId, code, id))
            throw new IllegalArgumentException("이미 사용 중인 코드입니다: " + code);
        if (loc.getType() != null && loc.getType() != dto.getType())
            throw new IllegalArgumentException("유형은 바꿀 수 없습니다. 새로 등록해 주세요.");
        loc.setType(dto.getType());
        loc.setParent(findParent(dto, accountId, id));
        loc.setCode(code);
        loc.setName(dto.getName());
    }

    // 로케이션 활성 상태를 토글한다 (재고 있는 로케이션은 비활성화 불가)
    public void toggleActive(Long id, Long accountId) {
        Location loc = findAndVerify(id, accountId);
        if (Boolean.TRUE.equals(loc.getActive())
                && inventoryRepository.existsByLocation_IdAndQuantityGreaterThan(id, 0))
            throw new IllegalStateException("재고가 존재하는 로케이션은 비활성화할 수 없습니다.");
        loc.setActive(!Boolean.TRUE.equals(loc.getActive()));
    }

    // 로케이션을 삭제한다 (재고 있으면 삭제 불가)
    public void deleteLocation(Long id, Long accountId) {
        Location loc = findAndVerify(id, accountId);
        if (inventoryRepository.existsByLocation_IdAndQuantityGreaterThan(id, 0))
            throw new IllegalStateException("재고가 존재하는 로케이션은 삭제할 수 없습니다.");
        if (locationRepository.existsByParent_Id(id))
            throw new IllegalStateException("하위 로케이션이 있어 삭제할 수 없습니다. 하위부터 삭제해 주세요.");
        if (inventoryRepository.existsByLocation_Id(id) || inventoryLogRepository.existsByLocation_Id(id))
            throw new IllegalStateException("입출고 이력이 있는 로케이션은 삭제할 수 없습니다. 비활성으로 바꿔 주세요.");
        locationRepository.delete(loc);
    }

    private String normalizeCode(String code) {
        return code.trim().toUpperCase();
    }

    // 창고 > 존 > 랙 > 빈 순서만 허용한다
    private Location findParent(LocationRequestDto dto, Long accountId, Long selfId) {
        LocationType need = switch (dto.getType()) {
            case WAREHOUSE -> null;
            case ZONE -> LocationType.WAREHOUSE;
            case RACK -> LocationType.ZONE;
            case BIN -> LocationType.RACK;
        };
        if (need == null) {
            if (dto.getParentId() != null) throw new IllegalArgumentException("창고는 최상위라 상위 로케이션을 가질 수 없습니다.");
            return null;
        }
        if (dto.getParentId() == null) throw new IllegalArgumentException("상위 로케이션을 선택해 주세요. (창고 > 존 > 랙 > 빈)");
        Location parent = locationRepository.findById(dto.getParentId())
                .orElseThrow(() -> new IllegalArgumentException("상위 로케이션을 찾을 수 없습니다."));
        verifyOwnership(parent, accountId);
        if (parent.getId().equals(selfId) || parent.getType() != need)
            throw new IllegalArgumentException("상위 로케이션의 유형이 맞지 않습니다. (창고 > 존 > 랙 > 빈)");
        return parent;
    }

    // 로케이션을 조회하고 접근 권한을 검증한다
    private Location findAndVerify(Long id, Long accountId) {
        Location loc = locationRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("로케이션을 찾을 수 없습니다."));
        verifyOwnership(loc, accountId);
        return loc;
    }

    // 일반 사용자가 다른 계정의 로케이션에 접근하면 예외를 던진다
    private void verifyOwnership(Location loc, Long accountId) {
        if (accountId != null && (loc.getAccount() == null
                || !loc.getAccount().getId().equals(accountId)))
            throw new IllegalStateException("접근 권한이 없습니다.");
    }
}
