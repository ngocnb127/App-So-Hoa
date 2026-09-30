package com.megatech.fms.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Khối chữ ký SKYPEC trên phiếu in nhiệt: ảnh chữ ký, dưới là họ tên rồi mã nhân viên của
 * người đăng nhập, tất cả căn giữa.
 */
public class ReceiptSellerSignatureTest {

    @Test
    public void hoTenVaMaNvInCanGiuaDuoiAnhChuKy() {
        StringBuilder b = new StringBuilder();
        int bottom = ReceiptModel.appendSellerSignature(b, 1000, true,
                "Nguyễn Bá Ngọc", "201401001");
        String zpl = b.toString();

        assertTrue(zpl.contains("^FO0,1000^FB600,1,0,C,0^FDSeller^FS"));
        assertTrue(zpl.contains("^FO150,1020^XGE:SELLER.GRF,1,1^FS"));
        // Ảnh cao 200 dot bắt đầu ở 1020 ⇒ họ tên ở 1220, mã NV dòng kế.
        assertTrue(zpl.contains("^FO0,1220^FB600,1,0,C,0^FDNguyễn Bá Ngọc^FS"));
        assertTrue(zpl.contains("^FO0,1250^FB600,1,0,C,0^FD(201401001)^FS"));
        assertTrue(zpl.indexOf("Nguyễn Bá Ngọc") < zpl.indexOf("201401001"));
        assertEquals(1280, bottom);
    }

    /** Chưa ký vẫn in họ tên ở đáy vùng ký, chỗ ký tay còn nguyên. */
    @Test
    public void chuaKyVanInHoTen() {
        StringBuilder b = new StringBuilder();
        int bottom = ReceiptModel.appendSellerSignature(b, 1000, false,
                "Nguyễn Bá Ngọc", "201401001");
        String zpl = b.toString();

        assertFalse(zpl.contains("SELLER.GRF"));
        assertTrue(zpl.contains("^FO0,1200^FB600,1,0,C,0^FDNguyễn Bá Ngọc^FS"));
        assertEquals(1260, bottom);
    }

    /** Không tra được họ tên thì chỉ in mã NV, không để dòng trống. */
    @Test
    public void dongTrongThiBoQua() {
        StringBuilder b = new StringBuilder();
        int bottom = ReceiptModel.appendSellerSignature(b, 1000, true, "  ", "201401001");
        String zpl = b.toString();

        assertTrue(zpl.contains("^FO0,1220^FB600,1,0,C,0^FD(201401001)^FS"));
        assertEquals(1250, bottom);

        StringBuilder none = new StringBuilder();
        assertEquals(1220, ReceiptModel.appendSellerSignature(none, 1000, true, null, null));
    }
}
