package com.megatech.fms.helpers;

import com.megatech.fms.helpers.ZplLayoutBuilder.Align;
import com.megatech.fms.model.RefuelItemData;
import com.megatech.fms.model.ReceiptModel;
import com.megatech.fms.model.TruckFuelModel;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Bản in nhiệt (ZPL, khổ 600 điểm) từ dữ liệu phiếu 2502:
 * <ul>
 *   <li><b>BM 25.02/NLHK</b> – Phiếu nhập nhiên liệu JET A-1 cho xe tra nạp: bảng theo NGÀY của
 *   một xe. Khổ giấy không đủ 14 cột nên mỗi phiếu in thành một khối, đánh số cột [1]..[14]
 *   đúng như mẫu giấy để đối chiếu.</li>
 *   <li><b>BM78.08/CNMN</b> – Phiếu giao nhận nhiên liệu nội bộ của kho: một phiếu, hai chữ ký
 *   (Người giao hàng, Người nhận hàng). Chủ dự án bỏ ô Đội trưởng ngày 2026-12-08.</li>
 * </ul>
 *
 * <p>Số in theo kiểu của mẫu giấy (837,063,746 / 31.00 / 0.7977). Ô app chưa có dữ liệu thì in
 * trống để ghi tay. Lớp không gọi Android nên chạy được test trên JVM.
 */
public final class B2502Printer {

    private B2502Printer() {
    }

    public static final String FORM_2502 = "BM 25.02/NLHK";
    public static final String FORM_2502_REVISION = "Ban hành/sửa đổi: 14/00";
    public static final String FORM_7808 = "BM78.08/CNMN";
    public static final String PRODUCT = "JET A-1";

    /** Ảnh chữ ký nạp vào máy in trước khi in phiếu 78.08. */
    public static final String GRF_DELIVERER = "E:B78NG.GRF";
    public static final String GRF_RECEIVER = "E:B78NN.GRF";

    private static final int SIGNATURE_BLOCK_HEIGHT = 190;
    private static final int F_TITLE = 34;
    private static final int F_SUBTITLE = 26;
    private static final int F_SECTION = 30;
    private static final int F_BODY = 26;
    private static final int F_COMPANY = 25;
    private static final int F_META = 22;

    private static final Locale VN = new Locale("vi", "VN");

    public static class Options {
        private String companyName = "CÔNG TY TNHH MTV NHIÊN LIỆU HÀNG KHÔNG VIỆT NAM (SKYPEC)";
        private String branchName = "";
        private String airport = "";
        private String truckNo = "";
        private double truckCapacity;
        private boolean zq520;
        private String delivererSignaturePath;
        private String receiverSignaturePath;
        private String receiverName;
        private String receiverCode;
        private Map<Integer, String> operatorNames;

        public Options companyName(String v) { this.companyName = v; return this; }
        public Options branchName(String v) { this.branchName = v; return this; }
        public Options airport(String v) { this.airport = v; return this; }
        public Options truckNo(String v) { this.truckNo = v; return this; }
        public Options truckCapacity(double v) { this.truckCapacity = v; return this; }
        public Options zq520(boolean v) { this.zq520 = v; return this; }
        public Options delivererSignature(String path) { this.delivererSignaturePath = path; return this; }
        public Options receiverSignature(String path) { this.receiverSignaturePath = path; return this; }
        /** Họ tên người nhận (nhân viên tra nạp) in dưới chỗ ký phiếu 78.08. */
        public Options receiverName(String v) { this.receiverName = v; return this; }
        /** Mã nhân viên (tên đăng nhập) người nhận, in dưới họ tên ở chỗ ký. */
        public Options receiverCode(String v) { this.receiverCode = v; return this; }
        /** Tên nhân viên tra nạp theo OperatorId, khi phiếu tải từ server không kèm tên. */
        public Options operatorNames(Map<Integer, String> v) { this.operatorNames = v; return this; }

        public boolean isZq520() { return zq520; }
        public String getDelivererSignaturePath() { return delivererSignaturePath; }
        public String getReceiverSignaturePath() { return receiverSignaturePath; }
    }

    // ============================================================== BM 25.02

