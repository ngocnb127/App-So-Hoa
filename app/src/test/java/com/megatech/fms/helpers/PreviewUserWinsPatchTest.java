package com.megatech.fms.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.megatech.fms.data.entity.RefuelItem;
import com.megatech.fms.model.REFUEL_ITEM_STATUS;
import com.megatech.fms.model.RefuelItemData;

import org.junit.Test;

import java.util.List;

/**
 * Chủ dự án chốt ngày 2026-10-29: sửa trên màn xem trước là sửa CHỦ ĐỘNG, phải áp dụng luôn,
 * không chặn. Chuyến test một mình vẫn bị chặn vì chính máy (in phiếu, đồng bộ nền) vừa dịch
 * baseline. Chỉ còn chặn theo NT2: bản chưa Done không sửa số chốt của bản đã Done.
 */
public class PreviewUserWinsPatchTest {

    private static RefuelItemData row(REFUEL_ITEM_STATUS status) {
        RefuelItemData data = new RefuelItemData();
        data.setRefuelItemType(RefuelItemData.REFUEL_ITEM_TYPE.REFUEL);
        data.setStatus(status);
        data.setRealAmount(1000);
        data.setStartNumber(5000);
        data.setEndNumber(6000);
        data.setPrice(20000);
        data.setRouteName("HAN-SGN");
        return data;
    }

    private static String json(RefuelItemData data) {
        return RefuelItem.fromRefuelItemData(data).getJsonData();
    }

    @Test
    public void haiPhiaCungSuaThiGiaTriNguoiDungThang() {
        String base = json(row(REFUEL_ITEM_STATUS.DONE));

        RefuelItemData latest = RefuelItemData.fromJson(base);
        latest.setPrice(21000);
        latest.setRouteName("HAN-DAD");

        RefuelItemData ours = RefuelItemData.fromJson(base);
        ours.setPrice(25000);
        ours.setRouteName("HAN-ICN");

        RefuelFieldPatch.Result result = RefuelFieldPatch.apply(
                RefuelFieldPatch.Scope.PREVIEW, base, ours, json(latest), 1, 2);

        assertTrue("sửa chủ động trên màn xem trước không được bị chặn: " + result.describe(),
                result.isApplied());
        assertEquals(25000d, result.getMerged().getPrice(), 0d);
        assertEquals("HAN-ICN", result.getMerged().getRouteName());
    }

    @Test
    public void truongNguoiDungKhongSuaThiGiuGiaTriMoiNhat() {
        String base = json(row(REFUEL_ITEM_STATUS.DONE));

        RefuelItemData latest = RefuelItemData.fromJson(base);
        latest.setRouteName("HAN-DAD");

        RefuelItemData ours = RefuelItemData.fromJson(base);
        ours.setPrice(25000);

        RefuelFieldPatch.Result result = RefuelFieldPatch.apply(
                RefuelFieldPatch.Scope.PREVIEW, base, ours, json(latest), 1, 2);

        assertTrue(result.isApplied());
        assertEquals("trường người dùng không đụng tới không được bị kéo lùi về nền",
                "HAN-DAD", result.getMerged().getRouteName());
    }

    @Test
    public void oKiemTraThietBiDuocGhiLuon() {
        String base = json(row(REFUEL_ITEM_STATUS.DONE));
        RefuelItemData ours = RefuelItemData.fromJson(base);
        ours.setBM2508BondingCable(true);
        ours.setBM2508Ladder(true);

        RefuelFieldPatch.Result result = RefuelFieldPatch.apply(
                RefuelFieldPatch.Scope.PREVIEW, base, ours, base, 1, 2);

        assertTrue(result.isApplied());
        assertTrue(result.getMerged().getBM2508BondingCable());
        assertTrue(result.getMerged().getBM2508Ladder());
    }

    @Test
    public void banChuaDoneKhongSuaDuocSoChotCuaBanDaDone() {
        String base = json(row(REFUEL_ITEM_STATUS.PROCESSING));
        String latest = json(row(REFUEL_ITEM_STATUS.DONE));

        RefuelItemData ours = RefuelItemData.fromJson(base);
        ours.setRealAmount(1200);

        RefuelFieldPatch.Result result = RefuelFieldPatch.apply(
                RefuelFieldPatch.Scope.PREVIEW, base, ours, latest, 1, 2);

        assertFalse("NT2: bản chưa Done không được đè số chốt của bản đã Done",
                result.isApplied());
        assertTrue(result.isBlockedByFinalizedRow());
    }

    /** Mẻ vừa được chốt lại bằng số khác: sửa tỉ trọng vẫn phải ăn, chỉ sửa sản lượng bị chặn. */
    @Test
    public void meVuaChotLaiVanSuaDuocTruongKhongPhaiSoChot() {
        String base = json(row(REFUEL_ITEM_STATUS.DONE));
        RefuelItemData daChot = row(REFUEL_ITEM_STATUS.DONE);
        daChot.setRealAmount(1416);

        RefuelItemData ours = RefuelItemData.fromJson(base);
        ours.setDensity(0.801);

        RefuelFieldPatch.Result result = RefuelFieldPatch.apply(
                RefuelFieldPatch.Scope.PREVIEW, base, ours, json(daChot), 4, 5);

        assertTrue(result.describe(), result.isApplied());
        assertEquals(0.801d, result.getMerged().getDensity(), 0d);
        assertEquals("số chốt mới của đồng hồ phải giữ nguyên",
                1416d, result.getMerged().getRealAmount(), 0d);
    }

    @Test
    public void khoaChiServerCoVaCoMayKhongBiKeLaKhacNen() {
        RefuelItemData base = row(REFUEL_ITEM_STATUS.DONE);
        JsonObject server = JsonParser.parseString(base.toJson()).getAsJsonObject();
        for (String key : new String[]{"FlightType", "Weight", "AirlineType", "AirportId",
                "TechLog", "BondingCable", "FuelingHose", "FuelingCap", "Ladder"})
            server.addProperty(key, 1);
        server.addProperty("IsLocalModified", false);

        RefuelItemData mine = RefuelItemData.fromJson(base.toJson());
        mine.setLocalModified(true);

        List<String> outside = RefuelFieldPatch.droppedKeysOutsideScope(
                RefuelFieldPatch.Scope.PREVIEW, server.toString(), mine);
        assertTrue("khoá server-only và cờ máy không phải thứ người dùng sửa: " + outside,
                outside.isEmpty());
    }
}
