package com.megatech.fms.helpers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.megatech.fms.model.BM2506Model;
import com.megatech.fms.model.BM2509Model;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Golden test bản in nhiệt BM 25.06 và BM 25.09.
 *
 * <p>Bản in là tờ giấy hai bên ký tay nên test bám vào "in đủ": đủ mọi ô đã nhập trên màn
 * hình, đủ chỗ ký, đủ mã biểu mẫu. Không thay được việc in thử trên ZQ511/ZQ520 thật.
 */
public class BMFormPrinterTest {

    // ------------------------------------------------------------------ BM 25.06

    @Test
    public void bm2506_inDuMuoiMucVaHaiChoKy() {
        String text = textOf(BMFormPrinter.createZpl(full2506(), opts()));
        assertTrue(text.contains("BIÊN BẢN LẤY VÀ GIAO NHẬN MẪU"));
        for (String value : new String[]{"M-0925", "25-09-2026 08:30", "NGUYEN VAN A", "SÂN ĐỖ 12",
                "NGĂN 2", "Mẫu lưu", "JET A-1", "VN123", "NP-111", "NP-222"}) {
            assertTrue("Bản in BM 25.06 thiếu giá trị " + value, text.contains(value));
        }
        assertTrue(text.contains("NGƯỜI GIAO MẪU"));
        assertTrue(text.contains("NGƯỜI NHẬN MẪU"));
        assertTrue("Họ tên người giao phải in dưới chỗ ký", text.contains("TRAN VAN B"));
        assertTrue("Họ tên người nhận phải in dưới chỗ ký", text.contains("LE THI C"));
        assertTrue(text.contains("BM 25.06/NLHK"));
    }

    @Test
    public void bm2506_khongCoSoChuyenNhapTayThiInMaChuyenServerTraVe() {
        BM2506Model fromServer = BM2506Model.fromJson("{\"FlightCode\":\"VJ456\"}");
        assertTrue(textOf(BMFormPrinter.createZpl(fromServer, opts())).contains("VJ456"));
    }

    @Test
    public void bm2506_phieuTrongVanInDuocKhongRaChuNull() {
        String text = textOf(BMFormPrinter.createZpl(new BM2506Model(), opts()));
        assertFalse("Ô trống không được in thành chữ null", text.contains("null"));
        assertTrue("Ô trống phải in dấu chấm để ghi tay", text.contains("....."));
    }

    // ------------------------------------------------------------------ BM 25.09

    @Test
    public void bm2509_inDuMuoiMotCotVaSoTheoCachVietVietNam() {
        String text = textOf(BMFormPrinter.createZpl(full2509(), opts()));
        assertTrue(text.contains("PHIẾU KIỂM TRA ĐỐI CHỨNG NHIÊN LIỆU JET A-1"));
        assertTrue(text.contains("CHUYẾN TRA NẠP TRƯỚC"));
        assertTrue(text.contains("BỂ CẤP HÀNG GẦN NHẤT"));
        assertTrue(text.contains("ĐO TẠI SÂN ĐỖ"));
        for (String value : new String[]{"CT-01", "0,7985", "1200", "CN-77", "0,7995", "3800",
                "15,5", "0,7901", "0,799"}) {
            assertTrue("Bản in BM 25.09 thiếu giá trị " + value, text.contains(value));
        }
        assertTrue("[7] KLR trung bình phải in", text.contains("0,7993"));
        assertTrue("[11] chênh lệch phải in cả dấu âm", text.contains("-0,0003"));
        assertTrue(text.contains("NGƯỜI KIỂM TRA"));
        assertTrue(text.contains("BM 25.09/NLHK"));
    }

    @Test
    public void bm2509_xeChuaDongBoLayBienSoTuCaiDat() {
        String text = textOf(BMFormPrinter.createZpl(full2509(), opts().truckNo("29C-12345")));
        assertTrue("Phiếu chưa đồng bộ chưa có TruckCode, phải lấy biển số xe đang cài",
                text.contains("29C-12345"));
    }

