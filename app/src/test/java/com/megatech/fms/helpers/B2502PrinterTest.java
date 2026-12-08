package com.megatech.fms.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.megatech.fms.FMSApplication;
import com.megatech.fms.model.TruckFuelModel;
import com.megatech.fms.model.TruckModel;
import com.megatech.fms.model.shk.ShkDeliverySession;
import com.megatech.fms.model.shk.ShkWarehouse;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bản in BM 25.02 (theo ngày) và phiếu giao nhận nội bộ BM 78.08 từ phiếu 2502, theo hai mẫu
 * giấy chủ dự án gửi ngày 2026-12-08. Không thay được in thử trên ZQ511/ZQ520 thật.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = com.megatech.fms.FMSApplication.class)
public class B2502PrinterTest {

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        TruckModel setting = new TruckModel();
        setting.setTruckId(32);
        setting.setTruckNo("SGN 32038");
        ((FMSApplication) context).saveSetting(setting, false);
    }

    private static Date at(int day, int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.set(2026, Calendar.DECEMBER, day, hour, minute, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTime();
    }

    /** Đúng số liệu phiếu K3X.12563 trong ảnh mẫu. */
    private static TruckFuelModel sample() {
        TruckFuelModel m = new TruckFuelModel();
        m.setUnit("Gallon");
        m.setTicketNo("K3X.12563");
        m.setTankNo("T4 SGN");
        m.setShkDeliveryPersonName("Đỗ Minh Thắng");
        m.setMaintenanceStaff("Đỗ Minh Thắng (123)");
        m.setQcNo("1076/26/TSN");
        m.setOperatorName("Tạ Hồng Xuân");
        m.setSealNo("S8814341");
        m.setShkClockStart(837063746d);
        m.setShkClockEnd(837072940d);
        m.setShkClockUnit("LIT");
        m.setAmount(2429);
        m.setActualTemperature(31d);
        m.setActualDensity(0.7977);
        m.setShkWarehouseName("Tân Sơn Nhất");
        m.setStartTime(at(7, 4, 5));
        m.setEndTime(at(7, 4, 23));
        m.setTestStartTime(at(7, 4, 25));
        m.setTestEndTime(at(7, 4, 40));
        return m;
    }

    private static B2502Printer.Options opts() {
        return new B2502Printer.Options().branchName("Khu vực miền Nam").airport("SGN")
                .truckNo("SGN 32038").truckCapacity(4000);
    }

    // ------------------------------------------------------------------ BM 78.08

    @Test
    public void bm7808_inDuSoLieuMauVaChanBieuMau() {
        String text = textOf(B2502Printer.create7808(sample(), opts()));
        for (String v : new String[]{"PHIẾU GIAO NHẬN NHIÊN LIỆU NỘI BỘ", "CHI NHÁNH KHU VỰC MIỀN NAM",
                "Đội kho Tân Sơn Nhất", "Số: K3X.12563", "04:23", "07/12/2026", "T4 SGN", "Đỗ Minh Thắng",
                "1076/26/TSN", "SGN 32038", "Tạ Hồng Xuân", "S8814341", "JET A-1",
                "837,063,746", "837,072,940", "9,194", "31.00", "0.7977",
                "NGƯỜI GIAO HÀNG", "NGƯỜI NHẬN HÀNG", "BM78.08/CNMN"}) {
            assertTrue("Phiếu 78.08 thiếu " + v, text.contains(v));
        }
        assertFalse("Đã bỏ ô Đội trưởng (2026-12-08)", text.contains("ĐỘI TRƯỞNG"));
    }

    @Test
    public void bm7808_chuaKyThiChuaChoKyTay_daKyThiInAnh() {
        String unsigned = B2502Printer.create7808(sample(), opts());
        assertFalse(unsigned.contains("^XG"));

        String signed = B2502Printer.create7808(sample(), opts()
                .receiverSignature("/x/nguoi-nhan.jpg"));
        assertTrue(signed.contains("^XG" + B2502Printer.GRF_RECEIVER));
        assertFalse("Chưa ký thì không gọi ảnh người giao", signed.contains(B2502Printer.GRF_DELIVERER));
    }

    @Test
    public void bm7808_maNhanVienDuoiMoiChuKy() {
        TruckFuelModel m = sample();
        m.setShkDeliveryPersonCode("200105010");
        String text = textOf(B2502Printer.create7808(m, opts().receiverCode("demotsn")));
        int giao = text.indexOf("NGƯỜI GIAO HÀNG");
        int nhan = text.indexOf("NGƯỜI NHẬN HÀNG");
        int maGiao = text.indexOf("(200105010)");
        int maNhan = text.indexOf("(demotsn)");
        assertTrue(giao >= 0 && nhan > giao);
        assertTrue("Mã người giao nằm dưới chữ ký người giao", maGiao > giao && maGiao < nhan);
        assertTrue("Mã người nhận nằm dưới chữ ký người nhận", maNhan > nhan);
    }

    @Test
    public void bm7808_nhapTay_tachMaTuONhanVienBaoQuan() {
        TruckFuelModel m = sample();
        m.setShkDeliveryPersonName(null);
        m.setShkDeliveryPersonCode(null);
        m.setMaintenanceStaff("Nguyễn Văn Kho (KHO-07)");
        assertEquals("Nguyễn Văn Kho", B2502Printer.delivererName(m));
        assertEquals("KHO-07", B2502Printer.delivererCode(m));
        String text = textOf(B2502Printer.create7808(m, opts()));
        assertTrue(text.contains("(KHO-07)"));

        m.setMaintenanceStaff("Nguyễn Văn Kho");
        assertEquals("Nguyễn Văn Kho", B2502Printer.delivererName(m));
        assertNull("Không có mã thì không in dòng Mã NV", B2502Printer.delivererCode(m));
        assertFalse(textOf(B2502Printer.create7808(m, opts())).contains("(KHO-07)"));
        assertFalse(textOf(B2502Printer.create7808(m, opts())).contains("Mã NV"));
    }

    @Test
    public void soLit_hieuDongHoTheoDonViHong() {
        TruckFuelModel m = sample();
        assertEquals(Long.valueOf(9194), B2502Printer.actualLiters(m));

        m.setShkClockUnit("USG"); // họng đo gallon (Nội Bài): 9194 GL -> lít
        assertEquals(Long.valueOf(Math.round(9194 * com.megatech.fms.model.RefuelItemData.GALLON_TO_LITTER)),
                B2502Printer.actualLiters(m));
    }

    @Test
    public void soLit_thieuDongHoHoacKhongRoDonVi_quyDoiLuongNhapGallon() {
        TruckFuelModel m = sample();
        m.setShkClockStart(null);
        long expected = Math.round(2429 * com.megatech.fms.model.RefuelItemData.GALLON_TO_LITTER);
        assertEquals(Long.valueOf(expected), B2502Printer.actualLiters(m));

        m = sample();
        m.setShkClockUnit(null); // nhập tay, không biết họng đo gì
        assertEquals(Long.valueOf(expected), B2502Printer.actualLiters(m));

        m = sample();
        m.setShkClockEnd(1d); // Sau < Trước: không tin đồng hồ
        assertEquals(Long.valueOf(expected), B2502Printer.actualLiters(m));

        m.setAmount(0);
        assertNull(B2502Printer.actualLiters(m));
    }

    @Test
    public void bm7808_oChuaNhapInTrongDeGhiTay() {
        TruckFuelModel m = sample();
        m.setSealNo(null);
        m.setActualTemperature(null);
        m.setShkWarehouseName(null);
        String text = textOf(B2502Printer.create7808(m, new B2502Printer.Options()));
        assertTrue(text.contains("Số niêm chì"));
        assertTrue("Chi nhánh trống phải in chấm để ghi tay", text.contains("CHI NHÁNH...."));
        assertFalse(text.contains("Đội kho"));
    }

    // ------------------------------------------------------------------ BM 25.02

    @Test
    public void bm2502_inMoiPhieuTrongNgayTheoGioBatDau_duCot1Den14() {
        TruckFuelModel late = sample();
        late.setTicketNo("PX-2");
        late.setStartTime(at(7, 15, 0));
        late.setEndTime(at(7, 15, 20));
        late.setAccumulateRefuelAmount(1500);
        late.setWaterCheck(false);
        TruckFuelModel early = sample();
        early.setTicketNo("PX-1");
        early.setWaterCheck(true);

        String text = textOf(B2502Printer.create2502(Arrays.asList(late, early), at(7, 0, 0), opts()));
        for (String v : new String[]{"PHIẾU NHẬP NHIÊN LIỆU JET A-1 CHO XE TRA NẠP",
                "JET A-1 LOADING FORM FOR REFUELLER", "Ngày 07/12/2026", "SGN 32038", "SGN",
                "CHI NHÁNH KHU VỰC MIỀN NAM", "4,000", "2,429", "1,500", "C&B",
                "BM 25.02/NLHK", "Ban hành/sửa đổi: 14/00", "Trang: 1/1", "QT75/NLHK"}) {
            assertTrue("BM 25.02 thiếu " + v, text.contains(v));
        }
        for (int col = 2; col <= 14; col++)
            assertTrue("BM 25.02 thiếu cột [" + col + "]", text.contains("[" + col + "]"));
        assertTrue("STT theo giờ bắt đầu nhập", text.indexOf("PX-1") < text.indexOf("PX-2"));
        assertTrue(text.contains("STT 1") && text.contains("STT 2"));
    }

    @Test
    public void bm2502_gioQuaDemKemNgay_phieuXoaKhongIn() {
        TruckFuelModel night = sample();
        night.setTestEndTime(at(8, 0, 10));
        TruckFuelModel deleted = sample();
        deleted.setTicketNo("DA-XOA");
        deleted.setDeleted(true);
        String text = textOf(B2502Printer.create2502(Arrays.asList(night, deleted), at(7, 0, 0), opts()));
        assertTrue(text.contains("00:10 08/12"));
        assertFalse(text.contains("DA-XOA"));
    }

    @Test
    public void bm2502_tenNhanVienTraNapTheoOperatorId() {
        TruckFuelModel m = sample();
        m.setOperatorName(null);
        m.setOperatorId(77);
        String text = textOf(B2502Printer.create2502(Collections.singletonList(m), at(7, 0, 0),
                opts().operatorNames(Collections.singletonMap(77, "Nguyễn Văn Tra"))));
        assertTrue(text.contains("Nguyễn Văn Tra"));
    }

    @Test
    public void vienThuNuoc() {
        assertEquals("P", B2502Printer.waterCheck(true));
        assertEquals("F", B2502Printer.waterCheck(false));
        assertEquals("N/A", B2502Printer.waterCheck(null));
    }

    // ------------------------------------------------------------------ dữ liệu trên máy

    @Test
    public void phieuXuatShk_dienSoPhieuKhiTrong() {
        TruckFuelModel local = sample();
        local.setTicketNo(null);
        TruckFuelModel response = new TruckFuelModel();
        response.setShkNoteId(31);
        response.setShkDeliveryNoteNo("PX-0042");
        assertTrue(B2502LocalFields.applyServerNote(local, response));
        assertEquals("PX-0042", local.getTicketNo());
        assertEquals(Integer.valueOf(31), local.getShkNoteId());
        assertFalse("lần hai không đổi gì", B2502LocalFields.applyServerNote(local, response));

        TruckFuelModel typed = sample();
        typed.setTicketNo("123");
        B2502LocalFields.applyServerNote(typed, response);
        assertEquals("Số phiếu đã gõ thì giữ", "123", typed.getTicketNo());

        TruckFuelModel failed = new TruckFuelModel();
        failed.setShkNoteError("SHK 401");
        assertTrue(B2502LocalFields.applyServerNote(typed, failed));
        assertEquals("SHK 401", typed.getShkNoteError());
        assertNull(typed.getShkDeliveryNoteNo());

        assertFalse("server cũ không trả gì thì giữ nguyên",
                B2502LocalFields.applyServerNote(typed, new TruckFuelModel()));
        assertEquals("SHK 401", typed.getShkNoteError());
    }

    @Test
    public void keoVe_giuPhieuXuatShkKhiServerChuaCo() {
        TruckFuelModel local = sample();
        local.setShkReportId(118);
        local.setShkNoteId(31);
        local.setShkDeliveryNoteNo("PX-0042");
        TruckFuelModel remote = new TruckFuelModel();
        B2502LocalFields.keepLocal(local, remote);
        assertEquals(Integer.valueOf(118), remote.getShkReportId());
        assertEquals("PX-0042", remote.getShkDeliveryNoteNo());
        assertEquals("phiếu kéo về chưa có số phiếu thì lấy số phiếu xuất SHK", "PX-0042", remote.getTicketNo());

        TruckFuelModel fixed = new TruckFuelModel();
        fixed.setShkNoteId(31);
        fixed.setShkDeliveryNoteNo("PX-0042");
        local.setShkNoteError("lỗi cũ");
        B2502LocalFields.keepLocal(local, fixed);
        assertNull("server đã tạo được phiếu thì bỏ lỗi cũ", fixed.getShkNoteError());
    }

    @Test
    public void keoVe_serverTraNullThiGiuOMoiTrenMay() {
        TruckFuelModel local = sample();
        local.setDocumentKey("k-1");
        TruckFuelModel remote = new TruckFuelModel();
        remote.setShkClockEnd(837072940d);
        B2502LocalFields.keepLocal(local, remote);
        assertEquals(Double.valueOf(837063746d), remote.getShkClockStart());
        assertEquals("LIT", remote.getShkClockUnit());
        assertEquals("S8814341", remote.getSealNo());
        assertEquals(Double.valueOf(31d), remote.getActualTemperature());
        assertEquals(Double.valueOf(0.7977), remote.getActualDensity());
        assertEquals("Tân Sơn Nhất", remote.getShkWarehouseName());
        assertEquals("k-1", remote.getDocumentKey());

        TruckFuelModel serverHas = new TruckFuelModel();
        serverHas.setSealNo("S-SERVER");
        B2502LocalFields.keepLocal(local, serverHas);
        assertEquals("Server đã có giá trị thì lấy của server", "S-SERVER", serverHas.getSealNo());
    }

    @Test
    public void suaTayDongHo_coLog() {
        TruckFuelModel m = sample();
        String log = B2502LocalFields.meterEditLog("Trước", m, 837063746d, 837063700d);
        assertTrue(log.contains("Trước") && log.contains("837063746 -> 837063700"));
        assertNull(B2502LocalFields.meterEditLog("Sau", m, 1d, 1d));
    }

    @Test
    public void nhapTuSoHoaKho_dienDongHoTruocVaTenKho() {
        TruckFuelModel m = sample();
        m.setShkClockStart(null);
        m.setShkClockUnit(null);
        m.setShkWarehouseId(23);
        ShkDeliverySession s = ShkImport.GSON.fromJson("{ \"ClockStart\": 100.0, \"ClockEnd\": 250.0, "
                + "\"Unit\": \"LIT\" }", ShkDeliverySession.class);
        List<ShkWarehouse> warehouses = ShkImport.GSON.fromJson("[{ \"WarehouseId\": 23, "
                + "\"WarehouseName\": \"Tân Sơn Nhất K3\" }]",
                new com.google.gson.reflect.TypeToken<List<ShkWarehouse>>() { }.getType());
        ShkImport.applySessionExtras(m, s, warehouses);
        assertEquals(Double.valueOf(100d), m.getShkClockStart());
        assertEquals("Form đã có ClockEnd thì giữ", Double.valueOf(837072940d), m.getShkClockEnd());
        assertEquals("LIT", m.getShkClockUnit());
        assertEquals("Tân Sơn Nhất K3", m.getShkWarehouseName());

        ShkImport.unlink(m);
        assertNull(m.getShkClockStart());
        assertNull(m.getShkWarehouseName());
    }

    @Test
    public void tenThuMucAnhKhongThoatRaNgoai() {
        assertEquals("______etc", B2502Files.safeName("../../etc"));
        assertEquals("_", B2502Files.safeName(null));
        assertEquals(4, B2502Files.sampleSize(2400, 1200, 600, 300));
        assertEquals(1, B2502Files.sampleSize(500, 200, 600, 300));
    }

    @Test
    public void lePhaiChua1mm_khongOChuNaoVuotQua592Diem() {
        String[] zpls = {
                B2502Printer.create7808(sample(), opts()),
                B2502Printer.create2502(Collections.singletonList(sample()), at(7, 0, 0), opts())};
        Pattern box = Pattern.compile("\\^FO(\\d+),\\d+\\^FB(\\d+),");
        for (String zpl : zpls) {
            Matcher m = box.matcher(zpl);
            int n = 0;
            while (m.find()) {
                n++;
                int right = Integer.parseInt(m.group(1)) + Integer.parseInt(m.group(2));
                // +1: dòng in đậm in lặp lệch 1 điểm sang phải.
                assertTrue("Ô chữ chạm lề phải: " + m.group(), right <= 600 - 8 + 1);
            }
            assertTrue(n > 10);
        }
    }

    // ------------------------------------------------------------------ tiện ích

    private static List<String> fieldsOf(String zpl) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("\\^FD(.*?)\\^FS", Pattern.DOTALL).matcher(zpl);
        while (m.find()) out.add(m.group(1));
        return out;
    }

    private static String textOf(String zpl) {
        return String.join(" ", fieldsOf(zpl)).replaceAll("\\s+", " ");
    }
}