    /**
     * @param forms các phiếu của xe trong ngày {@code day}; in theo giờ bắt đầu nhập, STT 1..n.
     */
    public static String create2502(List<TruckFuelModel> forms, Date day, Options opt) {
        if (opt == null) opt = new Options();
        List<TruckFuelModel> rows = new ArrayList<>();
        if (forms != null)
            for (TruckFuelModel f : forms)
                if (f != null && !f.isDeleted()) rows.add(f);
        Collections.sort(rows, (a, b) -> Long.compare(time(a.getStartTime()), time(b.getStartTime())));

        ZplLayoutBuilder b = start(opt);
        company(b, opt);
        b.addSpace(10);
        b.setFont(F_TITLE);
        b.setBold(true);
        b.addWrappedText("PHIẾU NHẬP NHIÊN LIỆU JET A-1 CHO XE TRA NẠP", Align.CENTER);
        b.setBold(false);
        b.setFont(F_SUBTITLE);
        b.addWrappedText("JET A-1 LOADING FORM FOR REFUELLER", Align.CENTER);
        b.addWrappedText("Ngày " + format(day, "dd/MM/yyyy"), Align.CENTER);
        b.addSpace(8);
        b.addDivider();
        row(b, "Xe tra nạp/Refueller", opt.truckNo);
        row(b, "Sân bay/Airport", opt.airport);

        if (rows.isEmpty()) {
            b.addSpace(8);
            b.setFont(F_BODY);
            b.addWrappedText("(Không có phiếu nhập trong ngày)", Align.CENTER);
        }
        for (int i = 0; i < rows.size(); i++) {
            TruckFuelModel m = rows.get(i);
            section(b, "[1] STT " + (i + 1));
            row(b, "[2] Bắt đầu nhập", clock(m.getStartTime(), day));
            row(b, "[3] Kết thúc nhập", clock(m.getEndTime(), day));
            row(b, "[4] Bể xuất số", m.getTankNo());
            row(b, "[5] Số phiếu xuất", m.getTicketNo());
            double capacity = m.getTruckCapacity() > 0 ? m.getTruckCapacity() : opt.truckCapacity;
            row(b, "[6] Dung tích thực xe (USG)", capacity > 0 ? integer(capacity) : "");
            row(b, "[7] Đã xuất cho tàu bay (USG)", integer(m.getAccumulateRefuelAmount()));
            row(b, "[8] Số lượng nhập (USG)", integer(m.getAmount()));
            row(b, "[9] Bắt đầu lắng", clock(m.getTestStartTime(), day));
            row(b, "[10] Kết thúc lắng", clock(m.getTestEndTime(), day));
            row(b, "[11] Ngoại quan", m.getAppearanceCheck());
            row(b, "[12] Viên thử nước", waterCheck(m.isWaterCheck()));
            row(b, "[13] Nhân viên tra nạp", operatorName(m, opt));
            row(b, "[14] Nhân viên bảo quản", m.getMaintenanceStaff());
        }

        b.addSpace(10);
        b.addDivider();
        b.setFont(F_META);
        b.addWrappedText("Lưu ý: [STT...]: Xe nhập hàng sau khi giải phóng nhiên liệu hút \"đáp ứng theo quy định"
                + " của QT75/NLHK\" và đã được bơm tuần hoàn trước khi để lắng.", Align.LEFT);
        b.addWrappedText("Note: [STT...]: Loading fuel into the refueller after the refueller has unloaded the"
                + " defueled fuel which \"complies with the requirements of QT75/NLHK\" and has been"
                + " recirculated after loading and before settling.", Align.LEFT);
        b.addSpace(10);
        b.addDivider();
        b.setFont(F_BODY);
        b.setBold(true);
        b.addLine(FORM_2502, Align.LEFT);
        b.setBold(false);
        b.addLabelValue(FORM_2502_REVISION, "Trang: 1/1");
        return finish(b);
    }

    // ============================================================== BM 78.08

