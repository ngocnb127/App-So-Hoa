package com.megatech.fms.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.megatech.fms.helpers.RouteTypeChecker.RouteType;
import com.megatech.fms.model.AirportsModel;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Chủ dự án chốt ngày 2026-10-27: nội địa / quốc tế xác định theo chặng bay — hai đầu có
 * trong bảng Airports là nội địa, chặng đến không có trong bảng là quốc tế. Lệch với cờ
 * Quốc tế thì cảnh báo khi xuất hoá đơn.
 */
public class RouteTypeCheckerTest {

    private static final Set<String> CODES = new HashSet<>(Arrays.asList("HAN", "SGN", "DAD"));

    @Test
    public void haiDauCoTrongBangLaNoiDia() {
        assertEquals(RouteType.DOMESTIC, RouteTypeChecker.classify("HAN-SGN", CODES));
        assertEquals("Phải không phân biệt hoa thường và khoảng trắng",
                RouteType.DOMESTIC, RouteTypeChecker.classify(" han-dad ", CODES));
    }

    @Test
    public void changDenKhongCoTrongBangLaQuocTe() {
        assertEquals(RouteType.INTERNATIONAL, RouteTypeChecker.classify("HAN-ICN", CODES));
        assertEquals(RouteType.INTERNATIONAL, RouteTypeChecker.classify("SGN-RKSI", CODES));
    }

    @Test
    public void maIcaoVietNamTinhLaNoiDia() {
        assertEquals("Định dạng HAN-VVGL là hợp lệ nên VV* phải tính là sân bay Việt Nam",
                RouteType.DOMESTIC, RouteTypeChecker.classify("HAN-VVGL", CODES));
    }

    @Test
    public void khongDuCanCuThiKhongCanhBao() {
        assertEquals(RouteType.UNKNOWN, RouteTypeChecker.classify("HAN-SGN", new HashSet<>()));
        assertEquals(RouteType.UNKNOWN, RouteTypeChecker.classify(null, CODES));
        assertEquals(RouteType.UNKNOWN, RouteTypeChecker.classify("HAN-", CODES));
        assertEquals(RouteType.UNKNOWN, RouteTypeChecker.classify("HANSGN", CODES));
    }

    @Test
    public void chiXetChangDenKhongXetDauDi() {
        assertEquals("Chặng đến có trong bảng thì là nội địa, đầu đi không ảnh hưởng",
                RouteType.DOMESTIC, RouteTypeChecker.classify("ICN-HAN", CODES));
        assertEquals("Chặng đến không có trong bảng thì là quốc tế, đầu đi không ảnh hưởng",
                RouteType.INTERNATIONAL, RouteTypeChecker.classify("XYZ-ICN", CODES));
    }

    @Test
    public void chiCanhBaoKhiLechCoQuocTe() {
        assertTrue(RouteTypeChecker.mismatches(RouteType.INTERNATIONAL, false));
        assertTrue(RouteTypeChecker.mismatches(RouteType.DOMESTIC, true));
        assertFalse(RouteTypeChecker.mismatches(RouteType.INTERNATIONAL, true));
        assertFalse(RouteTypeChecker.mismatches(RouteType.DOMESTIC, false));
        assertFalse(RouteTypeChecker.mismatches(RouteType.UNKNOWN, true));
        assertFalse(RouteTypeChecker.mismatches(RouteType.UNKNOWN, false));
    }

    /** Kiểm tra chặng phải gắn vào nút xuất hoá đơn, và KHÔNG gắn vào phiếu hoàn trả. */
    @Test
    public void kiemTraChangGanVaoNutXuatHoaDon() throws IOException {
        String src = source("src/main/java/com/megatech/fms/RefuelPreviewActivity.java");
        int at = src.indexOf("private void continueOpenReceipt(boolean isReturn)");
        assertTrue("không tìm thấy continueOpenReceipt", at >= 0);
        String body = src.substring(at, Math.min(src.length(), at + 1500));
        assertTrue("đường xuất hoá đơn phải gọi warnRouteTypeThen",
                body.contains("else warnRouteTypeThen(() -> continueOpenReceiptChecked(false))"));
        assertTrue("phiếu hoàn trả đi thẳng, không hỏi chặng bay",
                body.contains("if (isReturn) continueOpenReceiptChecked(true)"));
    }

    private static String source(String relative) throws IOException {
        File file = new File(relative);
        if (!file.exists()) file = new File("app/" + relative);
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    public void maSanBayDocTuBangDuocChuanHoa() {
        List<AirportsModel> airports = new ArrayList<>();
        AirportsModel a = new AirportsModel();
        a.setCode(" han ");
        airports.add(a);
        airports.add(new AirportsModel());
        airports.add(null);
        assertEquals(new HashSet<>(Arrays.asList("HAN")), RouteTypeChecker.airportCodes(airports));
    }
}