    @Test
    public void bm2509_ngoaiQuanDanhDungMotO() {
        String cb = BMFormPrinter.createZpl(full2509(), opts());
        assertEquals("C&B: đúng một ô được đánh chéo (2 nét ^GD)", 2, count(cb, "^GD"));

        BM2509Model other = full2509();
        other.setAppearanceCheck(false);
        other.setAppearanceOther("CÓ CẶN");
        String zpl = BMFormPrinter.createZpl(other, opts());
        assertEquals(2, count(zpl, "^GD"));
        assertTrue(textOf(zpl).contains("Khác: CÓ CẶN"));
    }

    // ------------------------------------------------------------------ bố cục

    /**
     * Nhãn dài hơn cột nhãn phải xuống dòng thành nhiều trường. In một trường duy nhất thì
     * máy in ép phần dư đè lên dấu hai chấm và giá trị — lỗi "chữ bị đè" ngày 2026-09-23.
     */
    @Test
    public void nhanDaiXuongDongKhongDeLenGiaTri() {
        String zpl = BMFormPrinter.createZpl(full2509(), opts());
        List<String> fields = fieldsOf(zpl);
        assertFalse("Nhãn dài bị in trên một dòng", fields.contains("[3] Lượng NL còn lại trên xe"));
        for (String label : new String[]{"[3] ", "[8] ", "[11] "}) {
            String first = null;
            for (String f : fields) if (f.startsWith(label)) first = f;
            assertTrue("Không thấy nhãn " + label, first != null);
            assertTrue("Dòng đầu nhãn '" + first + "' tràn khỏi cột nhãn",
                    ZplLayoutBuilder.textWidth(first, 28) <= 238);
        }
    }

    @Test
    public void nhanDaiBm2506CungXuongDong() {
        List<String> fields = fieldsOf(BMFormPrinter.createZpl(full2506(), opts()));
        assertFalse(fields.contains("10. Số niêm phong mẫu giao KH"));
    }

    // ------------------------------------------------------------------ dữ liệu mẫu

    private static BM2506Model full2506() {
        BM2506Model m = new BM2506Model();
        m.setSampleNo("M-0925");
        m.setDate(at(2026, 9, 25, 8, 30));
        m.setTakenBy("NGUYEN VAN A");
        m.setPlace("SÂN ĐỖ 12");
        m.setLocation("NGĂN 2");
        m.setSampleType("Mẫu lưu");
        m.setFlightNo("VN123");
        m.setRetentionSealNo("NP-111");
        m.setDeliveringSealNo("NP-222");
        m.setDelivererName("TRAN VAN B");
        m.setRecipientName("LE THI C");
        return m;
    }

    private static BM2509Model full2509() {
        BM2509Model m = new BM2509Model();
        m.setTime(at(2026, 9, 25, 9, 0));
        m.setFlightNo("VN123");
        m.setAcReg("VN-A321");
        m.setDocumentNo("CT-01");
        m.setLastDensity15(0.7985);
        m.setRemainQuantity(1200d);
        m.setReleaseCertNo("CN-77");
        m.setTankDensity15(0.7995);
        m.setLoadQuantity(3800d);
        m.setObsTemperature(15.5);
        m.setObsDensity(0.7901);
        m.setDensity15(0.799);
        m.calculate();
        return m;
    }

    private static BMFormPrinter.Options opts() {
        return new BMFormPrinter.Options().zq520(false);
    }

    private static Date at(int y, int mo, int d, int h, int mi) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, mo - 1, d, h, mi);
        return c.getTime();
    }

    private static List<String> fieldsOf(String zpl) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("\\^FD(.*?)\\^FS", Pattern.DOTALL).matcher(zpl);
        while (m.find()) out.add(m.group(1));
        return out;
    }

    private static String textOf(String zpl) {
        return String.join(" ", fieldsOf(zpl)).replaceAll("\\s+", " ");
    }

    private static int count(String haystack, String needle) {
        int n = 0, i = 0;
        while ((i = haystack.indexOf(needle, i)) != -1) {
            n++;
            i += needle.length();
        }
        return n;
    }
}
