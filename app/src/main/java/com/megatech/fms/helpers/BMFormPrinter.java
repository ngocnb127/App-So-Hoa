package com.megatech.fms.helpers;

import com.megatech.fms.helpers.ZplLayoutBuilder.Align;
import com.megatech.fms.model.BM2506Model;
import com.megatech.fms.model.BM2509Model;
import com.megatech.fms.model.ReceiptModel;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Dựng bản in nhiệt (ZPL, máy Zebra) cho BM 25.06/NLHK (biên bản lấy và giao nhận mẫu) và
 * BM 25.09/NLHK (kiểm tra đối chứng nhiên liệu JET A-1 trên xe tra nạp).
 *
 * <p>Cùng khuôn với {@link BM7501Printer}: tiêu đề mục kẻ ngang, khai báo hai cột
 * nhãn | giá trị, ba cỡ chữ. Ô ký để trống cho ký tay — hai biểu mẫu này chưa có bước ký
 * trong app. In lại bao nhiêu lần cũng được, không đánh số bản sao.
 *
 * <p>Lớp thuần Java (không phụ thuộc Android) để chạy golden test trên JVM.
 */
public final class BMFormPrinter {

    private BMFormPrinter() {
    }

    private static final int SIGNATURE_BLOCK_HEIGHT = 190;

    private static final int F_TITLE = 36;
    private static final int F_SECTION = 30;
    private static final int F_BODY = 28;
    private static final int F_COMPANY = 25;
    private static final int F_META = 22;

    private static final int OPTION_INDENT = 16;

    private static final String DATE_TIME = "dd-MM-yyyy HH:mm";
    private static final Locale VN = new Locale("vi", "VN");

    public static class Options {
        private String companyName = "CÔNG TY TNHH MTV NHIÊN LIỆU HÀNG KHÔNG VIỆT NAM (SKYPEC)";
        private String truckNo = "";
        private boolean zq520;

        public Options companyName(String v) { this.companyName = v; return this; }
        public Options truckNo(String v) { this.truckNo = v; return this; }
        public Options zq520(boolean v) { this.zq520 = v; return this; }

        public String getCompanyName() { return companyName; }
        public String getTruckNo() { return truckNo; }
        public boolean isZq520() { return zq520; }
    }

    // ============================================================== BM 25.06

    public static String createZpl(BM2506Model m, Options opt) {
        if (m == null) throw new IllegalArgumentException("model không được null");
        if (opt == null) opt = new Options();
        ZplLayoutBuilder b = start(opt);

        header(b, opt, "BIÊN BẢN LẤY VÀ GIAO NHẬN MẪU");
        section(b, "THÔNG TIN MẪU");
        row(b, "1. Mẫu số", m.getSampleNo());
        row(b, "2. Thời gian lấy mẫu", formatDate(m.getDate()));
        row(b, "3. Người lấy mẫu", m.getTakenBy());
        row(b, "4. Địa điểm lấy mẫu", m.getPlace());
        row(b, "5. Vị trí (ngăn xe)", m.getLocation());
        row(b, "6. Loại mẫu", m.getSampleType());
        row(b, "7. Chủng loại nhiên liệu", m.getGrade());
        row(b, "8. Số chuyến bay phục vụ", firstNotBlank(m.getFlightNo(), m.getFlightCode()));
        row(b, "9. Số niêm phong mẫu lưu", m.getRetentionSealNo());
        row(b, "10. Số niêm phong mẫu giao KH", m.getDeliveringSealNo());

        b.addSpace(10);
        b.addDivider();
        signature(b, "NGƯỜI GIAO MẪU (Ký, ghi rõ họ tên)", m.getDelivererName());
        b.addSpace(16);
        signature(b, "NGƯỜI NHẬN MẪU (Ký, ghi rõ họ tên)", m.getRecipientName());
        footer(b, "BM 25.06/NLHK");
        return finish(b);
    }

    // ============================================================== BM 25.09

