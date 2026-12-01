package com.megatech.fms.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.megatech.fms.model.AirlineModel;
import com.megatech.fms.enums.INVOICE_TYPE;
import com.megatech.fms.model.REFUEL_ITEM_STATUS;
import com.megatech.fms.model.RefuelItemData;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Nhóm trường chuyến bay: sửa trên một xe thì tự áp cho các xe còn lại của chuyến.
 *
 * <p>Chủ dự án chốt ngày 2026-11-25 sau sự cố DV5331: xe SKP-20-734 sửa số hiệu tàu bay
 * UP-3739 → UP-B3739 nhưng mẻ của xe SKP-20-731 vẫn giữ UP-3739, phiếu gộp 261BAY0 in ra
 * UP-3739. Các trường áp chung: số hiệu, loại tàu, bãi đỗ, hãng bay, loại chuyến, chặng bay.
 */
public class FlightHeaderFieldsTest {

    private static RefuelItemData batch(String uid, String truck, int flightId,
                                        REFUEL_ITEM_STATUS status) {
        RefuelItemData item = new RefuelItemData();
        item.setUniqueId(uid);
        item.setTruckNo(truck);
        item.setFlightId(flightId);
        item.setFlightUniqueId("flight-" + flightId);
        item.setFlightCode("DV5331");
        item.setRefuelItemType(RefuelItemData.REFUEL_ITEM_TYPE.REFUEL);
        item.setStatus(status);
        item.setAircraftCode("UP-3739");
        item.setAircraftType("A320");
        item.setParkingLot("12");
        item.setRouteName("SGN-HAN");
        item.setRealAmount(3076);
        item.setStartNumber(39619108);
        item.setEndNumber(39622184);
        item.setDensity(0.79);
        return item;
    }

    private static AirlineModel airline(int id, String code) {
        AirlineModel airline = new AirlineModel();
        airline.setId(id);
        airline.setCode(code);
        return airline;
    }

    @Test
    public void suaSoHieuTauBayChiBaoDoiDungKhoaAircraftCode() {
        RefuelItemData own = batch("own", "SKP-20-734", 2207016, REFUEL_ITEM_STATUS.DONE);
        RefuelItemData before = own.deepCopyRaw();
        own.setAircraftCode("UP-B3739");

        assertEquals(Collections.singleton("AircraftCode"),
                FlightHeaderFields.changedKeys(before, own));
    }

    @Test
    public void chepSangMeXeKhacChiDoiTruongChuyenBayKhongDongSoLieu() {
        RefuelItemData own = batch("own", "SKP-20-734", 2207016, REFUEL_ITEM_STATUS.DONE);
        own.setAircraftCode("UP-B3739");
        own.setRouteName("SGN-DAD");
        RefuelItemData other = batch("other", "SKP-20-731", 2207016, REFUEL_ITEM_STATUS.DONE);
        other.setRealAmount(954);
        other.setStartNumber(12738018);
        other.setEndNumber(12738972);

        FlightHeaderFields.copy(own, other, Arrays.asList("AircraftCode", "RouteName"));

        assertEquals("UP-B3739", other.getAircraftCode());
        assertEquals("SGN-DAD", other.getRouteName());
        assertEquals("khoá không được chọn phải giữ nguyên", "12", other.getParkingLot());
        assertEquals("số liệu mẻ xe khác không được đổi", 954, other.getRealAmount(), 0d);
        assertEquals(12738018, other.getStartNumber(), 0d);
        assertEquals("SKP-20-731", other.getTruckNo());
    }

