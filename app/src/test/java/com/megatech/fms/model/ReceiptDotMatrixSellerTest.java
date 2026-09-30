package com.megatech.fms.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Bản in kim (phiếu và phiếu hoàn trả): "Họ tên (mã NV)" người ký bán trên một dòng, cách
 * nhãn "(Signature and full name)" 4 dòng trống, căn giữa cột Seller.
 */
public class ReceiptDotMatrixSellerTest {

    private static final String LABEL =
            "  (Signature and full name)      (Signature and full name)     ";

    /** Tâm của nhãn "(Signature and full name)" bên cột Seller. */
    private static double sellerLabelCenter() {
        int start = LABEL.lastIndexOf("(Signature");
        return start + "(Signature and full name)".length() / 2.0;
    }

    private static double center(String line) {
        String trimmed = line.trim();
        return line.indexOf(trimmed) + trimmed.length() / 2.0;
    }

    @Test
    public void hoTenVaMaNvCungMotDongCachBonDongCanGiuaCotSeller() {
        StringBuilder b = new StringBuilder();
        ReceiptModel.appendDotMatrixSellerIdentity(b, "Nguyễn Bá Ngọc", "201401001");
        String[] lines = b.toString().split("\n", -1);

        assertEquals(6, lines.length); // 4 dòng trống + "họ tên (mã NV)" + phần sau "\n" cuối
        for (int i = 0; i < ReceiptModel.DOT_MATRIX_SIGN_LINES; i++) assertEquals("", lines[i]);
        assertEquals("Nguyễn Bá Ngọc (201401001)", lines[4].trim());
        assertEquals("", lines[5]);
        assertEquals(sellerLabelCenter(), center(lines[4]), 1.0);
    }

    @Test
    public void khongRoNguoiKyThiKhongInGi() {
        StringBuilder b = new StringBuilder();
        ReceiptModel.appendDotMatrixSellerIdentity(b, null, "  ");
        assertEquals("", b.toString());
    }

    @Test
    public void thieuHoTenThiChiInMaNv() {
        StringBuilder b = new StringBuilder();
        ReceiptModel.appendDotMatrixSellerIdentity(b, " ", "201401001");
        String[] lines = b.toString().split("\n", -1);
        assertEquals(6, lines.length);
        for (int i = 0; i < ReceiptModel.DOT_MATRIX_SIGN_LINES; i++) assertEquals("", lines[i]);
        assertEquals("(201401001)", lines[4].trim());
    }

    /** Họ tên dài hơn cột vẫn nằm trọn trong khổ 66 ký tự. */
    @Test
    public void hoTenDaiKhongTranKhoGiay() {
        String name = "Tôn Nữ Thị Hoàng Phương Thảo Nguyên Anh";
        StringBuilder b = new StringBuilder();
        ReceiptModel.appendDotMatrixSellerIdentity(b, name, null);
        String line = b.toString().split("\n", -1)[4];
        assertEquals(name, line.trim());
        assertTrue(line.length() <= 66);
    }
}