    public static String create7808(TruckFuelModel m, Options opt) {
        if (m == null) throw new IllegalArgumentException("model không được null");
        if (opt == null) opt = new Options();

        ZplLayoutBuilder b = start(opt);
        company(b, opt);
        b.addSpace(10);
        b.setFont(F_TITLE);
        b.setBold(true);
        b.addWrappedText("PHIẾU GIAO NHẬN NHIÊN LIỆU NỘI BỘ", Align.CENTER);
        b.setBold(false);
        b.setFont(F_SUBTITLE);
        if (notBlank(m.getShkWarehouseName()))
            b.addWrappedText("Đội kho " + m.getShkWarehouseName().trim(), Align.CENTER);
        b.addWrappedText("Số: " + nz(m.getTicketNo()), Align.CENTER);
        Date time = m.getEndTime() != null ? m.getEndTime() : m.getTime();
        b.addWrappedText(format(time, "HH:mm") + "   " + format(time, "dd/MM/yyyy"), Align.CENTER);
        b.addSpace(8);
        b.addDivider();

        row(b, "Bồn xuất", m.getTankNo());
        row(b, "Người xuất", delivererName(m));
        row(b, "Theo phiếu hoá nghiệm của bồn xuất số", m.getQcNo());
        row(b, "Xe nhận", firstNotBlank(m.getTruckNo(), opt.truckNo));
        row(b, "Người nhận", receiverName(m, opt));
        row(b, "Số niêm chì", m.getSealNo());

        section(b, "1. " + PRODUCT);
        row(b, "Số đồng hồ trước", integer(m.getShkClockStart()));
        row(b, "Số đồng hồ sau", integer(m.getShkClockEnd()));
        Long liters = actualLiters(m);
        row(b, "Số lượng lít thực tế", liters == null ? "" : integer(liters.doubleValue()));
        row(b, "Nhiệt độ thực tế", decimal(m.getActualTemperature(), 2));
        row(b, "Tỷ trọng thực tế", decimal(m.getActualDensity(), 4));
        row(b, "Tỷ trọng D15", "");
        row(b, "Ghi chú", "");

        b.addSpace(10);
        b.addDivider();
        signature(b, "NGƯỜI GIAO HÀNG (Ký, ghi rõ họ tên)", opt.delivererSignaturePath, GRF_DELIVERER,
                delivererName(m), delivererCode(m));
        b.addSpace(16);
        signature(b, "NGƯỜI NHẬN HÀNG (Ký, ghi rõ họ tên)", opt.receiverSignaturePath, GRF_RECEIVER,
                receiverName(m, opt), opt.receiverCode);
        b.addSpace(10);
        b.addDivider();
        b.setFont(F_META);
        b.addLine(FORM_7808, Align.LEFT);
        return finish(b);
    }

    /**
     * Số lít thực tế của phiếu 78.08: hiệu đồng hồ kho Sau − Trước, quy ra lít theo đơn vị của
     * họng (LIT giữ nguyên, USG/GAL nhân hệ số). Thiếu đồng hồ, Sau &lt; Trước, hoặc không rõ đơn
     * vị đồng hồ thì quy đổi lượng nhập của phiếu (gallon) ra lít. Làm tròn tới lít.
     */
    public static Long actualLiters(TruckFuelModel m) {
        Double start = m.getShkClockStart();
        Double end = m.getShkClockEnd();
        Boolean clockInLiters = unitIsLiters(m.getShkClockUnit());
        if (start != null && end != null && end >= start && clockInLiters != null) {
            double diff = end - start;
            return Math.round(clockInLiters ? diff : diff * RefuelItemData.GALLON_TO_LITTER);
        }
        if (m.getAmount() <= 0) return null;
        Boolean amountInLiters = unitIsLiters(m.getUnit());
        return Math.round(Boolean.TRUE.equals(amountInLiters)
                ? m.getAmount() : m.getAmount() * RefuelItemData.GALLON_TO_LITTER);
    }

    /** {@code true} lít, {@code false} gallon, {@code null} không rõ. */
    static Boolean unitIsLiters(String unit) {
        if (unit == null) return null;
        String u = unit.trim().toUpperCase(Locale.ROOT);
        if (u.isEmpty()) return null;
        if (u.startsWith("L")) return true;
        if (u.startsWith("G") || u.equals("USG")) return false;
        return null;
    }

    // ============================================================== khối in

    /**
     * Lề phải thêm 1 mm (8 điểm ở 203 dpi): in thử ngày 2026-12-08, chữ canh phải sát mất mép
     * giấy khoảng 1 mm.
     */
    static final int RIGHT_MARGIN_DOTS = 8;
    static final int PRINT_WIDTH = ZplLayoutBuilder.DEFAULT_PRINT_WIDTH - RIGHT_MARGIN_DOTS;

    private static ZplLayoutBuilder start(Options opt) {
        ZplLayoutBuilder b = new ZplLayoutBuilder(PRINT_WIDTH, opt.isZq520());
        b.addSpace(80);
        return b;
    }

    private static String finish(ZplLayoutBuilder b) {
        return b.build().replaceFirst("\\^XA", "^XA" + ReceiptModel.printQualityHeader());
    }

    private static void company(ZplLayoutBuilder b, Options opt) {
        b.setFont(F_COMPANY);
        b.addWrappedText(nz(opt.companyName).toUpperCase(VN), Align.CENTER);
        b.setBold(true);
        b.addWrappedText(branchLine(opt.branchName), Align.CENTER);
        b.setBold(false);
    }

