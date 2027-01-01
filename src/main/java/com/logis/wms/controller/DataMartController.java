package com.logis.wms.controller;

import com.logis.auth.dto.SessionUser;
import com.logis.wms.service.DataMartService;
import java.util.Map;
import javax.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/datamart")
@RequiredArgsConstructor
public class DataMartController {

    private final DataMartService dataMartService;

    // 관리자는 전체 또는 선택한 화주를, 일반 계정은 자기 데이터만 본다
    @GetMapping
    public ResponseEntity<Map<String, Object>> getSummary(@RequestParam(required = false) Long accountId,
                                                          HttpSession session) {
        SessionUser user = (SessionUser) session.getAttribute("user");
        boolean admin = user.isAdmin();
        return ResponseEntity.ok(dataMartService.getSummary(admin ? accountId : user.getId(), admin));
    }
}
