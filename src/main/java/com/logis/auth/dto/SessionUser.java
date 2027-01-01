package com.logis.auth.dto;

import com.logis.auth.enums.AccountRole;
import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class SessionUser implements Serializable {

    private static final long serialVersionUID = 1L;

    private final Long id;
    private final String username;
    private final AccountRole role;
    private final String companyName;
    private final boolean defaultPassword;   // 공개 코드에 적힌 초기 비밀번호를 쓰는 중인지

    public boolean isAdmin() {
        return AccountRole.ADMIN == role;
    }

    // 조회 범위: 화주는 항상 자기 것만, 관리자는 요청한 화주(없으면 전체)
    public Long scope(Long requested) {
        return isAdmin() ? requested : id;
    }

    // 수정 권한 확인용: 관리자는 null(제한 없음), 화주는 자기 ID
    public Long ownerId() {
        return isAdmin() ? null : id;
    }
}
