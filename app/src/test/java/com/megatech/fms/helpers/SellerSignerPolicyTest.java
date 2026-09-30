package com.megatech.fms.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.megatech.fms.model.ReceiptItemModel;
import com.megatech.fms.model.UserInfo;
import com.megatech.fms.model.UserModel;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Cảnh báo người ký bán không khớp phân công.
 *
 * <p>Chủ dự án chốt ngày 2026-09-30 (phiếu 261A6B5): tài khoản đăng nhập không phải lái xe
 * hay thợ bơm của mẻ thì cảnh báo và cho chọn người ký trong ba người; không chặn.
 */
public class SellerSignerPolicyTest {

    private static final int XE = 170;
    private static final int THO = 486;   // tài khoản còn đăng nhập từ ca trước
    private static final int LAM = 435;   // thợ bơm
    private static final int HUNG = 456;  // lái xe

    private static ReceiptItemModel me(int truckId, int driver, int operator) {
        ReceiptItemModel item = new ReceiptItemModel();
        item.setTruckId(truckId);
        item.setDriverId(driver);
        item.setOperatorId(operator);
        return item;
    }

    private static UserModel user(int id, String name, String code) {
        UserModel u = new UserModel();
        u.setId(id);
        u.setName(name);
        u.setUserName(code);
        return u;
    }

    private static UserInfo login(int id, String userName) {
        return new UserInfo(id, userName, "t", 0, "SGN", 0);
    }

    @Test
    public void dangNhapLaLaiXeHoacThoBomThiKhongCanhBao() {
        List<ReceiptItemModel> items = Collections.singletonList(me(XE, HUNG, LAM));

        assertFalse(SellerSignerPolicy.needsConfirmation(LAM, items, XE));
        assertFalse(SellerSignerPolicy.needsConfirmation(HUNG, items, XE));
    }

    /** Đúng ca phiếu 261A6B5: tablet còn tài khoản Thọ, người làm là Hùng + Lâm. */
    @Test
    public void dangNhapKhongPhaiNguoiDuocPhanCongThiCanhBao() {
        assertTrue(SellerSignerPolicy.needsConfirmation(THO,
                Collections.singletonList(me(XE, HUNG, LAM)), XE));
    }

    /** Chưa phân công ai thì không có gì để so — không cảnh báo. */
    @Test
    public void chuaPhanCongThiKhongCanhBao() {
        assertFalse(SellerSignerPolicy.needsConfirmation(THO,
                Collections.singletonList(me(XE, 0, 0)), XE));
    }

    /** Phiếu gộp: người phân công ở mẻ của xe khác không tính. */
    @Test
    public void meCuaXeKhacKhongTinh() {
        List<ReceiptItemModel> items = Arrays.asList(me(XE, HUNG, LAM), me(999, THO, 1));

        assertTrue("Thọ chỉ được phân công ở xe khác, xe này vẫn phải cảnh báo",
                SellerSignerPolicy.needsConfirmation(THO, items, XE));
    }

    @Test
    public void danhSachChonGomDangNhapLaiXeThoBomKhongTrung() {
        List<ReceiptItemModel> items = Arrays.asList(me(XE, HUNG, LAM), me(XE, HUNG, LAM));
        List<UserModel> users = Arrays.asList(
                user(THO, "Lê Doãn Thọ", "199507003"),
                user(LAM, "Lê Xuân Lâm", "200601012"),
                user(HUNG, "Đinh Mạnh Hùng", null));

        List<SellerSignerPolicy.Candidate> list =
                SellerSignerPolicy.candidates(login(THO, "199507003"), items, XE, users);

        assertEquals(3, list.size());
        assertEquals(THO, list.get(0).userId);
        assertEquals(SellerSignerPolicy.Role.LOGIN, list.get(0).role);
        assertEquals("Lê Doãn Thọ", list.get(0).name);
        assertEquals(HUNG, list.get(1).userId);
        assertEquals(SellerSignerPolicy.Role.DRIVER, list.get(1).role);
        assertEquals("server chưa trả mã NV thì để rỗng, không đoán", "", list.get(1).code);
        assertEquals(LAM, list.get(2).userId);
        assertEquals(SellerSignerPolicy.Role.OPERATOR, list.get(2).role);
        assertEquals("200601012", list.get(2).code);
    }

    /** Không tìm thấy người trong danh sách trong máy thì vẫn cho chọn, hiện theo Id. */
    @Test
    public void thieuDanhSachNguoiDungVanChoChon() {
        List<SellerSignerPolicy.Candidate> list = SellerSignerPolicy.candidates(
                login(THO, "199507003"), Collections.singletonList(me(XE, HUNG, LAM)), XE, null);

        assertEquals(3, list.size());
        assertEquals("199507003", list.get(0).name);
        assertEquals("#" + LAM, list.get(2).name);
    }
}
