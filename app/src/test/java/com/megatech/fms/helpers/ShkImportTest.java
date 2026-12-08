package com.megatech.fms.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.megatech.fms.FMSApplication;
import com.megatech.fms.model.TruckFuelModel;
import com.megatech.fms.model.TruckModel;
import com.megatech.fms.model.shk.ShkDeliverySession;
import com.megatech.fms.model.shk.ShkPrefill;
import com.megatech.fms.model.shk.ShkStaff;
import com.megatech.fms.model.shk.ShkWarehouse;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

/**
 * "Nhập từ Số hoá kho" trên phiếu BM2502, theo {@code BM2502_SHK_MEXUAT_ANDROID.md}
 * (server f55300d). JSON trong test chép từ ví dụ của đặc tả.
 *
 * <p>Chủ dự án chốt ngày 2026-09-30: giờ nạp kế thừa giờ bắt đầu / kết thúc nhập của mẻ, giờ
 * kiểm tra tự điền tối thiểu để lưu được ngay.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = com.megatech.fms.FMSApplication.class)
public class ShkImportTest {

    private static final String WAREHOUSES = "[{ \"WarehouseId\": 23, \"WarehouseCode\": \"SGN\", "
            + "\"WarehouseName\": \"NLHK sân bay Tân Sơn Nhất – K3\","
            + "\"DischargePorts\": [{ \"DischargePortId\": 18, \"DischargePortName\": \"HX1 -SGN K3\", \"IsActive\": true, \"Unit\": \"LIT\" },"
            + "{ \"DischargePortId\": 19, \"DischargePortName\": \"HX2 cũ\", \"IsActive\": false }],"
            + "\"Tanks\": [{ \"TankId\": 161, \"WarehouseId\": 23, \"TankName\": \"K3-T3\", \"TankCode\": \"TK-K3-T3\", \"TankNumber\": 3, \"IsActive\": true }] },"
            + "{ \"WarehouseId\": 10, \"WarehouseCode\": \"HAN\", \"WarehouseName\": \"Nội Bài\" }]";

    private static final String SESSION_30698 = "{ \"DeliverySessionId\": 30698, \"WarehouseId\": 10, "
            + "\"DischargePortId\": 1, \"DischargePortName\": \"HX1_Noi_Bai\","
            + "\"Time\": \"2026-09-29T20:38:59.29\", \"StartTime\": \"2026-09-29T20:26:23\", \"EndTime\": \"2026-09-29T20:38:46\","
            + "\"GrossQuality\": 4692.0, \"Unit\": \"USG\", \"Gallon\": 4692.00, \"ClockStart\": 53381223.0, \"ClockEnd\": 53385915.0,"
            + "\"HasDeliveryNote\": true, \"CertificateNo\": \"832\", \"TankId\": 99, \"TankName\": \"TK-3\","
            + "\"DeliveryPersonId\": 1431, \"DeliveryPersonName\": \"Chu Văn Bài\", \"DeliveryPersonCode\": \"200105010\","
            + "\"NoteTruckCode\": \"HAN3-20-7010\", \"UsedByTruckFuelId\": null }";

    private static final String PREFILL = "{ \"TruckId\": 91, \"TruckCode\": \"HAN3-20-7004\", \"Time\": \"2026-09-29T23:10:00\","
            + "\"Form\": { \"DeliverySessionId\": 30698, \"Amount\": 4692.00, \"QCNo\": \"832\", \"TankNo\": \"TK-3\","
            + "\"ShkWarehouseId\": 10, \"ShkDischargePortId\": 1, \"ShkTankId\": 99,"
            + "\"ShkDeliveryPersonId\": 1431, \"ShkDeliveryPersonName\": \"Chu Văn Bài\", \"ShkDeliveryPersonCode\": \"200105010\","
            + "\"StartTime\": \"2026-09-29T20:26:23\", \"EndTime\": \"2026-09-29T20:38:46\","
            + "\"AccumulateRefuelAmount\": 0.00, \"TruckMeterEnd\": 81307232.00, \"ShkClockEnd\": 53385915.0 },"
            + "\"Meter\": { \"MeterUnit\": \"GAL\", \"Baseline\": 81307232.00 },"
            + "\"Session\": " + SESSION_30698 + ","
            + "\"Warnings\": [{ \"Code\": \"SESSION_OTHER_TRUCK\", \"Message\": \"Phiếu xuất SHK của mẻ này ghi xe nhận HAN3-20-7010, không phải xe HAN3-20-7004.\" }] }";

    /** Mẻ ở SGN: kho chưa lập phiếu xuất, chỉ có số GL, đồng hồ, giờ. */
    private static final String PREFILL_NO_NOTE = "{ \"TruckId\": 91, \"Form\": { \"DeliverySessionId\": 40001, "
            + "\"Amount\": 3000.0, \"ShkWarehouseId\": 23, \"ShkDischargePortId\": 18,"
            + "\"StartTime\": \"2026-09-30T08:00:00\", \"EndTime\": \"2026-09-30T08:20:00\" }, \"Warnings\": [] }";

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        TruckModel setting = new TruckModel();
        setting.setTruckId(91);
        setting.setTruckNo("HAN3-20-7004");
        ((FMSApplication) context).saveSetting(setting, false);
    }

    private static Date at(int day, int hour, int minute, int second) {
        Calendar c = Calendar.getInstance();
        c.set(2026, Calendar.SEPTEMBER, day, hour, minute, second);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTime();
    }

    private static ShkDeliverySession session(String json) {
        return ShkImport.GSON.fromJson(json, ShkDeliverySession.class);
    }

    private static ShkPrefill prefill(String json) {
        ShkImport.Result<ShkPrefill> r = ShkImport.parsePrefill(new HttpResponse(200, json));
        assertTrue(r.error, r.ok());
        return r.data;
    }

    // ------------------------------------------------------------------ đọc JSON

    @Test
    public void docDuocGioCoPhanLeGiay() {
        ShkDeliverySession s = session(SESSION_30698);
        assertEquals("giờ kèm .29 giây vẫn phải đọc được", at(29, 20, 38, 59), s.getTime());
        assertEquals(at(29, 20, 26, 23), s.getStartTime());
        assertEquals(Double.valueOf(4692.0), s.getGallon());
        assertEquals("HAN3-20-7010", s.getNoteTruckCode());
    }

    @Test
    public void khoChiLayHongVaBeDangHoatDong() {
        List<ShkWarehouse> list = ShkImport.parseWarehouses(new HttpResponse(200, WAREHOUSES)).data;
        assertEquals(2, list.size());
        assertEquals("họng ngừng hoạt động không được hiện", 1, list.get(0).getActivePorts().size());
        assertEquals(18, list.get(0).getActivePorts().get(0).getDischargePortId());
        assertEquals("K3-T3", list.get(0).getActiveTanks().get(0).getTankName());
        assertTrue("kho không có họng/bể không được làm hỏng màn hình", list.get(1).getActivePorts().isEmpty());
    }

    @Test
    public void loiMayChuKhongLamHongMaCoCauBao() {
        ShkImport.Result<List<ShkWarehouse>> r = ShkImport.parseWarehouses(new HttpResponse(503, null));
        assertFalse(r.ok());
        assertTrue("503 là SHK mất kết nối, phải bảo nhập tay", r.error.contains("nhập tay"));
        assertTrue("server bản cũ trả 404", ShkImport.parseStaff(new HttpResponse(404, null)).error.contains("chưa hỗ trợ"));
        assertFalse(ShkImport.parseSessions(new HttpResponse(200, "<html>")).ok());
    }

    @Test
    public void thanLoi409LayDungMessage() {
        assertEquals("Mẻ đã có phiếu #812", ShkImport.postErrorMessage(
                new HttpResponse(409, "{\"Success\":false,\"Message\":\"Mẻ đã có phiếu #812\",\"TruckFuelId\":812}")));
        assertTrue("409 không có thân vẫn phải có câu báo",
                ShkImport.postErrorMessage(new HttpResponse(409, null)).contains("chọn mẻ khác"));
    }

    // ------------------------------------------------------------------ danh sách mẻ

    @Test
    public void khoMacDinhTheoSanBayCuaXe() {
        List<ShkWarehouse> list = ShkImport.parseWarehouses(new HttpResponse(200, WAREHOUSES)).data;
        assertEquals(1, ShkImport.defaultWarehouseIndex(list, "HAN"));
        assertEquals(0, ShkImport.defaultWarehouseIndex(list, "sgn"));
        assertEquals("không khớp thì lấy kho đầu", 0, ShkImport.defaultWarehouseIndex(list, "PQC"));
        assertEquals(0, ShkImport.defaultWarehouseIndex(list, null));
    }

    @Test
    public void meGhiDungXeLenDauBoQuaGachVaHoaThuong() {
        ShkDeliverySession other = session(SESSION_30698);
        ShkDeliverySession own = session(SESSION_30698.replace("30698", "30623")
                .replace("HAN3-20-7010", "han3 207004").replace("20:26:23", "08:00:00"));
        List<ShkDeliverySession> sorted = ShkImport.sortSessions(Arrays.asList(other, own), "HAN3-20-7004");
        assertEquals("mẻ của chính xe phải lên đầu dù cũ hơn", 30623, sorted.get(0).getDeliverySessionId());
        assertTrue(ShkImport.isForTruck(own, "HAN3-20-7004"));
        assertFalse(ShkImport.isForTruck(other, "HAN3-20-7004"));
    }

    @Test
    public void dongMeHienSanLuongDonViVaGL() {
        String line = ShkImport.describe(session(SESSION_30698));
        assertEquals("29/09 20:26–20:38 · 4.692 USG = 4.692 GL · CN 832 · TK-3", line);
    }

    @Test
    public void canhBaoMeGhiSaiDonViVuotDungTichXe() {
        ShkDeliverySession wrongUnit = session(SESSION_30698.replace("\"Gallon\": 4692.00", "\"Gallon\": 59185.0"));
        assertTrue(ShkImport.unitCheckMessage(wrongUnit, 5000).contains("Kiểm tra đơn vị"));
        assertNull(ShkImport.unitCheckMessage(session(SESSION_30698), 5000));
        assertNotNull("xe chưa có dung tích vẫn bắt được mẻ trên 12.000 GL (đặc tả mục 9)",
                ShkImport.unitCheckMessage(wrongUnit, 0));
        assertNull("dưới 12.000 GL và xe chưa có dung tích thì không cảnh báo bừa",
                ShkImport.unitCheckMessage(session(SESSION_30698), 0));
        ShkDeliverySession noGallon = session(SESSION_30698.replace("\"Gallon\": 4692.00", "\"Gallon\": null"));
        assertTrue("mẻ không quy đổi được GL cũng phải nhắc",
                ShkImport.unitCheckMessage(noGallon, 5000).contains("Kiểm tra đơn vị"));
    }

    @Test
    public void meSHKGhiXeKhacDuocNhanRa() {
        ShkDeliverySession s = session(SESSION_30698);
        assertTrue(ShkImport.isForOtherTruck(s, "HAN3-20-7004"));
        assertFalse(ShkImport.isForOtherTruck(s, "han3 20 7010"));
        ShkDeliverySession noNote = session(SESSION_30698.replace("\"HAN3-20-7010\"", "null"));
        assertFalse("mẻ chưa có phiếu xuất SHK không phải của xe khác", ShkImport.isForOtherTruck(noNote, "HAN3-20-7004"));
    }

    /** SPEC-SERVER-BM2502-TAO-PHIEU-XUAT-SHK mục 6: prefill gợi ý số niêm chì và Id phiếu hoá nghiệm. */
    @Test
    public void prefillGoiYNiemChiVaPhieuHoaNghiem() {
        String json = PREFILL.replace("\"QCNo\": \"832\",",
                "\"QCNo\": \"832\", \"ShkReportId\": 118, \"SealNumber\": \" S8814341 \",");
        TruckFuelModel model = new TruckFuelModel();
        ShkImport.applyPrefill(model, prefill(json).getForm(), at(30, 9, 0, 0));
        assertEquals("S8814341", model.getSealNo());
        assertEquals(Integer.valueOf(118), model.getShkReportId());

        TruckFuelModel typed = new TruckFuelModel();
        typed.setSealNo("S-TAY");
        ShkImport.applyPrefill(typed, prefill(json).getForm(), at(30, 9, 0, 0));
        assertEquals("niêm chì đã gõ tay thì giữ", "S-TAY", typed.getSealNo());

        ShkImport.unlink(model);
        assertNull("bỏ liên kết thì bỏ Id phiếu hoá nghiệm", model.getShkReportId());
    }

    /** Đặc tả mục 7.4: bỏ liên kết là gửi DeliverySessionId = 0; null thì server giữ mẻ cũ. */
    @Test
    public void boLienKetMeGuiSoKhong() {
        TruckFuelModel model = new TruckFuelModel();
        ShkImport.applyPrefill(model, prefill(PREFILL).getForm(), at(30, 9, 0, 0));
        ShkImport.unlink(model);

        assertFalse("bỏ liên kết thì bể/nhân viên nhập tay lại được", ShkImport.isLinked(model));
        String json = model.toJson();
        assertTrue(json, json.contains("\"DeliverySessionId\":0"));
        assertEquals("số liệu đã điền giữ nguyên để sửa tay", 4692.0, model.getAmount(), 0);
        assertEquals("TK-3", model.getTankNo());
        assertEquals("Chu Văn Bài (200105010)", model.getMaintenanceStaff());
        assertEquals(at(29, 20, 26, 23), model.getStartTime());
    }

    // ------------------------------------------------------------------ cảnh báo

    @Test
    public void mucCanhBaoTheoCode() {
        assertEquals(ShkImport.WarningLevel.BLOCKING, ShkImport.levelOf("SESSION_USED"));
        assertEquals(ShkImport.WarningLevel.UNAVAILABLE, ShkImport.levelOf("SHK_UNAVAILABLE"));
        assertEquals(ShkImport.WarningLevel.MUST_CONFIRM, ShkImport.levelOf("SESSION_OTHER_TRUCK"));
        assertEquals(ShkImport.WarningLevel.INFO, ShkImport.levelOf("METER_GAP"));
        assertEquals("code lạ chỉ là thông tin", ShkImport.WarningLevel.INFO, ShkImport.levelOf("NEW_CODE"));

        List<ShkPrefill.Warning> ws = Arrays.asList(
                new ShkPrefill.Warning("METER_GAP", "a"),
                new ShkPrefill.Warning("SESSION_NOTE_MISMATCH", "b"));
        assertEquals(ShkImport.WarningLevel.MUST_CONFIRM, ShkImport.worstLevel(ws));
        assertEquals("• a\n\n• b", ShkImport.warningText(ws));
        assertNull(ShkImport.worstLevel(prefill(PREFILL_NO_NOTE).getWarnings()));
    }

    // ------------------------------------------------------------------ điền phiếu

    @Test
    public void chepFormVaoPhieuKeThuaGioNhapCuaMe() {
        ShkPrefill p = prefill(PREFILL);
        assertEquals(ShkImport.WarningLevel.MUST_CONFIRM, ShkImport.worstLevel(p.getWarnings()));

        TruckFuelModel model = new TruckFuelModel();
        model.setQcNo("QC-CU");
        ShkImport.applyPrefill(model, p.getForm(), at(30, 9, 0, 0));

        assertEquals(Integer.valueOf(30698), model.getDeliverySessionId());
        assertEquals(4692.0, model.getAmount(), 0);
        assertEquals("832", model.getQcNo());
        assertEquals("TK-3", model.getTankNo());
        assertEquals(Integer.valueOf(99), model.getShkTankId());
        assertEquals(Integer.valueOf(1431), model.getShkDeliveryPersonId());
        assertEquals("nhân viên bảo quản chính là nhân viên kho xuất, dạng Họ tên (Mã NV)",
                "Chu Văn Bài (200105010)", model.getMaintenanceStaff());
        assertEquals("200105010", model.getShkDeliveryPersonCode());
        assertEquals(Integer.valueOf(10), model.getShkWarehouseId());
        assertEquals(Double.valueOf(81307232.0), model.getTruckMeterEnd());
        assertEquals(Double.valueOf(53385915.0), model.getShkClockEnd());

        assertEquals("giờ bắt đầu nạp là giờ bắt đầu nhập của mẻ", at(29, 20, 26, 23), model.getStartTime());
        assertEquals("giờ kết thúc nạp là giờ kết thúc nhập của mẻ", at(29, 20, 38, 46), model.getEndTime());
        assertEquals("phiếu phải lưu được ngay", B2502TimeRules.Problem.OK, B2502TimeRules.check(
                model.getStartTime(), model.getEndTime(), model.getTestStartTime(), model.getTestEndTime()));
        assertTrue(ShkImport.isLinked(model));
    }

    @Test
    public void khoChuaLapPhieuXuatThiGiuSoCnVaDeTrongBeNhanVien() {
        TruckFuelModel model = new TruckFuelModel();
        model.setQcNo("QC-CU");
        // phiếu đang gắn một mẻ khác của HAN: đổi sang mẻ SGN thì bể/nhân viên cũ không còn đúng
        ShkImport.applyPrefill(model, prefill(PREFILL).getForm(), at(30, 9, 0, 0));
        ShkImport.applyPrefill(model, prefill(PREFILL_NO_NOTE).getForm(), at(30, 9, 0, 0));

        assertEquals(Integer.valueOf(40001), model.getDeliverySessionId());
        assertEquals(3000.0, model.getAmount(), 0);
        assertEquals("kho không có số CN thì giữ số đang có cho người dùng soát", "832", model.getQcNo());
        assertNull("bể của mẻ cũ phải bị xoá để chọn lại", model.getShkTankId());
        assertNull(model.getTankNo());
        assertNull("nhân viên của mẻ cũ phải bị xoá để chọn lại", model.getShkDeliveryPersonId());
        assertNull("nhân viên bảo quản của mẻ cũ phải bị xoá", model.getMaintenanceStaff());
        assertEquals(Integer.valueOf(23), model.getShkWarehouseId());
        assertEquals(at(30, 8, 0, 0), model.getStartTime());
        assertEquals(at(30, 8, 20, 0), model.getEndTime());

        ShkWarehouse sgn = ShkImport.parseWarehouses(new HttpResponse(200, WAREHOUSES)).data.get(0);
        // danh sách bể của kho (không phải tại giờ xuất mẻ): chỉ đổi bể, không đụng số CN
        assertEquals(ShkImport.QcOutcome.KEPT, ShkImport.applyTank(model, sgn.getActiveTanks().get(0), false));
        assertEquals("832", model.getQcNo());
        assertEquals(Integer.valueOf(161), model.getShkTankId());
        assertEquals("K3-T3", model.getTankNo());
        ShkImport.applyStaff(model, new ShkStaff(77, "Nguyễn Văn A", "300"));
        assertEquals("chọn nhân viên kho thì điền vào ô nhân viên bảo quản", "Nguyễn Văn A (300)", model.getMaintenanceStaff());
        assertEquals(Integer.valueOf(77), model.getShkDeliveryPersonId());
    }

    // ------------------------------------------------------------------ nhân viên bảo quản

    /** Chủ dự án chốt 2026-09-30: chọn từ Số hoá kho, điền chữ "Họ tên (Mã NV)" vào ô nhân viên bảo quản. */
    @Test
    public void nhanVienBaoQuanDangHoTenMaNhanVien() {
        assertEquals("Chu Văn Bài (200105010)", ShkImport.staffLabel(" Chu Văn Bài ", "200105010"));
        assertEquals("không có mã thì chỉ họ tên", "Chu Văn Bài", ShkImport.staffLabel("Chu Văn Bài", " "));
        assertNull(ShkImport.staffLabel(null, "200105010"));
    }

    @Test
    public void phieuNhapTayChonNhanVienChiDienChuKhongGuiIdSHK() {
        TruckFuelModel manual = new TruckFuelModel();
        ShkImport.applyStaff(manual, new ShkStaff(77, "Nguyễn Văn A", "300"));

        assertEquals("Nguyễn Văn A (300)", manual.getMaintenanceStaff());
        assertNull("phiếu không gắn mẻ thì server không có kho để đối chiếu nhân viên",
                manual.getShkDeliveryPersonId());
        assertFalse(manual.toJson().contains("ShkDeliveryPersonId"));
    }

    /**
     * Chủ dự án chốt 2026-09-30: xe chỉ chọn được kho của sân bay mình; riêng Tân Sơn Nhất
     * chọn được cả SGN K1 ({@code SGN1}) và SGN K3 ({@code SGN}).
     */
    @Test
    public void chiChonKhoCuaSanBayXeTanSonNhatDuocHaiKho() {
        List<ShkWarehouse> all = ShkImport.parseWarehouses(new HttpResponse(200, "["
                + "{\"WarehouseId\":23,\"WarehouseCode\":\"SGN\",\"WarehouseName\":\"Tân Sơn Nhất – K3\"},"
                + "{\"WarehouseId\":21,\"WarehouseCode\":\"SGN1\",\"WarehouseName\":\"Tân Sơn Nhất – K1\"},"
                + "{\"WarehouseId\":10,\"WarehouseCode\":\"HAN\",\"WarehouseName\":\"Nội Bài\"},"
                + "{\"WarehouseId\":30,\"WarehouseCode\":\"DAD\",\"WarehouseName\":\"Đà Nẵng\"},"
                + "{\"WarehouseId\":40,\"WarehouseCode\":\"HANX\",\"WarehouseName\":\"không phải HAN\"}]")).data;

        List<ShkWarehouse> sgn = ShkImport.warehousesForAirport(all, "sgn ");
        assertEquals(2, sgn.size());
        assertEquals(23, sgn.get(0).getWarehouseId());
        assertEquals(21, sgn.get(1).getWarehouseId());

        List<ShkWarehouse> han = ShkImport.warehousesForAirport(all, "HAN");
        assertEquals("HANX không phải kho của HAN", 1, han.size());
        assertEquals(10, han.get(0).getWarehouseId());

        assertTrue("sân bay không có kho thì danh sách rỗng",
                ShkImport.warehousesForAirport(all, "PQC").isEmpty());
        assertTrue("không xác định được sân bay thì khoá hết, không lấy nhầm kho sân bay khác",
                ShkImport.warehousesForAirport(all, null).isEmpty());
    }

    private static com.megatech.fms.model.AirportsModel airport(int id, String code) {
        com.megatech.fms.model.AirportsModel a = new com.megatech.fms.model.AirportsModel();
        a.setId(id);
        a.setCode(code);
        return a;
    }

    /** Sân bay lấy theo tài khoản đang đăng nhập (AirportId), không theo cài đặt xe. */
    @Test
    public void sanBayTheoTaiKhoanDangNhap() {
        List<com.megatech.fms.model.AirportsModel> airports = Arrays.asList(airport(1, "HAN"), airport(3, "SGN"));
        assertEquals("tra mã theo AirportId của tài khoản", "SGN",
                ShkImport.loginAirportCode(airports, 3, "Chi nhánh miền Nam", "HAN"));
        assertEquals("Airport là mã sân bay thì dùng được", "HAN",
                ShkImport.loginAirportCode(airports, 0, "han", "SGN"));
        assertEquals("không tra được tài khoản thì dùng sân bay cài cho xe", "DAD",
                ShkImport.loginAirportCode(airports, 99, "Chi nhánh", "dad"));
        assertEquals("bảng sân bay chưa đồng bộ vẫn dùng được sân bay của xe", "DAD",
                ShkImport.loginAirportCode(null, 3, null, "DAD"));
        assertNull(ShkImport.loginAirportCode(null, 0, null, " "));
    }

    /** Chủ dự án chốt 2026-09-30: số GL của mẻ làm tròn khi điền vào phiếu. */
    @Test
    public void soGallonCuaMeDuocLamTron() {
        TruckFuelModel model = new TruckFuelModel();
        ShkImport.applyPrefill(model, prefill(PREFILL.replace("\"Amount\": 4692.00", "\"Amount\": 4003.4")).getForm(),
                at(30, 9, 0, 0));
        assertEquals(4003.0, model.getAmount(), 0);
        ShkImport.applyPrefill(model, prefill(PREFILL.replace("\"Amount\": 4692.00", "\"Amount\": 4003.5")).getForm(),
                at(30, 9, 0, 0));
        assertEquals("từ 0,5 làm tròn lên", 4004.0, model.getAmount(), 0);
    }

    @Test
    public void khoLayDanhSachNhanVien() {
        List<ShkWarehouse> list = ShkImport.parseWarehouses(new HttpResponse(200, WAREHOUSES)).data;
        TruckFuelModel manual = new TruckFuelModel();
        assertEquals("phiếu nhập tay: kho theo sân bay của xe", Integer.valueOf(10),
                ShkImport.staffWarehouseId(manual, null, list, "HAN"));
        assertEquals("ưu tiên kho chọn lần trước", Integer.valueOf(23),
                ShkImport.staffWarehouseId(manual, 23, list, "SGN"));
        assertEquals("kho chọn lần trước thuộc sân bay khác thì bỏ qua", Integer.valueOf(10),
                ShkImport.staffWarehouseId(manual, 23, list, "HAN"));
        assertNull("sân bay không có kho SHK thì nhập tay", ShkImport.staffWarehouseId(manual, null, list, "PQC"));
        assertNull("chưa từng tải danh sách kho thì không đoán", ShkImport.staffWarehouseId(manual, null, null, "HAN"));

        TruckFuelModel linked = new TruckFuelModel();
        ShkImport.applyPrefill(linked, prefill(PREFILL).getForm(), at(30, 9, 0, 0));
        assertEquals("phiếu gắn mẻ: kho của mẻ", Integer.valueOf(10),
                ShkImport.staffWarehouseId(linked, 23, list, "SGN"));
    }

    /**
     * Không có mạng / Số hoá kho lỗi: vẫn chọn được nhân viên từ danh sách lưu lần trước.
     * Chưa từng lưu thì trả lỗi để màn hình mở ô nhập tay.
     */
    @Test
    public void matMangVanDungDanhSachNhanVienDaLuu() {
        final HttpResponse[] next = {new HttpResponse(200,
                "[{\"WarehouseId\":10,\"CustomerId\":1431,\"FullName\":\"Chu Văn Bài\",\"EmployeeCode\":\"200105010\"}]")};
        HttpClient http = new HttpClient("test-token") {
            @Override
            public HttpResponse getShkStaff(int warehouseId, String q) {
                return next[0];
            }
        };
        DataHelper.installTestDependencies(null, http);
        try {
            ShkImport.Result<List<ShkStaff>> online = DataHelper.getShkStaff(10);
            assertTrue(online.ok());
            assertFalse(online.fromCache);

            next[0] = new HttpResponse(502, null); // mất mạng
            ShkImport.Result<List<ShkStaff>> offline = DataHelper.getShkStaff(10);
            assertTrue("mất mạng vẫn phải có danh sách đã lưu", offline.ok());
            assertTrue(offline.fromCache);
            assertEquals("Chu Văn Bài", offline.data.get(0).getFullName());

            ShkImport.Result<List<ShkStaff>> never = DataHelper.getShkStaff(99);
            assertFalse("kho chưa từng lưu: báo lỗi để màn hình cho nhập tay", never.ok());
            assertFalse(ShkImport.Result.offline(ShkCache.getStaff(99)).ok());
        } finally {
            DataHelper.resetTestDependencies();
        }
    }

    @Test
    public void mauMoiChuaGanMeThiBeVanGoTay() {
        assertFalse(ShkImport.isLinked(new TruckFuelModel()));
    }

    @Test
    public void guiLenServerDungTenTruong() {
        TruckFuelModel model = new TruckFuelModel();
        ShkImport.applyPrefill(model, prefill(PREFILL).getForm(), at(30, 9, 0, 0));
        String json = model.toJson();
        assertTrue(json, json.contains("\"DeliverySessionId\":30698"));
        assertTrue(json, json.contains("\"ShkTankId\":99"));
        assertTrue(json, json.contains("\"ShkDeliveryPersonId\":1431"));
        assertTrue(json, json.contains("\"TruckMeterEnd\":8.1307232E7"));
        assertTrue(json, json.contains("\"QCNo\":\"832\""));
        assertTrue("server nhận AccumulateRefuelAmount, không phải AccumulatedRefuelAmount",
                json.contains("\"AccumulateRefuelAmount\":"));
        assertFalse("phiếu nhập tay không được gửi DeliverySessionId",
                new TruckFuelModel().toJson().contains("DeliverySessionId"));
    }

    // ------------------------------------------------------------------ phiếu hoá nghiệm theo bể

    /**
     * Thông báo server 30-09-2026 (đặc tả mục 6.3): prefill trả {@code Tanks}, mỗi bể kèm phiếu
     * hoá nghiệm mới nhất TẠI GIỜ XUẤT MẺ. Mẻ có bể nhưng kho chưa ghi số chứng nhận.
     */
    private static final String PREFILL_TANKS = "{ \"TruckId\": 91,"
            + "\"Form\": { \"DeliverySessionId\": 30698, \"QCNo\": null, \"TankNo\": \"TK-3\","
            + "\"ShkWarehouseId\": 10, \"ShkTankId\": 99 },"
            + "\"Tanks\": ["
            + "{ \"TankId\": 99, \"TankName\": \"TK-3\", \"IsActive\": true, \"LatestReportId\": 5,"
            + "  \"LatestReportNo\": \"832\", \"LatestReportDate\": \"2026-09-29T08:00:00\" },"
            + "{ \"TankId\": 100, \"TankName\": \"TK-4\", \"IsActive\": true, \"LatestReportId\": 6,"
            + "  \"LatestReportNo\": \"833\", \"LatestReportDate\": \"2026-09-28T07:00:00.5\" },"
            + "{ \"TankId\": 161, \"TankName\": \"K3-T3\", \"IsActive\": true, \"LatestReportId\": null,"
            + "  \"LatestReportNo\": null, \"LatestReportDate\": null },"
            + "{ \"TankId\": 5, \"TankName\": \"Bể cũ\", \"IsActive\": false } ] }";

    private static ShkWarehouse.Tank tank(ShkPrefill p, int id) {
        for (ShkWarehouse.Tank t : p.getTanks())
            if (t.getTankId() == id) return t;
        throw new AssertionError("không có bể " + id);
    }

    @Test
    public void prefillCoDanhSachBeKemPhieuHoaNghiemTaiGioXuat() {
        ShkPrefill p = prefill(PREFILL_TANKS);

        assertEquals("bể ngừng hoạt động không hiện", 3, p.getTanks().size());
        assertEquals("TK-3 · PHN 832 (29/09)", ShkImport.tankLabel(tank(p, 99), true));
        assertEquals("K3-T3 · chưa có phiếu hoá nghiệm", ShkImport.tankLabel(tank(p, 161), true));
        assertEquals("danh sách của kho: chỉ tên bể", "TK-3", ShkImport.tankLabel(tank(p, 99), false));
    }

    @Test
    public void formCoBeMaThieuSoCnThiLaySoCuaBeTaiGioXuat() {
        ShkPrefill p = prefill(PREFILL_TANKS);
        TruckFuelModel model = new TruckFuelModel();
        model.setQcNo("QC-XE-KHAC");
        ShkImport.applyPrefill(model, p.getForm(), at(30, 9, 0, 0));
        assertEquals("applyPrefill giữ số đang có khi Form không có số", "QC-XE-KHAC", model.getQcNo());

        assertTrue(ShkImport.fillQcFromBatchTanks(model, p.getForm(), p.getTanks()));
        assertEquals("số của bể TK-3 tại giờ xuất phải thay số cũ trên máy", "832", model.getQcNo());
    }

    @Test
    public void formDaCoSoCnThiKhongThaySoCuaKho() {
        ShkPrefill p = prefill(PREFILL);
        TruckFuelModel model = new TruckFuelModel();
        ShkImport.applyPrefill(model, p.getForm(), at(30, 9, 0, 0));

        assertFalse(ShkImport.fillQcFromBatchTanks(model, p.getForm(),
                prefill(PREFILL_TANKS).getTanks()));
        assertEquals("832", model.getQcNo());
    }

    /** Đổi sang bể khác: số chứng nhận đi theo bể (thông báo server 30-09-2026). */
    @Test
    public void doiBeThiSoHoaNghiemDoiTheoBe() {
        ShkPrefill p = prefill(PREFILL_TANKS);
        TruckFuelModel model = new TruckFuelModel();
        ShkImport.applyPrefill(model, prefill(PREFILL).getForm(), at(30, 9, 0, 0));
        assertEquals("832", model.getQcNo());

        assertEquals(ShkImport.QcOutcome.FILLED, ShkImport.applyTank(model, tank(p, 100), true));
        assertEquals("TK-4", model.getTankNo());
        assertEquals(Integer.valueOf(100), model.getShkTankId());
        assertEquals("833", model.getQcNo());

        assertEquals(ShkImport.QcOutcome.FILLED, ShkImport.applyTank(model, tank(p, 99), true));
        assertEquals("832", model.getQcNo());
    }

    /** Mẻ đã có phiếu xuất SHK: chọn lại đúng bể cũ thì giữ số kho đã dùng. */
    @Test
    public void chonLaiDungBeCuThiGiuSoKhoDaDung() {
        ShkPrefill p = prefill(PREFILL_TANKS);
        TruckFuelModel model = new TruckFuelModel();
        ShkImport.applyPrefill(model, prefill(PREFILL).getForm(), at(30, 9, 0, 0));
        model.setQcNo("831");   // số kho đã dùng khác phiếu mới nhất

        assertEquals(ShkImport.QcOutcome.KEPT, ShkImport.applyTank(model, tank(p, 99), true));
        assertEquals("831", model.getQcNo());
    }

    /**
     * Bể chưa có phiếu (khoảng 1/3 bể chưa được SHK gán mã nhiên liệu): XOÁ số cũ để người dùng
     * nhập — giữ số của bể khác là in sai chứng nhận chất lượng.
     */
    @Test
    public void beChuaCoPhieuThiXoaSoVaNhacNhapTay() {
        ShkPrefill p = prefill(PREFILL_TANKS);
        TruckFuelModel model = new TruckFuelModel();
        ShkImport.applyPrefill(model, prefill(PREFILL).getForm(), at(30, 9, 0, 0));

        assertEquals(ShkImport.QcOutcome.CLEARED, ShkImport.applyTank(model, tank(p, 161), true));
        assertEquals("K3-T3", model.getTankNo());
        assertNull(model.getQcNo());
    }

    @Test
    public void chonPhieuKhacTrong5PhieuGanNhat() {
        String json = "[{ \"ReportId\": 6, \"CertificateNo\": \"833\", \"CertificateDate\": \"2026-09-29T08:00:00\","
                + " \"CreatedTime\": \"2026-09-29T08:05:00.1\", \"IsLatest\": true },"
                + "{ \"ReportId\": 5, \"CertificateNo\": \"832\", \"CertificateDate\": null,"
                + " \"CreatedTime\": \"2026-09-27T09:00:00\", \"IsLatest\": false }]";
        List<com.megatech.fms.model.shk.ShkReport> reports =
                ShkImport.parseReports(new HttpResponse(200, json)).data;

        assertEquals(2, reports.size());
        assertEquals("PHN 833 · 29/09/2026 · mới nhất", ShkImport.reportLabel(reports.get(0)));
        assertEquals("không có ngày chứng nhận thì lấy ngày tạo", "PHN 832 · 27/09/2026",
                ShkImport.reportLabel(reports.get(1)));

        TruckFuelModel model = new TruckFuelModel();
        model.setQcNo("833");
        ShkImport.applyReport(model, reports.get(1));
        assertEquals("832", model.getQcNo());
    }

    /** Server chưa publish API (đo 30-09-2026: 404) thì báo lỗi để màn hình chuyển nhập tay. */
    @Test
    public void apiPhieuHoaNghiemChuaCoThiBaoLoi() {
        ShkImport.Result<List<com.megatech.fms.model.shk.ShkReport>> r =
                ShkImport.parseReports(new HttpResponse(404, null));
        assertFalse(r.ok());
        assertEquals(404, r.code);
    }

    // ------------------------------------------------------------------ nhân viên

    @Test
    public void timNhanVienKhongDauVaGiuNguoiDuocGoiY() {
        List<ShkStaff> staff = Arrays.asList(
                new ShkStaff(1431, "Chu Văn Bài", "200105010"),
                new ShkStaff(1500, "Đỗ Thị Hoa", "200105011"));

        assertEquals(1, ShkImport.staffChoices(staff, "bai", null, null, null).size());
        assertEquals("tìm theo mã", 1500, ShkImport.staffChoices(staff, "011", null, null, null).get(0).getCustomerId());
        assertEquals("đ gõ thành d", 1, ShkImport.staffChoices(staff, "do thi", null, null, null).size());

        List<ShkStaff> withMissing = ShkImport.staffChoices(staff, "", 9999, "Người Ngoài", "999");
        assertEquals("người gợi ý không có trong danh sách phải hiện ở đầu", 9999, withMissing.get(0).getCustomerId());
        assertEquals(3, withMissing.size());
        assertEquals("người gợi ý có sẵn thì không thêm lần nữa",
                2, ShkImport.staffChoices(staff, "", 1431, "Chu Văn Bài", "200105010").size());
    }

    // ------------------------------------------------------------------ đồng hồ xe

    private static ShkPrefill prefillWithMeter(String unit, Double baseline, Double current) {
        String meter = "\"Meter\": { \"MeterUnit\": \"" + unit + "\""
                + (baseline != null ? ", \"Baseline\": " + baseline : "")
                + (current != null ? ", \"CurrentMeter\": " + current : "") + " }";
        return prefill("{ \"TruckId\": 91, \"Form\": { \"DeliverySessionId\": 30698, \"Amount\": 5232.0,"
                + " \"AccumulateRefuelAmount\": 0.0, \"TruckMeterEnd\": 1.0 }, " + meter + " }");
    }

    /**
     * Chủ dự án chốt 2026-10-02: số gallon xe cần nhập = số đồng hồ kết thúc hiện tại − số đồng
     * hồ kết thúc ở phiếu BM2502 trước, điền vào ô "đã xuất cho tàu bay".
     */
    @Test
    public void soGallonCanNhapTinhTuDongHoXe() {
        ShkPrefill p = prefillWithMeter("GAL", 81302000.0, 81307232.4);
        TruckFuelModel model = new TruckFuelModel();
        ShkImport.applyPrefill(model, p.getForm(), at(30, 9, 0, 0));
        ShkImport.MeterFill fill = ShkImport.applyMeter(model, p);

        assertEquals(5232.0, fill.gallon, 0);
        assertEquals("ô đã xuất cho tàu bay = hiệu hai số đồng hồ", 5232.0, model.getAccumulateRefuelAmount(), 0);
        assertEquals(Double.valueOf(81307232.4), model.getTruckMeterEnd());
        assertFalse(fill.localBaseline);
        assertEquals("Đồng hồ xe: 81.307.232 − 81.302.000 = 5.232 GL", ShkImport.meterText(fill, 5232));
    }

    @Test
    public void dongHoDemLitQuyRaGallon() {
        ShkImport.MeterFill fill = ShkImport.meterFill(prefillWithMeter("L", 1000.0, 38854.0));
        assertEquals("37.854 lít = 10.000 GL", 10000.0, fill.gallon, 0);
        assertTrue(ShkImport.meterText(fill, 10000).contains("(lít)"));
    }

    /** Phiếu trước tạo offline, chưa đồng bộ: server chưa có số đồng hồ của nó, dùng số trên máy. */
    @Test
    public void phieuTruocChuaDongBoThiLaySoDongHoTrenMay() {
        ShkPrefill p = prefillWithMeter("GAL", 1000.0, 9000.0);
        p.setLocalBaseline(5000.0);
        ShkImport.MeterFill fill = ShkImport.meterFill(p);
        assertEquals("số lớn hơn là của phiếu gần hơn", 4000.0, fill.gallon, 0);
        assertTrue(fill.localBaseline);
        assertTrue(ShkImport.meterText(fill, 4000).contains("trên máy"));

        p.setLocalBaseline(500.0);
        assertEquals("số trên máy cũ hơn server thì dùng server", 8000.0, ShkImport.meterFill(p).gallon, 0);

        ShkPrefill noServer = prefillWithMeter("GAL", null, 9000.0);
        noServer.setLocalBaseline(6000.0);
        assertEquals("server không có phiếu trước", 3000.0, ShkImport.meterFill(noServer).gallon, 0);

        p.setLocalBaseline(9500.0);
        assertEquals("số trên máy lớn hơn đồng hồ hiện tại là sai, bỏ qua", 8000.0,
                ShkImport.meterFill(p).gallon, 0);
    }

    @Test
    public void thieuSoDongHoThiGiuSoServerDaDien() {
        TruckFuelModel model = new TruckFuelModel();
        ShkPrefill noCurrent = prefillWithMeter("GAL", 1000.0, null);
        ShkImport.applyPrefill(model, noCurrent.getForm(), at(30, 9, 0, 0));
        model.setAccumulateRefuelAmount(123);
        assertNull(ShkImport.applyMeter(model, noCurrent));
        assertEquals(123.0, model.getAccumulateRefuelAmount(), 0);
        assertNull("đồng hồ giảm thì không tính bừa", ShkImport.meterFill(prefillWithMeter("GAL", 9000.0, 8000.0)));
        assertNull(ShkImport.meterText(null, 100));
    }

    @Test
    public void canhBaoKhiSoGLCuaMeLechSoDongHo() {
        ShkImport.MeterFill fill = ShkImport.meterFill(prefillWithMeter("GAL", 0.0, 5000.0));
        assertFalse("lệch 20 GL vẫn coi là khớp", ShkImport.meterMismatch(fill, 5020));
        assertFalse("lệch dưới 2% số GL mẻ là khớp", ShkImport.meterMismatch(fill, 5090));
        assertTrue(ShkImport.meterMismatch(fill, 5200));
        assertTrue(ShkImport.meterText(fill, 5200).contains("Lệch 200 GL"));
        assertFalse("mẻ không có số GL thì không so", ShkImport.meterMismatch(fill, 0));
    }

    private static TruckFuelModel form(int localId, int truckId, int day, int hour, Double meterEnd) {
        TruckFuelModel f = new TruckFuelModel();
        f.setLocalId(localId);
        f.setTruckId(truckId);
        f.setTime(at(day, hour, 0, 0));
        f.setTruckMeterEnd(meterEnd);
        return f;
    }

    @Test
    public void soDongHoPhieuTruocLayPhieuGanNhatCuaXe() {
        TruckFuelModel deleted = form(4, 91, 29, 22, 9999.0);
        deleted.setDeleted(true);
        List<TruckFuelModel> forms = Arrays.asList(
                form(1, 91, 28, 8, 1000.0),
                form(2, 91, 29, 8, 2000.0),
                form(3, 77, 29, 20, 5000.0),     // xe khác
                deleted,
                form(5, 91, 29, 21, null),       // phiếu cũ chưa có số đồng hồ
                form(6, 91, 30, 23, 7000.0));    // sau phiếu đang lập

        TruckFuelModel current = form(0, 91, 30, 9, null);
        assertEquals(Double.valueOf(2000.0), ShkImport.previousTruckMeterEnd(forms, 91, current));

        TruckFuelModel editing = form(2, 91, 29, 8, 2000.0);
        assertEquals("sửa phiếu thì không lấy chính nó", Double.valueOf(1000.0),
                ShkImport.previousTruckMeterEnd(forms, 91, editing));
        assertNull(ShkImport.previousTruckMeterEnd(forms, 12, current));
    }
}