    /** Chi nhánh lấy theo sân bay; chưa có thì in chấm để ghi tay như mẫu giấy. */
    static String branchLine(String branch) {
        if (!notBlank(branch)) return "CHI NHÁNH....................";
        String upper = branch.trim().toUpperCase(VN);
        return upper.startsWith("CHI NHÁNH") ? upper : "CHI NHÁNH " + upper;
    }

    private static void section(ZplLayoutBuilder b, String title) {
        b.addSpace(10);
        b.addDivider();
        b.setFont(F_SECTION);
        b.setBold(true);
        b.addWrappedText(title, Align.LEFT);
        b.setBold(false);
        b.addSpace(4);
    }

    private static void row(ZplLayoutBuilder b, String label, String value) {
        b.setFont(F_BODY);
        b.addLabelValue(label, value == null ? "" : value);
        b.addSpace(4);
    }

    /** Chỗ ký, dưới đó là họ tên và "(mã nhân viên)" (chủ dự án yêu cầu 2026-12-08). */
    private static void signature(ZplLayoutBuilder b, String title, String signaturePath, String grf,
                                  String name, String code) {
        b.setFont(F_BODY);
        b.addWrappedText(title, Align.CENTER);
        if (notBlank(signaturePath)) b.addSignatureImage(grf, SIGNATURE_BLOCK_HEIGHT);
        else b.addSpace(SIGNATURE_BLOCK_HEIGHT);
        if (notBlank(name)) b.addWrappedText(name, Align.CENTER);
        if (notBlank(code)) b.addWrappedText("(" + code.trim() + ")", Align.CENTER);
    }

    // ============================================================== tiện ích

    /** Ô Nhân viên bảo quản dạng "Họ tên (Mã NV)" (ShkImport.staffLabel). */
    private static final java.util.regex.Pattern NAME_CODE =
            java.util.regex.Pattern.compile("^(.*?)\\s*\\(([^()]+)\\)\\s*$");

    static String delivererName(TruckFuelModel m) {
        if (notBlank(m.getShkDeliveryPersonName())) return m.getShkDeliveryPersonName().trim();
        String staff = nz(m.getMaintenanceStaff()).trim();
        java.util.regex.Matcher x = NAME_CODE.matcher(staff);
        return x.matches() ? x.group(1).trim() : staff;
    }

    /** Mã nhân viên kho của người giao: mã Số hoá kho, không có thì lấy "(mã)" trong ô nhân viên bảo quản. */
    static String delivererCode(TruckFuelModel m) {
        if (notBlank(m.getShkDeliveryPersonCode())) return m.getShkDeliveryPersonCode().trim();
        java.util.regex.Matcher x = NAME_CODE.matcher(nz(m.getMaintenanceStaff()).trim());
        return x.matches() ? x.group(2).trim() : null;
    }

    private static String receiverName(TruckFuelModel m, Options opt) {
        return firstNotBlank(opt.receiverName, operatorName(m, opt));
    }

    private static String operatorName(TruckFuelModel m, Options opt) {
        if (notBlank(m.getOperatorName())) return m.getOperatorName();
        if (opt.operatorNames != null) return nz(opt.operatorNames.get(m.getOperatorId()));
        return "";
    }

    static String waterCheck(Boolean v) {
        if (v == null) return "N/A";
        return v ? "P" : "F";
    }

    /** Giờ HH:mm; khác ngày của phiếu (nhập qua đêm) thì kèm ngày/tháng. */
    static String clock(Date d, Date day) {
        if (d == null) return "";
        if (day != null && !sameDay(d, day)) return format(d, "HH:mm dd/MM");
        return format(d, "HH:mm");
    }

    private static boolean sameDay(Date a, Date b) {
        Calendar x = Calendar.getInstance();
        x.setTime(a);
        Calendar y = Calendar.getInstance();
        y.setTime(b);
        return x.get(Calendar.YEAR) == y.get(Calendar.YEAR)
                && x.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR);
    }

    static String integer(Double v) {
        return v == null ? "" : String.format(Locale.US, "%,.0f", v);
    }

    static String integer(double v) {
        return String.format(Locale.US, "%,.0f", v);
    }

    static String decimal(Double v, int digits) {
        return v == null ? "" : String.format(Locale.US, "%." + digits + "f", v);
    }

    private static String format(Date d, String pattern) {
        return d == null ? "" : new SimpleDateFormat(pattern, Locale.US).format(d);
    }

    private static long time(Date d) {
        return d == null ? Long.MAX_VALUE : d.getTime();
    }

    private static String firstNotBlank(String a, String b) {
        return notBlank(a) ? a : nz(b);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.trim().isEmpty();
    }
}
