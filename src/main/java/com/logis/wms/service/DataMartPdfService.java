package com.logis.wms.service;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfTemplate;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 데이터마트 화면과 같은 내용을 PDF로 만든다. */
@Service
public class DataMartPdfService {

    private static final Color LINE = new Color(0xE2, 0xE8, 0xF0), HEAD = new Color(0xF1, 0xF5, 0xF9), SUB = new Color(0x47, 0x55, 0x69),
            INBOUND = new Color(0x25, 0x63, 0xEB), OUTBOUND = new Color(0xF4, 0x72, 0x30);

    private BaseFont font;

    @SuppressWarnings("unchecked")
    public byte[] create(Map<String, Object> data, String ownerName) {
        try {
            loadFont();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Document doc = new Document(PageSize.A4.rotate(), 36, 36, 36, 42);
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            writer.setPageEvent(new PageNumber());
            writer.setStrictImageSequence(true);
            doc.addTitle("재고 데이터마트");
            doc.open();

            List<Map<String, Object>> stock = (List<Map<String, Object>>) data.get("stock");
            List<Map<String, Object>> flow = (List<Map<String, Object>>) data.get("flow");
            List<Map<String, Object>> trend = (List<Map<String, Object>>) data.get("trend");
            List<Map<String, Object>> mismatches = (List<Map<String, Object>>) data.get("mismatches");
            List<Map<String, Object>> runs = (List<Map<String, Object>>) data.get("runs");
            boolean day = data.get("from").equals(data.get("to"));
            String period = day ? data.get("to") + " (하루)" : data.get("from") + " ~ " + data.get("to");

            doc.add(new Paragraph("재고 데이터마트", text(18, Color.BLACK)));
            Paragraph info = new Paragraph("화주  " + ownerName + "     기간  " + period + "     만든 시각  "
                    + LocalDateTime.now(ZoneId.of("Asia/Seoul")).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")), text(9, SUB));
            info.setSpacingAfter(12);
            doc.add(info);

            long low = stock.stream().filter(s -> !"정상".equals(s.get("status"))).count();
            List<String[]> summary = new ArrayList<>();
            summary.add(new String[]{number(sum(stock, "closing_qty")), number(sum(flow, "inbound")), number(sum(flow, "outbound")),
                    signed(sum(flow, "adjust")), low + " / " + stock.size(), String.valueOf(mismatches.size())});
            doc.add(table(new String[]{"마감 재고", "입고", "출고", "조정", "부족·주의 상품", "재고 불일치"}, new float[]{1, 1, 1, 1, 1, 1}, summary, 0));

            section(writer, doc, 90, "상품별 재고", "기초 + 입고 - 출고 ± 조정 = 마감. 안전재고보다 적으면 부족, 최근 7일 평균 출고로 3일을 못 버티면 주의");
            List<String[]> rows = new ArrayList<>();
            for (Map<String, Object> s : stock) rows.add(new String[]{text(s.get("name")), text(s.get("sku")), text(s.get("category")), text(s.get("owner_name")), text(s.get("status")),
                    number(s.get("opening_qty")), number(s.get("inbound")), number(s.get("outbound")), signed(s.get("adjust")), number(s.get("closing_qty")),
                    number(s.get("safety_stock")), number(s.get("avg_outbound")), number(s.get("days_of_supply"))});
            doc.add(table(new String[]{"상품", "SKU", "구분", "화주", "상태", "기초", "입고", "출고", "조정", "마감", "안전재고", "평균 출고", "남은 일수"},
                    new float[]{2.4f, 1.5f, .9f, 1.5f, .9f, 1, 1, 1, 1, 1, 1.1f, 1.1f, 1.1f}, rows, 5));

            if (!trend.isEmpty()) {
                section(writer, doc, 205, "날짜별 입고와 출고", trend.get(0).get("base_date") + " ~ " + trend.get(trend.size() - 1).get("base_date"));
                doc.add(chart(writer, trend, doc.right() - doc.left()));
            }

            if (!day) {
                section(writer, doc, 90, "날짜별 수량", "");
                rows = new ArrayList<>();
                for (int i = flow.size() - 1; i >= 0; i--) {
                    Map<String, Object> f = flow.get(i);
                    rows.add(new String[]{text(f.get("base_date")), number(f.get("opening")), number(f.get("inbound")), number(f.get("outbound")), signed(f.get("adjust")), number(f.get("closing"))});
                }
                doc.add(table(new String[]{"날짜", "기초", "입고", "출고", "조정", "마감"}, new float[]{1.4f, 1, 1, 1, 1, 1}, rows, 1));
            }

            section(writer, doc, 90, "재고가 맞지 않은 상품", "이력으로 계산한 재고와 실제 재고 비교");
            if (mismatches.isEmpty()) {
                doc.add(new Paragraph("불일치가 없습니다.", text(9, SUB)));
            } else {
                rows = new ArrayList<>();
                for (Map<String, Object> m : mismatches) rows.add(new String[]{text(m.get("base_date")), text(m.get("name")), text(m.get("owner_name")),
                        number(m.get("expected_qty")), number(m.get("actual_qty")), signed(m.get("diff_qty"))});
                doc.add(table(new String[]{"날짜", "상품", "화주", "계산한 재고", "실제 재고", "차이"}, new float[]{1.2f, 2.4f, 1.6f, 1, 1, 1}, rows, 3));
            }

            section(writer, doc, 90, "실행 기록", "최근 7회");
            rows = new ArrayList<>();
            for (Map<String, Object> run : runs) rows.add(new String[]{text(run.get("base_date")), "SUCCESS".equals(run.get("status")) ? "성공" : "실패", text(run.get("finished_at"))});
            doc.add(table(new String[]{"기준일", "결과", "실행 시각"}, new float[]{1, 1, 1}, rows, 3));
            doc.close();
            return out.toByteArray();
        } catch (IOException | DocumentException e) {
            throw new IllegalStateException("PDF를 만들지 못했습니다.", e);
        }
    }

    // 날짜별 입고·출고 막대 그래프
    private Image chart(PdfWriter writer, List<Map<String, Object>> flow, float width) throws DocumentException {
        float height = 145, left = 40, bottom = 16, top = 20;
        long peak = 1;
        for (Map<String, Object> f : flow) peak = Math.max(peak, Math.max(value(f, "inbound"), value(f, "outbound")));
        long step = 10;
        for (int i = 0; peak > step * 5; i++) step = i % 3 == 1 ? step / 2 * 5 : step * 2;   // 10, 20, 50, 100, 200, 500 ...
        long max = (peak + step - 1) / step * step;
        float scale = (height - bottom - top) / max, slot = (width - left) / flow.size(), bar = Math.min(9, slot * .36f);

        PdfTemplate t = writer.getDirectContent().createTemplate(width, height);
        for (long v = 0; v <= max; v += step) {
            t.setColorStroke(LINE);
            t.setLineWidth(.5f);
            t.moveTo(left, bottom + v * scale);
            t.lineTo(width, bottom + v * scale);
            t.stroke();
            label(t, Element.ALIGN_RIGHT, number(v), left - 6, bottom + v * scale - 2.5f);
        }
        int every = (flow.size() + 9) / 10;
        for (int i = 0; i < flow.size(); i++) {
            Map<String, Object> f = flow.get(i);
            float center = left + (i + .5f) * slot;
            bar(t, INBOUND, center - bar, bottom, bar * .92f, value(f, "inbound") * scale);
            bar(t, OUTBOUND, center + bar * .08f, bottom, bar * .92f, value(f, "outbound") * scale);
            if ((flow.size() - 1 - i) % every == 0) {
                String[] date = text(f.get("base_date")).split("-");
                label(t, Element.ALIGN_CENTER, Integer.parseInt(date[1]) + "/" + Integer.parseInt(date[2]), center, 4);
            }
        }
        bar(t, INBOUND, left, height - 9, 7, 7);
        label(t, Element.ALIGN_LEFT, "입고", left + 11, height - 8.5f);
        bar(t, OUTBOUND, left + 40, height - 9, 7, 7);
        label(t, Element.ALIGN_LEFT, "출고", left + 51, height - 8.5f);
        return Image.getInstance(t);
    }

    private void bar(PdfTemplate t, Color color, float x, float y, float w, float h) {
        t.setColorFill(color);
        t.rectangle(x, y, w, h);
        t.fill();
    }

    private void label(PdfTemplate t, int align, String value, float x, float y) {
        ColumnText.showTextAligned(t, align, new Phrase(value, text(7, SUB)), x, y, 0);
    }

    private long value(Map<String, Object> row, String key) {
        return ((Number) row.get(key)).longValue();
    }

    private synchronized void loadFont() throws IOException {
        if (font != null) return;
        byte[] bytes = new ClassPathResource("fonts/Pretendard-Regular.ttf").getInputStream().readAllBytes();
        font = BaseFont.createFont("Pretendard-Regular.ttf", BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, bytes, null);
    }

    private Font text(float size, Color color) {
        return new Font(font, size, Font.NORMAL, color);
    }

    // 남은 자리가 need보다 적으면 제목만 남지 않게 다음 쪽에서 시작한다
    private void section(PdfWriter writer, Document doc, float need, String title, String help) {
        if (writer.getVerticalPosition(true) - doc.bottom() < need) doc.newPage();
        Paragraph p = new Paragraph(title, text(12, Color.BLACK));
        if (!help.isEmpty()) p.add(new Phrase("   " + help, text(8, SUB)));
        p.setSpacingBefore(16);
        p.setSpacingAfter(6);
        p.setKeepTogether(true);
        doc.add(p);
    }

    // textCols 이전 열은 글자(왼쪽), 이후 열은 숫자(오른쪽)로 맞춘다
    private PdfPTable table(String[] heads, float[] widths, List<String[]> rows, int textCols) {
        PdfPTable t = new PdfPTable(widths);
        t.setWidthPercentage(100);
        t.setHeaderRows(1);
        t.setSpacingBefore(6);
        for (int i = 0; i < heads.length; i++) t.addCell(cell(heads[i], i < textCols, true));
        for (String[] row : rows) for (int i = 0; i < row.length; i++) t.addCell(cell(row[i], i < textCols, false));
        return t;
    }

    private PdfPCell cell(String value, boolean left, boolean head) {
        PdfPCell c = new PdfPCell(new Phrase(value, text(9, head ? SUB : Color.BLACK)));
        c.setHorizontalAlignment(left ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        c.setPadding(5);
        c.setBorderColor(LINE);
        c.setBorder(PdfPCell.BOTTOM);
        if (head) c.setBackgroundColor(HEAD);
        return c;
    }

    private long sum(List<Map<String, Object>> rows, String key) {
        return rows.stream().mapToLong(r -> ((Number) r.get(key)).longValue()).sum();
    }

    private String text(Object v) {
        return v == null ? "-" : v.toString();
    }

    private String number(Object v) {
        if (v == null) return "-";
        double d = ((Number) v).doubleValue();
        return d == Math.rint(d) ? String.format("%,d", (long) d) : String.format("%,.1f", d);
    }

    private String signed(Object v) {
        return ((Number) v).doubleValue() > 0 ? "+" + number(v) : number(v);
    }

    private class PageNumber extends PdfPageEventHelper {
        @Override
        public void onEndPage(PdfWriter writer, Document doc) {
            ColumnText.showTextAligned(writer.getDirectContent(), Element.ALIGN_RIGHT,
                    new Phrase(String.valueOf(writer.getPageNumber()), text(8, SUB)), doc.right(), doc.bottom() - 18, 0);
        }
    }
}
