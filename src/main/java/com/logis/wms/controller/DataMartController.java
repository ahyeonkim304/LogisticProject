package com.logis.wms.controller;

import com.logis.auth.dto.SessionUser;
import com.logis.wms.service.DataMartPdfService;
import com.logis.wms.service.DataMartService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.SessionAttribute;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;

/** 관리자는 전체 또는 선택한 화주를, 화주는 자기 데이터만 본다. */
@RestController
@RequestMapping("/api/datamart")
@RequiredArgsConstructor
public class DataMartController {

    private final DataMartService dataMartService;
    private final DataMartPdfService dataMartPdfService;

    @GetMapping
    public ResponseEntity<Map<String, Object>> getSummary(
            @RequestParam(required = false) Long accountId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @SessionAttribute("user") SessionUser user) {
        return ResponseEntity.ok(dataMartService.getSummary(user.scope(accountId), user.isAdmin(), from, to));
    }

    @GetMapping("/pdf")
    public ResponseEntity<byte[]> download(
            @RequestParam(required = false) Long accountId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @SessionAttribute("user") SessionUser user) {
        Long scope = user.scope(accountId);
        Map<String, Object> data = dataMartService.getSummary(scope, false, from, to);
        if (data.get("baseDate") == null) throw new IllegalStateException("아직 만들어진 데이터가 없습니다.");
        String owner = dataMartService.getOwnerName(scope);
        String period = data.get("from").equals(data.get("to")) ? "" + data.get("to") : data.get("from") + "_" + data.get("to");
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("재고 데이터마트_" + owner + "_" + period + ".pdf", StandardCharsets.UTF_8).build().toString())
                .body(dataMartPdfService.create(data, owner));
    }
}
