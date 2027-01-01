package com.logis.wms.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 일 배치(dw/etl.py)가 만든 dw 스키마를 조회한다. 웹에서는 읽기만 한다. */
@Service
@RequiredArgsConstructor
public class DataMartService {

    private static final int DEFAULT_DAYS = 30;
    private static final int MAX_DAYS = 366;

    private final JdbcTemplate jdbc;

    // 기간의 입출고와 마지막 날 재고 현황을 반환한다. from과 to가 같으면 하루치다. (accountId가 null이면 전체 화주)
    public Map<String, Object> getSummary(Long accountId, boolean includeOwners, LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) throw new IllegalArgumentException("시작일이 종료일보다 늦습니다.");
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            Map<String, Object> range = jdbc.queryForMap("SELECT min(base_date)::text AS first, max(base_date)::text AS last FROM dw.mart_stock_status");
            if (range.get("last") == null) return empty(result);
            LocalDate first = LocalDate.parse((String) range.get("first")), last = LocalDate.parse((String) range.get("last"));
            LocalDate end = to == null || to.isAfter(last) ? last : to;
            LocalDate start = from != null ? from : end.minusDays(DEFAULT_DAYS - 1);
            if (start.isBefore(first)) start = first;
            if (start.isAfter(end)) start = end;   // 아직 집계하지 않은 날짜를 고르면 마지막 집계일을 보여준다
            if (ChronoUnit.DAYS.between(start, end) >= MAX_DAYS) throw new IllegalArgumentException("기간은 최대 " + MAX_DAYS + "일까지 조회할 수 있습니다.");

            result.put("firstDate", first.toString());
            result.put("lastDate", last.toString());
            result.put("from", start.toString());
            result.put("to", end.toString());
            if (includeOwners) result.put("owners", jdbc.queryForList(
                    "SELECT DISTINCT account_id, owner_name FROM dw.dim_product WHERE account_id IS NOT NULL ORDER BY owner_name"));
            result.put("baseDate", end.toString());
            result.put("stock", getStock(accountId, start, end));
            result.put("flow", getFlow(accountId, start, end));
            result.put("mismatches", getMismatches(accountId, start, end));
            result.put("runs", getRuns());
            return result;
        } catch (BadSqlGrammarException e) {
            return empty(result);   // 일 배치를 한 번도 실행하지 않아 dw 테이블이 없는 경우
        }
    }

    // PDF에 넣을 내용. 하루만 골라도 그날까지 30일의 입출고 그래프를 함께 보여준다.
    public Map<String, Object> getReport(Long accountId, LocalDate from, LocalDate to) {
        Map<String, Object> data = getSummary(accountId, false, from, to);
        if (data.get("baseDate") == null) return data;
        LocalDate end = LocalDate.parse((String) data.get("to"));
        data.put("trend", data.get("from").equals(data.get("to")) ? getFlow(accountId, end.minusDays(DEFAULT_DAYS - 1), end) : data.get("flow"));
        return data;
    }

    public String getOwnerName(Long accountId) {
        if (accountId == null) return "전체 화주";
        List<String> names = jdbc.queryForList("SELECT owner_name FROM dw.dim_product WHERE account_id = ? LIMIT 1", String.class, accountId);
        return names.isEmpty() ? "화주" : names.get(0);
    }

    private Map<String, Object> empty(Map<String, Object> result) {
        result.clear();
        result.put("baseDate", null);
        return result;
    }

    // 상품마다 기초 재고 + 기간 입고 − 출고 ± 조정 = 마감 재고
    private List<Map<String, Object>> getStock(Long accountId, LocalDate from, LocalDate to) {
        return query("SELECT p.sku, p.name, p.category, p.owner_name, t.opening_qty, t.inbound, t.outbound, t.adjust, "
            + "m.closing_qty, m.safety_stock, m.avg_outbound, m.days_of_supply, m.status "
            + "FROM dw.mart_stock_status m JOIN dw.dim_product p ON p.product_id = m.product_id "
            + "JOIN (SELECT product_id, (array_agg(opening_qty ORDER BY base_date))[1] AS opening_qty, "
            + "sum(inbound_qty) AS inbound, sum(outbound_qty) AS outbound, sum(adjust_qty) AS adjust "
            + "FROM dw.fact_inventory_daily WHERE base_date BETWEEN ? AND ? GROUP BY product_id) t ON t.product_id = m.product_id "
            + "WHERE m.base_date = ?",
            "ORDER BY CASE m.status WHEN '부족' THEN 1 WHEN '주의' THEN 2 ELSE 3 END, m.days_of_supply, p.owner_name, p.sku", accountId, from, to, to);
    }

    private List<Map<String, Object>> getFlow(Long accountId, LocalDate from, LocalDate to) {
        return query("SELECT to_char(f.base_date, 'YYYY-MM-DD') AS base_date, sum(f.opening_qty) AS opening, "
            + "sum(f.inbound_qty) AS inbound, sum(f.outbound_qty) AS outbound, sum(f.adjust_qty) AS adjust, sum(f.closing_qty) AS closing "
            + "FROM dw.fact_inventory_daily f JOIN dw.dim_product p ON p.product_id = f.product_id "
            + "WHERE f.base_date BETWEEN ? AND ?",
            "GROUP BY f.base_date ORDER BY f.base_date", accountId, from, to);
    }

    private List<Map<String, Object>> getMismatches(Long accountId, LocalDate from, LocalDate to) {
        return query("SELECT to_char(d.base_date, 'YYYY-MM-DD') AS base_date, p.sku, p.name, p.owner_name, "
            + "d.expected_qty, d.actual_qty, d.diff_qty "
            + "FROM dw.dq_stock_mismatch d JOIN dw.dim_product p ON p.product_id = d.product_id "
            + "WHERE d.base_date BETWEEN ? AND ?",
            "ORDER BY d.base_date DESC, p.sku", accountId, from, to);
    }

    private List<Map<String, Object>> getRuns() {
        return jdbc.queryForList("SELECT to_char(base_date, 'YYYY-MM-DD') AS base_date, status, "
            + "to_char(finished_at AT TIME ZONE 'Asia/Seoul', 'YYYY-MM-DD HH24:MI') AS finished_at "
            + "FROM dw.etl_run ORDER BY run_id DESC LIMIT 7");
    }

    private List<Map<String, Object>> query(String select, String tail, Long accountId, LocalDate... dates) {
        List<Object> args = new ArrayList<>(Arrays.asList((Object[]) dates));
        if (accountId != null) args.add(accountId);
        return jdbc.queryForList(select + (accountId != null ? " AND p.account_id = ? " : " ") + tail, args.toArray());
    }
}