    @Test
    public void doiHangBayVaLoaiChuyenKeoTheoGiaVatMauIn() {
        RefuelItemData own = batch("own", "SKP-20-734", 1, REFUEL_ITEM_STATUS.DONE);
        own.setAirlineModel(airline(5, "VJ"));
        own.setAirlineId(5);
        RefuelItemData before = own.deepCopyRaw();

        own.setAirlineModel(airline(9, "QH"));
        own.setAirlineId(9);
        own.setInternational(true);
        own.setPrice(812.5);
        own.setTaxRate(0.1);
        own.setPrintTemplate(INVOICE_TYPE.INVOICE);

        Set<String> keys = FlightHeaderFields.changedKeys(before, own);
        assertTrue(keys.containsAll(Arrays.asList("AirlineModel", "AirlineId",
                "IsInternational", "Price", "TaxRate", "PrintTemplate")));

        RefuelItemData other = batch("other", "SKP-20-731", 1, REFUEL_ITEM_STATUS.DONE);
        FlightHeaderFields.copy(own, other, keys);
        assertEquals(Integer.valueOf(9), other.getAirlineModel().getId());
        assertEquals(9, other.getAirlineId());
        assertTrue(other.isInternational());
        assertEquals(812.5, other.getPrice(), 0d);
        assertEquals(0.1, other.getTaxRate(), 0d);
        assertEquals(INVOICE_TYPE.INVOICE, other.getPrintTemplate());
    }

    @Test
    public void hangBaySoTheoMaKhongTheoObject() {
        RefuelItemData own = batch("own", "SKP-20-734", 1, REFUEL_ITEM_STATUS.DONE);
        own.setAirlineModel(airline(5, "VJ"));
        RefuelItemData before = own.deepCopyRaw();
        own.setAirlineModel(airline(5, "VJ")); // nạp lại cùng hãng — object mới

        assertFalse(FlightHeaderFields.changedKeys(before, own).contains("AirlineModel"));
    }

    @Test
    public void meXeKhacDaDoneCungChuyenThiDuocAp() {
        RefuelItemData own = batch("own", "SKP-20-734", 7, REFUEL_ITEM_STATUS.DONE);
        RefuelItemData other = batch("other", "SKP-20-731", 7, REFUEL_ITEM_STATUS.DONE);
        assertEquals(FlightHeaderFields.Skip.NONE, FlightHeaderFields.skipReason(own, other));
    }

    /** Xe kia còn đang tra nạp: đẩy bản replica lên dễ đè số đồng hồ họ đang ghi. */
    @Test
    public void meXeKhacChuaDoneThiKhongAp() {
        RefuelItemData own = batch("own", "SKP-20-734", 7, REFUEL_ITEM_STATUS.DONE);
        RefuelItemData other = batch("other", "SKP-20-731", 7, REFUEL_ITEM_STATUS.PROCESSING);
        assertEquals(FlightHeaderFields.Skip.NOT_DONE, FlightHeaderFields.skipReason(own, other));
    }

    @Test
    public void meDaXuatHoaDonThiKhongAp() {
        RefuelItemData own = batch("own", "SKP-20-734", 7, REFUEL_ITEM_STATUS.DONE);
        RefuelItemData exported = batch("a", "SKP-20-731", 7, REFUEL_ITEM_STATUS.DONE);
        exported.setExported(true);
        RefuelItemData invoiced = batch("b", "SKP-20-735", 7, REFUEL_ITEM_STATUS.DONE);
        invoiced.setInvoiceNumber("00001234");

        assertEquals(FlightHeaderFields.Skip.DOCUMENT_ISSUED,
                FlightHeaderFields.skipReason(own, exported));
        assertEquals(FlightHeaderFields.Skip.DOCUMENT_ISSUED,
                FlightHeaderFields.skipReason(own, invoiced));
    }

    /** Phiếu đã in (chưa xuất hoá đơn) vẫn phải áp — đúng trường hợp DV5331. */
    @Test
    public void meDaInPhieuNhungChuaXuatHoaDonVanDuocAp() {
        RefuelItemData own = batch("own", "SKP-20-734", 7, REFUEL_ITEM_STATUS.DONE);
        RefuelItemData other = batch("other", "SKP-20-731", 7, REFUEL_ITEM_STATUS.DONE);
        other.setReceiptNumber("261BAY0");
        other.setReceiptCount(1);
        assertEquals(FlightHeaderFields.Skip.NONE, FlightHeaderFields.skipReason(own, other));
    }