    public static String createZpl(BM2509Model m, Options opt) {
        if (m == null) throw new IllegalArgumentException("model không được null");
        if (opt == null) opt = new Options();
        ZplLayoutBuilder b = start(opt);

        header(b, opt, "PHIẾU KIỂM TRA ĐỐI CHỨNG NHIÊN LIỆU JET A-1 TRÊN XE TRA NẠP");
        row(b, "Xe tra nạp", firstNotBlank(m.getTruckCode(), opt.getTruckNo()));
        row(b, "Thời gian kiểm tra", formatDate(m.getTime()));
        row(b, "Chuyến bay", firstNotBlank(m.getFlightNo(), m.getFlightCode()));
        row(b, "Tàu bay", m.getAcReg());

        heading(b, "Kiểm tra ngoại quan:");
        boolean clearBright = !Boolean.FALSE.equals(m.getAppearanceCheck());
        option(b, clearBright, "Trong và sáng (C&B)");
        option(b, !clearBright, "Khác: " + (clearBright ? "" : nz(m.getAppearanceOther(), "")));

        section(b, "CHUYẾN TRA NẠP TRƯỚC");
        row(b, "[1] Số chứng từ", m.getDocumentNo());
        row(b, "[2] KLR ở 15°C", num(m.getLastDensity15()));
        row(b, "[3] Lượng NL còn lại trên xe", num(m.getRemainQuantity()));

        section(b, "BỂ CẤP HÀNG GẦN NHẤT");
        row(b, "[4] Số CNXH", m.getReleaseCertNo());
        row(b, "[5] KLR ở 15°C", num(m.getTankDensity15()));
        row(b, "[6] Lượng NL cấp lên xe", num(m.getLoadQuantity()));
        row(b, "[7] KLR trung bình", num(m.getAverageDensity()));

        section(b, "ĐO TẠI SÂN ĐỖ CHO LẦN TRA NẠP NÀY");
        row(b, "[8] Nhiệt độ quan sát (°C)", num(m.getObsTemperature()));
        row(b, "[9] KLR quan sát", num(m.getObsDensity()));
        row(b, "[10] KLR ở 15°C", num(m.getDensity15()));
        row(b, "[11] Chênh lệch KLR", num(m.getDensityDiff()));

        if (notBlank(m.getNote())) {
            b.addSpace(6);
            heading(b, "Ghi chú:");
            b.addWrappedText(m.getNote(), Align.LEFT);
        }

        b.addSpace(10);
        b.addDivider();
        signature(b, "NGƯỜI KIỂM TRA (Ký, ghi rõ họ tên)", null);
        footer(b, "BM 25.09/NLHK");
        return finish(b);
    }

    // ============================================================== khối in

    private static ZplLayoutBuilder start(Options opt) {
        ZplLayoutBuilder b = new ZplLayoutBuilder(ZplLayoutBuilder.DEFAULT_PRINT_WIDTH, opt.isZq520());
        b.addSpace(80);
        return b;
    }

    /** Cùng bộ lệnh chất lượng in với phiếu hoàn trả và BM 75.01. */
    private static String finish(ZplLayoutBuilder b) {
        return b.build().replaceFirst("\\^XA", "^XA" + ReceiptModel.printQualityHeader());
    }

    private static void header(ZplLayoutBuilder b, Options opt, String title) {
        b.setFont(F_COMPANY);
        b.addWrappedText(opt.getCompanyName().toUpperCase(VN), Align.CENTER);
        b.addSpace(14);
        b.setFont(F_TITLE);
        b.setBold(true);
        b.addWrappedText(title, Align.CENTER);
        b.setBold(false);
        b.addSpace(10);
        b.addDivider();
    }

    private static void section(ZplLayoutBuilder b, String title) {
        b.addSpace(10);
        b.addDivider();
        b.setFont(F_SECTION);
        b.setBold(true);
        b.addWrappedText(title, Align.CENTER);
        b.setBold(false);
        b.addSpace(4);
        b.addDivider();
        b.addSpace(6);
    }

    private static void row(ZplLayoutBuilder b, String label, String value) {
        b.setFont(F_BODY);
        b.addLabelValue(label, value);
        b.addSpace(4);
    }

    private static void heading(ZplLayoutBuilder b, String text) {
        b.setFont(F_BODY);
        b.addWrappedText(text, Align.LEFT);
    }

    private static void option(ZplLayoutBuilder b, boolean checked, String label) {
        b.setFont(F_BODY);
        b.addCheckOption(checked, label, OPTION_INDENT);
    }

    /** Chừa chỗ ký tay; họ tên đã khai trong app thì in sẵn dưới chỗ ký. */
    private static void signature(ZplLayoutBuilder b, String title, String name) {
        b.setFont(F_BODY);
        b.addWrappedText(title, Align.CENTER);
        b.addSpace(SIGNATURE_BLOCK_HEIGHT);
        if (notBlank(name)) b.addWrappedText(name, Align.CENTER);
    }

    private static void footer(ZplLayoutBuilder b, String formCode) {
        b.addSpace(10);
        b.addDivider();
        b.setFont(F_META);
        b.addLine(formCode, Align.RIGHT);
    }

    // ============================================================== tiện ích

    /**
     * Số in đúng như người dùng nhập (bỏ số 0 thừa server trả về, ví dụ 795.2000), dấu phẩy
     * thập phân theo cách viết Việt Nam. Không ép số chữ số lẻ: KLR có 4 chữ số lẻ, lượng
     * nhiên liệu thường là số nguyên.
     */
    static String num(Double value) {
        return value == null ? "" : BM2509Model.num(value).replace('.', ',');
    }

    static String formatDate(Date d) {
        return d == null ? "" : new SimpleDateFormat(DATE_TIME, Locale.US).format(d);
    }

    private static String firstNotBlank(String a, String b) {
        return notBlank(a) ? a : b;
    }

    private static String nz(String s, String fallback) {
        return notBlank(s) ? s : fallback;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.trim().isEmpty();
    }
}
