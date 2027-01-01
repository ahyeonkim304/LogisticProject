package com.logis.wms.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** 일 배치(dw/etl.py)가 만든 dw 스키마를 조회한다. 웹에서는 읽기만 한다. */
@Service
@RequiredArgsConstructor
public class DataMartService {

    private static final String LAST_DAY = "(SELECT max(base_date) FROM dw.mart_stock_status)";

    private final JdbcTemplate jdbc;

    // 마지막 기준일의 재고 현황과 최근 30일 입출고·불일치를 반환한다 (accountId가 null이면 전체 화주)
    public Map<String, Object> getSummary(Long accountId, boolean includeOwners) {
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            result.put("baseDate", jdbc.queryForObject("SELECT to_char(" + LAST_DAY + ", 'YYYY-MM-DD')", String.class));
            if (includeOwners) result.put("owners", getOwners());
            result.put("stock", getStock(accountId));
            result.put("flow", getFlow(accountId));
            result.put("mismatches", getMismatches(accountId));
            result.put("runs", getRuns());
        } catch (BadSqlGrammarException e) {
            // 일 배치를 한 번도 실행하지 않아 dw 테이블이 없는 경우
            result.clear();
            result.put("baseDate", null);
        }
        return result;
    }

    private List<Map<String, Object>> getOwners() {
        return jdbc.queryForList("SELECT DISTINCT account_id, owner_name FROM dw.dim_product "
            + "WHERE account_id IS NOT NULL ORDER BY owner_name");
    }

    private List<Map<String, Object>> getStock(Long accountId) {
        return query("SELECT p.sku, p.name, p.category, p.owner_name, m.closing_qty, m.safety_stock, "
            + "m.avg_outbound, m.days_of_supply, m.status "
            + "FROM dw.mart_stock_status m JOIN dw.dim_product p ON p.product_id = m.product_id "
            + "WHERE m.base_date = " + LAST_DAY,
            "ORDER BY CASE m.status WHEN '부족' THEN 1 WHEN '주의' THEN 2 ELSE 3 END, m.days_of_supply, p.sku", accountId);
    }

    private List<Map<String, Object>> getFlow(Long accountId) {
        return query("SELECT to_char(f.base_date, 'YYYY-MM-DD') AS base_date, "
            + "sum(f.inbound_qty) AS inbound, sum(f.outbound_qty) AS outbound "
            + "FROM dw.fact_inventory_daily f JOIN dw.dim_product p ON p.product_id = f.product_id "
            + "WHERE f.base_date > " + LAST_DAY + " - 30",
            "GROUP BY f.base_date ORDER BY f.base_date", accountId);
    }

    private List<Map<String, Object>> getMismatches(Long accountId) {
        return query("SELECT to_char(d.base_date, 'YYYY-MM-DD') AS base_date, p.sku, p.name, p.owner_name, "
            + "d.expected_qty, d.actual_qty, d.diff_qty "
            + "FROM dw.dq_stock_mismatch d JOIN dw.dim_product p ON p.product_id = d.product_id "
            + "WHERE d.base_date > " + LAST_DAY + " - 30",
            "ORDER BY d.base_date DESC, p.sku", accountId);
    }

    private List<Map<String, Object>> getRuns() {
        return jdbc.queryForList("SELECT to_char(base_date, 'YYYY-MM-DD') AS base_date, status, "
            + "to_char(finished_at AT TIME ZONE 'Asia/Seoul', 'YYYY-MM-DD HH24:MI') AS finished_at "
            + "FROM dw.etl_run ORDER BY run_id DESC LIMIT 7");
    }

    private List<Map<String, Object>> query(String select, String tail, Long accountId) {
        return accountId == null
            ? jdbc.queryForList(select + " " + tail)
            : jdbc.queryForList(select + " AND p.account_id = ? " + tail, accountId);
    }
}
