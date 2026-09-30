package com.megatech.fms.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import com.megatech.fms.FMSApplication;
import com.megatech.fms.model.ReceiptModel;
import com.megatech.fms.model.TruckModel;
import com.megatech.fms.model.UserModel;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Collections;

/**
 * Phiếu của xe khác tải từ server phải dựng được ZPL y như phiếu trong máy.
 *
 * <p>Server trả JSON kiểu .NET (PascalCase) và có thể thiếu trường chữ. ZPL ghép thẳng chuỗi
 * nên trường thiếu sẽ in ra chữ "null"; tên khách thiếu thì dựng ZPL văng NPE.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = FMSApplication.class)
public class ReceiptReprintZplTest {

    /**
     * Đúng hình dạng {@code GET api/receipts/{id}} trả về (đo 2026-09-16, phiếu Id 1813107):
     * đủ số phiếu, ngày, giờ, khách, chuyến, tàu bay, tổng lượng và từng mẻ — nhưng
     * {@code QualityNo} và {@code IsFHS} vẫn null vì phép chiếu phía server chưa gán.
     */
    private static final String SERVER_JSON = "{"
            + "\"Id\":1813107,\"Number\":\"36050VCT\",\"Date\":\"2026-09-15T00:00:00\","
            + "\"StartTime\":\"2026-09-15T13:10:00\",\"EndTime\":\"2026-09-15T13:31:30\","
            + "\"CustomerName\":\"HANG HANG KHONG ABC\",\"FlightCode\":\"VN1234\","
            + "\"AircraftCode\":\"VN-A321\",\"AircraftType\":\"A321\",\"RouteName\":\"HAN-SGN\","
            + "\"QualityNo\":null,\"IsFHS\":null,\"PCode\":null,"
            + "\"SignaturePath\":null,\"SellerPath\":null,\"Signature\":null,\"SellerSignature\":null,"
            + "\"Gallon\":1896.0,\"Volume\":7177.0,\"Weight\":5612.0,\"IsReturn\":false,"
            + "\"Items\":[{\"TruckId\":2,\"TruckNo\":\"HAN3-20-7002\",\"StartNumber\":7550855.0,"
            + "\"EndNumber\":7552751.0,\"Temperature\":32.0,\"Density\":0.782,"
            + "\"Gallon\":1896.0,\"Volume\":7177.0,\"Weight\":5612.0,\"QualityNo\":null}]"
            + "}";

    /** Cùng phiếu đó nhưng server đã gán hai trường còn thiếu. */
    private static final String SERVER_JSON_DU_TRUONG =
            SERVER_JSON.replace("\"QualityNo\":null,\"IsFHS\":null", "\"QualityNo\":\"QC-2026-09\",\"IsFHS\":true");

    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        TruckModel setting = new TruckModel();
        setting.setTruckNo("HAN3-20-7002");
        setting.setTruckId(7002);
        ((FMSApplication) context).saveSetting(setting, false);
        SharedPreferences prefs = context.getSharedPreferences("FMS", Context.MODE_PRIVATE);
        prefs.edit().putInt("USER_ID", 5).putString("TOKEN", "t")
                .putString("INVOICE_NAME", "Skypec").commit();
    }

    private static ReceiptModel fromServer() {
        ReceiptModel model = new ReceiptAPI().gson.fromJson(SERVER_JSON, ReceiptModel.class);
        assertNotNull(model);
        ReceiptReprint.normalizeForPrint(model);
        return model;
    }

    @Test
    public void phieuTuServerDungDuocZplVoiDungSoPhieuVaTungMe() {
        String zpl = fromServer().createThermalText();

        assertTrue(zpl.contains("Receipt No. : 36050VCT"));
        assertTrue(zpl.contains("HAN3-20-7002"));
        assertTrue("số đồng hồ đầu mẻ phải in đúng", zpl.contains("^FD7550855^FS"));
        assertTrue("số đồng hồ cuối mẻ phải in đúng", zpl.contains("^FD7552751^FS"));
        assertTrue(zpl.contains("^FD1896^FS"));
        assertFalse("trường server để trống không được in ra chữ null", zpl.contains("^FDnull^FS"));
    }

    /**
     * Hiện trạng còn thiếu, ghi lại để không ai tưởng là đã xong: server chưa gán
     * {@code QualityNo} và {@code IsFHS} nên phiếu in lại của XE KHÁC bỏ trống dòng Cert No.
     * và luôn ghi "Refueler". Server gán hai trường đó thì test dưới đây phải đổi theo.
     */
    @Test
    public void serverChuaTraCertNoVaFhsThiPhieuInLaiThieuHaiDongDo() {
        String zpl = fromServer().createThermalText();

        assertTrue("nhãn Cert No. vẫn in, chỉ trống giá trị", zpl.contains("Cert No."));
        assertFalse("không có số chứng chỉ thì không được bịa", zpl.contains("QC-"));
        assertTrue("IsFHS null bị hiểu thành Refueler", zpl.contains("^FDRefueler^FS"));
    }

    /** Khi server gán đủ hai trường, phiếu in lại có Cert No. và đúng cách nạp. */
    @Test
    public void serverTraDuTruongThiPhieuInLaiCoCertNoVaFhs() {
        ReceiptModel model = new ReceiptAPI().gson.fromJson(SERVER_JSON_DU_TRUONG, ReceiptModel.class);
        ReceiptReprint.normalizeForPrint(model);

        String zpl = model.createThermalText();

        assertTrue(zpl.contains("^FDQC-2026-09^FS"));
        assertTrue(zpl.contains("^FDFHS^FS"));
    }

    /**
     * Không có ảnh chữ ký thì ZPL KHÔNG được gọi ảnh trong máy in — ảnh còn trong bộ nhớ E: là
     * chữ ký của lần in trước, tức của một khách khác.
     */
    @Test
    public void khongCoChuKyThiKhongGoiAnhConLaiTrongMayIn() {
        ReceiptModel model = fromServer();
        model.setSignaturePath(null);
        model.setSellerSignaturePath(null);

        String zpl = model.createThermalText();

        assertFalse(zpl.contains("E:BUYER.GRF"));
        assertFalse(zpl.contains("E:SELLER.GRF"));
    }

    @Test
    public void coChuKyTaiVeThiZplGoiAnhChuKy() {
        ReceiptModel model = fromServer();
        model.setSignaturePath("/cache/reprint_signatures/36050VCT_BUYER.jpg");
        model.setSellerSignaturePath("/cache/reprint_signatures/36050VCT_SELLER.jpg");

        String zpl = model.createThermalText();

        assertTrue(zpl.contains("^XGE:BUYER.GRF,1,1^FS"));
        assertTrue(zpl.contains("^XGE:SELLER.GRF,1,1^FS"));
    }

    /** Phiếu đi qua Intent dưới dạng JSON: đường dẫn chữ ký tải về phải còn nguyên. */
    @Test
    public void quaIntentVanGiuDuongDanChuKyTaiVe() {
        ReceiptModel model = fromServer();
        model.setSignaturePath("/cache/reprint_signatures/36050VCT_BUYER.jpg");

        ReceiptModel back = ReceiptModel.fromJson(model.toJson());

        assertEquals("36050VCT", back.getNumber());
        assertEquals("/cache/reprint_signatures/36050VCT_BUYER.jpg", back.getSignaturePath());
    }

    /**
     * In lại ở menu Hoá đơn là in hộ: ô người bán phải ghi người TẠO phiếu.
     *
     * <p>Chủ dự án chốt ngày 2026-09-28. Server không trả người tạo phiếu, nên phiếu tải từ
     * server phải để trống danh tính — không được lấy người đang đăng nhập (USER_ID 5) điền vào.
     * Tên công ty ở đầu phiếu vẫn giữ.
     */
    @Test
    public void phieuTuServerKhongLayNguoiDangDangNhapLamNguoiBan() {
        ReceiptModel back = ReceiptModel.fromJson(fromServer().toJson());

        assertTrue("phiếu server không được mang người đang đăng nhập làm người tạo",
                back.getCreator() == null || back.getCreator().getUserId() <= 0);
        assertTrue("đầu phiếu vẫn phải có tên công ty",
                back.createThermalText().contains("SKYPEC"));
    }

    /**
     * Phiếu trong máy mang người tạo (JSON "User"): người khác đăng nhập in hộ, qua Intent,
     * vẫn phải ra đúng người tạo.
     */
    @Test
    public void phieuTrongMayGiuDungNguoiTaoKhiNguoiKhacInHo() {
        String local = SERVER_JSON.replace("{\"Id\":1813107,",
                "{\"User\":{\"UserId\":77,\"UserName\":\"201401001\",\"InvoiceName\":\"Skypec\"},"
                        + "\"Id\":1813107,");

        ReceiptModel back = ReceiptModel.fromJson(ReceiptModel.fromJson(local).toJson());

        assertEquals("người tạo phiếu phải giữ nguyên, không bị thay bằng người in hộ",
                77, back.getCreator().getUserId());
        assertEquals("201401001", back.getCreator().getUserName());

        back.resolveSellerIdentity(Collections.singletonList(user(77, "Nguyễn Bá Ngọc")));
        String zpl = back.createThermalText();
        assertTrue(zpl.contains("^FDNguyễn Bá Ngọc^FS"));
        assertTrue(zpl.contains("^FD(201401001)^FS"));
    }

    /**
     * Server trả người tạo (phản hồi server 29-09-2026, mục 8): phiếu tải về, người khác in
     * hộ qua Intent, vẫn in đúng họ tên + mã NV người tạo.
     */
    @Test
    public void serverTraNguoiTaoThiInDungNguoiTaoKhiInHo() {
        String json = SERVER_JSON.replace("{\"Id\":1813107,", "{\"Id\":1813107,"
                + "\"CreatorUserId\":77,\"CreatorUserName\":\"201401001\","
                + "\"CreatorFullName\":\"Nguyễn Bá Ngọc\",");
        ReceiptModel model = new ReceiptAPI().gson.fromJson(json, ReceiptModel.class);
        ReceiptReprint.normalizeForPrint(model);
        ReceiptModel back = ReceiptModel.fromJson(model.toJson());

        back.resolveSellerIdentity(Collections.singletonList(user(5, "Người Đang Đăng Nhập")));
        String zpl = back.createThermalText();

        assertTrue("phải in họ tên người tạo", zpl.contains("^FDNguyễn Bá Ngọc^FS"));
        assertTrue("phải in mã NV người tạo", zpl.contains("^FD(201401001)^FS"));
        assertFalse("không được in người đang đăng nhập", zpl.contains("Người Đang Đăng Nhập"));
    }

    /** Server trả Id + mã NV nhưng thiếu họ tên: tra danh sách người dùng trong máy. */
    @Test
    public void serverThieuHoTenThiTraDanhSachTrongMay() {
        String json = SERVER_JSON.replace("{\"Id\":1813107,",
                "{\"Id\":1813107,\"CreatorUserId\":77,\"CreatorUserName\":\"201401001\",");
        ReceiptModel model = new ReceiptAPI().gson.fromJson(json, ReceiptModel.class);
        ReceiptReprint.normalizeForPrint(model);

        model.resolveSellerIdentity(Collections.singletonList(user(77, "Nguyễn Bá Ngọc")));

        assertTrue(model.createThermalText().contains("^FDNguyễn Bá Ngọc^FS"));
    }

    /** Phiếu cũ: server không có ba trường Creator* — để trống, không lấy người in hộ. */
    @Test
    public void phieuCuServerKhongCoNguoiTaoThiDeTrong() {
        ReceiptModel model = fromServer();

        model.resolveSellerIdentity(Collections.singletonList(user(5, "Người Đang Đăng Nhập")));

        assertFalse(model.createThermalText().contains("Người Đang Đăng Nhập"));
    }

    /**
     * Người ký bán được chọn (không phải tài khoản đăng nhập) phải đi theo phiếu qua JSON và in
     * dưới chữ ký; đầu phiếu vẫn là tên công ty của tài khoản đăng nhập.
     */
    @Test
    public void nguoiKyDuocChonInDuoiChuKyVaGiuQuaJson() {
        ReceiptModel model = fromServer();
        model.setSellerAccount(435, "");
        ReceiptModel back = ReceiptModel.fromJson(model.toJson());

        UserModel lam = user(435, "Lê Xuân Lâm");
        lam.setUserName("200601012");
        back.resolveSellerIdentity(java.util.Arrays.asList(user(5, "Người Đang Đăng Nhập"), lam));
        String zpl = back.createThermalText();

        assertEquals(435, back.getCreator().getUserId());
        assertTrue(zpl.contains("^FDLê Xuân Lâm^FS"));
        assertTrue("mã NV lấy từ danh sách người dùng", zpl.contains("^FD(200601012)^FS"));
        assertFalse(zpl.contains("Người Đang Đăng Nhập"));
        assertTrue("đầu phiếu vẫn phải có tên công ty", zpl.contains("SKYPEC"));
    }

    private static UserModel user(int id, String name) {
        UserModel u = new UserModel();
        u.setId(id);
        u.setName(name);
        return u;
    }
}