    @Test
    public void khacChuyenHoacKhacLoaiMeThiKhongAp() {
        RefuelItemData own = batch("own", "SKP-20-734", 7, REFUEL_ITEM_STATUS.DONE);
        RefuelItemData otherFlight = batch("x", "SKP-20-731", 8, REFUEL_ITEM_STATUS.DONE);
        RefuelItemData defuel = batch("y", "SKP-20-731", 7, REFUEL_ITEM_STATUS.DONE);
        defuel.setRefuelItemType(RefuelItemData.REFUEL_ITEM_TYPE.EXTRACT);

        assertEquals(FlightHeaderFields.Skip.DIFFERENT_FLIGHT,
                FlightHeaderFields.skipReason(own, otherFlight));
        assertEquals(FlightHeaderFields.Skip.DIFFERENT_FLIGHT,
                FlightHeaderFields.skipReason(own, defuel));
        assertEquals(FlightHeaderFields.Skip.SAME_ITEM, FlightHeaderFields.skipReason(own, own));
    }

    /** Thiếu FlightId thì phải khớp FlightUniqueId; không đủ căn cứ thì KHÔNG áp. */
    @Test
    public void khongChungMinhDuocCungChuyenThiKhongAp() {
        RefuelItemData a = batch("a", "SKP-20-734", 0, REFUEL_ITEM_STATUS.DONE);
        RefuelItemData b = batch("b", "SKP-20-731", 0, REFUEL_ITEM_STATUS.DONE);
        a.setFlightUniqueId("f-1");
        b.setFlightUniqueId("F-1");
        assertTrue(FlightHeaderFields.sameFlight(a, b));

        b.setFlightUniqueId(null);
        assertFalse(FlightHeaderFields.sameFlight(a, b));
    }

    @Test
    public void nhomTruongKhongChuaSoLieuDongHoGioNhietDoTiTrong() {
        Set<String> forbidden = new HashSet<>(Arrays.asList("RealAmount", "Gallon", "Volume",
                "Weight", "StartNumber", "EndNumber", "StartTime", "EndTime", "Status",
                "ManualTemperature", "Temperature", "Density", "TruckNo", "TruckId"));
        for (String key : FlightHeaderFields.KEYS)
            assertFalse("nhóm trường chuyến bay không được chứa " + key, forbidden.contains(key));
    }

    // ---- Canh mã nguồn màn xem trước ----

    @Test
    public void manXemTruocApNhomTruongChuyenBayChoCacXeConLai() throws IOException {
        String src = source("src/main/java/com/megatech/fms/RefuelPreviewActivity.java");

        assertTrue("hộp thoại sửa chữ phải áp số hiệu/loại tàu/bãi đỗ/chặng sang xe khác",
                src.contains("propagateFlightHeader(flightHeaderLabel(headerKey), refuelData,"));
        for (String id : new String[]{"refuel_preview_aircraftCode",
                "refuel_preview_aircraftType", "refuel_preview_parking",
                "refuel_preview_routeName"}) {
            assertTrue("flightHeaderKey phải nhận " + id,
                    src.contains("viewId == R.id." + id + ") return"));
        }
        assertTrue("đổi hãng bay phải áp sang xe khác",
                src.contains("propagateFlightHeader(\"hãng bay\""));
        assertTrue("đổi loại chuyến phải áp sang xe khác",
                src.contains("propagateFlightHeader(\"loại chuyến\""));
        assertTrue("ghi mẻ xe khác phải qua cửa server-first patchRefuelFlightHeader",
                src.contains("DataHelper.patchRefuelFlightHeader("));
    }

    private static String source(String relative) throws IOException {
        File file = new File(relative);
        if (!file.exists()) file = new File("app/" + relative);
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }
}
