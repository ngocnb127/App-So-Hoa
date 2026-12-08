package com.megatech.fms.helpers;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.megatech.fms.model.TruckFuelModel;
import com.megatech.fms.model.shk.ShkDeliverySession;
import com.megatech.fms.model.shk.ShkPrefill;
import com.megatech.fms.model.shk.ShkReport;
import com.megatech.fms.model.shk.ShkStaff;
import com.megatech.fms.model.shk.ShkWarehouse;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Phần quyết định của "Nhập từ Số hoá kho" trên phiếu BM2502, tách khỏi màn hình để test.
 *
 * <p>Đặc tả: {@code BM2502_SHK_MEXUAT_ANDROID.md} (server commit f55300d). Chủ dự án chốt
 * ngày 2026-09-30: giờ nạp kế thừa giờ bắt đầu / kết thúc nhập của mẻ, giờ kiểm tra tự điền
 * tối thiểu để lưu được ngay ({@link B2502TimeRules#fillFromBatch}).
 */
public final class ShkImport {

    private ShkImport() {
    }

    /** Server trả giờ có khi kèm phần lẻ giây; SimpleDateFormat bỏ qua phần thừa phía sau. */
    static final Gson GSON = new GsonBuilder()
            .setDateFormat("yyyy-MM-dd'T'HH:mm:ss")
            .setFieldNamingPolicy(FieldNamingPolicy.UPPER_CAMEL_CASE).create();

    private static final Locale VI = new Locale("vi", "VN");

    // ------------------------------------------------------------------ kết quả gọi API

    /** Kết quả một lần gọi API Số hoá kho: dữ liệu khi 200, còn lại là mã lỗi và câu báo. */
    public static final class Result<T> {
        public final int code;
        public final T data;
        public final String error;
        /** Dữ liệu lấy từ bản lưu trên máy vì không gọi được server (offline). */
        public final boolean fromCache;

        Result(int code, T data, String error) {
            this(code, data, error, false);
        }

        Result(int code, T data, String error, boolean fromCache) {
            this.code = code;
            this.data = data;
            this.error = error;
            this.fromCache = fromCache;
        }

        /** Không gọi server (không có mạng): chỉ dùng bản lưu trên máy, có thể là null. */
        public static <T> Result<T> offline(T cached) {
            return new Result<>(0, cached, "Không có mạng, vui lòng nhập tay", cached != null);
        }

        /** Bản lưu trên máy thay cho lần gọi lỗi; không có bản lưu thì giữ nguyên lỗi. */
        public Result<T> orCached(T cached) {
            return ok() || cached == null ? this : new Result<>(code, cached, error, true);
        }

        public boolean ok() {
            return data != null;
        }
    }

    static <T> Result<T> parse(HttpResponse r, java.lang.reflect.Type type) {
        if (r == null)
            return new Result<>(0, null, "Không kết nối được máy chủ");
        int code = r.getResponseCode();
        if (code == 200) {
            try {
                T data = GSON.fromJson(r.getData(), type);
                if (data != null)
                    return new Result<>(code, data, null);
            } catch (Exception ex) {
                Logger.appendLog("SHK", "Parse failed: " + ex.getMessage());
            }
            return new Result<>(code, null, "Dữ liệu Số hoá kho không đọc được");
        }
        return new Result<>(code, null, errorMessage(code));
    }

    /** Câu báo cho người dùng theo mã HTTP của {@code api/shk/*} và {@code api/bm2502/prefill}. */
    public static String errorMessage(int code) {
        switch (code) {
            case 401:
                return "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại";
            case 404:
                return "Máy chủ chưa hỗ trợ lấy dữ liệu Số hoá kho";
            case 503:
                return "Số hoá kho đang mất kết nối, vui lòng nhập tay";
            case 502:
            case 504:
                return "Không kết nối được máy chủ, vui lòng nhập tay";
            default:
                return "Lỗi máy chủ (" + code + "), vui lòng nhập tay";
        }
    }

    public static Result<List<ShkWarehouse>> parseWarehouses(HttpResponse r) {
        return parse(r, new TypeToken<List<ShkWarehouse>>() { }.getType());
    }

    public static Result<List<ShkStaff>> parseStaff(HttpResponse r) {
        return parse(r, new TypeToken<List<ShkStaff>>() { }.getType());
    }

    public static Result<List<ShkDeliverySession>> parseSessions(HttpResponse r) {
        return parse(r, new TypeToken<List<ShkDeliverySession>>() { }.getType());
    }

    public static Result<ShkPrefill> parsePrefill(HttpResponse r) {
        return parse(r, ShkPrefill.class);
    }

    public static Result<List<ShkReport>> parseReports(HttpResponse r) {
        return parse(r, new TypeToken<List<ShkReport>>() { }.getType());
    }

    /** {@code Message} trong thân lỗi 400/409 của {@code POST api/trucks/fuel}. */
    public static String postErrorMessage(HttpResponse r) {
        String message = null;
        try {
            message = new JSONObject(r.getData()).optString("Message", null);
        } catch (Exception ignored) {
        }
        if (message != null && !message.trim().isEmpty())
            return message;
        return r.getResponseCode() == 409
                ? "Mẻ xuất này đã có phiếu BM2502 khác, vui lòng chọn mẻ khác"
                : "Máy chủ từ chối phiếu (lỗi " + r.getResponseCode() + ")";
    }

    // ------------------------------------------------------------------ kho

    /**
     * Kho mặc định theo sân bay của xe. Mã kho là mã sân bay, có khi kèm số kho
     * ({@code SGN1} = Tân Sơn Nhất K1).
     *
     * @return vị trí trong danh sách, 0 nếu không khớp kho nào
     */
    public static int defaultWarehouseIndex(List<ShkWarehouse> warehouses, String airportCode) {
        if (warehouses == null || airportCode == null || airportCode.trim().isEmpty())
            return 0;
        String airport = airportCode.trim().toUpperCase(Locale.ROOT);
        for (int i = 0; i < warehouses.size(); i++) {
            String code = warehouses.get(i).getWarehouseCode();
            if (code != null && code.trim().toUpperCase(Locale.ROOT).startsWith(airport))
                return i;
        }
        return 0;
    }

    /**
     * Sân bay của một kho: phần chữ cái đầu của mã kho ({@code SGN1} → {@code SGN},
     * {@code HAN} → {@code HAN}).
     */
    static String airportOf(String warehouseCode) {
        if (warehouseCode == null)
            return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^[A-Z]+")
                .matcher(warehouseCode.trim().toUpperCase(Locale.ROOT));
        return m.find() ? m.group() : "";
    }

    /**
     * Chỉ các kho thuộc sân bay của tài khoản đang đăng nhập (chủ dự án chốt 2026-09-30): lấy
     * được mẻ, bể, nhân viên của kho sân bay đó thôi. Tân Sơn Nhất có hai kho, {@code SGN1} (K1)
     * và {@code SGN} (K3), nên chọn được cả hai. Không biết sân bay thì khoá hết (danh sách
     * rỗng) — người dùng nhập tay, không được lấy nhầm kho sân bay khác.
     */
    public static List<ShkWarehouse> warehousesForAirport(List<ShkWarehouse> warehouses, String airportCode) {
        List<ShkWarehouse> out = new ArrayList<>();
        String airport = airportCode == null ? "" : airportCode.trim().toUpperCase(Locale.ROOT);
        if (warehouses == null || airport.isEmpty())
            return out;
        for (ShkWarehouse w : warehouses)
            if (airport.equals(airportOf(w.getWarehouseCode())))
                out.add(w);
        return out;
    }

    /**
     * Mã sân bay của tài khoản đang đăng nhập. Đăng nhập trả {@code AirportId} (tin cậy) và
     * {@code Airport} (có khi là tên chi nhánh), nên tra mã theo Id trong bảng sân bay trên máy;
     * không tra được thì dùng chữ {@code Airport} nếu đúng là một mã sân bay, cuối cùng là mã
     * sân bay cài cho xe. {@code null} khi không xác định được.
     */
    public static String loginAirportCode(List<com.megatech.fms.model.AirportsModel> airports,
                                          int userAirportId, String userAirport, String truckAirportCode) {
        if (airports != null) {
            for (com.megatech.fms.model.AirportsModel a : airports)
                if (userAirportId > 0 && a.getId() != null && a.getId() == userAirportId
                        && a.getCode() != null && !a.getCode().trim().isEmpty())
                    return a.getCode().trim().toUpperCase(Locale.ROOT);
            String text = userAirport == null ? "" : userAirport.trim();
            for (com.megatech.fms.model.AirportsModel a : airports)
                if (!text.isEmpty() && a.getCode() != null && a.getCode().trim().equalsIgnoreCase(text))
                    return a.getCode().trim().toUpperCase(Locale.ROOT);
        }
        if (truckAirportCode != null && !truckAirportCode.trim().isEmpty())
            return truckAirportCode.trim().toUpperCase(Locale.ROOT);
        return null;
    }

    public static ShkWarehouse findWarehouse(List<ShkWarehouse> warehouses, Integer warehouseId) {
        if (warehouses == null || warehouseId == null)
            return null;
        for (ShkWarehouse w : warehouses)
            if (w.getWarehouseId() == warehouseId)
                return w;
        return null;
    }

    // ------------------------------------------------------------------ mẻ xuất

    /** Mặc định lọc từ hôm qua tới hôm nay, để thấy cả mẻ nhận ban đêm. */
    public static Date defaultFrom(Date now) {
        Calendar c = Calendar.getInstance();
        c.setTime(now);
        c.add(Calendar.DAY_OF_MONTH, -1);
        return c.getTime();
    }

    /** Mã xe so khớp bỏ khoảng trắng, gạch, chấm và không phân biệt hoa thường. */
    public static String normalizeTruckCode(String code) {
        if (code == null)
            return "";
        return code.replaceAll("[\\s\\-_.]", "").toUpperCase(Locale.ROOT);
    }

    /** Mẻ mà phiếu xuất SHK ghi đúng xe đang lập phiếu. */
    public static boolean isForTruck(ShkDeliverySession s, String truckCode) {
        String note = normalizeTruckCode(s.getNoteTruckCode());
        return !note.isEmpty() && note.equals(normalizeTruckCode(truckCode));
    }

    /** Mẻ của chính xe lên đầu, còn lại mẻ mới nhất trước. */
    public static List<ShkDeliverySession> sortSessions(List<ShkDeliverySession> sessions, String truckCode) {
        List<ShkDeliverySession> out = new ArrayList<>(sessions != null ? sessions : Collections.emptyList());
        Collections.sort(out, (a, b) -> {
            boolean ma = isForTruck(a, truckCode), mb = isForTruck(b, truckCode);
            if (ma != mb)
                return ma ? -1 : 1;
            return Long.compare(sortTime(b), sortTime(a));
        });
        return out;
    }

    private static long sortTime(ShkDeliverySession s) {
        Date d = s.getStartTime() != null ? s.getStartTime() : s.getTime();
        return d != null ? d.getTime() : 0;
    }

    /** Không xe tra nạp nào chở quá mức này (đặc tả mục 9), dùng khi xe chưa có dung tích. */
    public static final double SUSPICIOUS_GALLON = 12000;

    /**
     * Câu "Kiểm tra đơn vị" cho một dòng mẻ, {@code null} nếu mẻ bình thường. Số GL vượt dung
     * tích gần như chắc chắn là mẻ ghi sai đơn vị (29/09 có mẻ ghi DECALIT nhưng đồng hồ đếm
     * lít, GL dư 10 lần); không có GL là mẻ không quy đổi được đơn vị.
     */
    public static String unitCheckMessage(ShkDeliverySession s, double capacityGallon) {
        Double gallon = s.getGallon();
        if (gallon == null)
            return "⚠ Kiểm tra đơn vị: mẻ không quy đổi được ra GL";
        if (gallon > SUSPICIOUS_GALLON || (capacityGallon > 0 && gallon > capacityGallon))
            return "⚠ Kiểm tra đơn vị: số GL lớn hơn dung tích xe";
        return null;
    }

    /** Phiếu xuất SHK của mẻ ghi một xe KHÁC xe đang lập phiếu. */
    public static boolean isForOtherTruck(ShkDeliverySession s, String truckCode) {
        return !normalizeTruckCode(s.getNoteTruckCode()).isEmpty() && !isForTruck(s, truckCode);
    }

    /**
     * Một dòng trong danh sách mẻ, ví dụ
     * {@code 29/09 20:26–20:38 · 4.692 USG = 4.692 GL · CN 832 · TK-3}. Luôn hiện
     * "sản lượng + đơn vị = GL" để người dùng soát mẻ ghi sai đơn vị.
     */
    public static String describe(ShkDeliverySession s) {
        StringBuilder sb = new StringBuilder();
        SimpleDateFormat day = new SimpleDateFormat("dd/MM ", VI);
        SimpleDateFormat hm = new SimpleDateFormat("HH:mm", VI);
        Date start = s.getStartTime() != null ? s.getStartTime() : s.getTime();
        if (start != null)
            sb.append(day.format(start)).append(hm.format(start));
        if (s.getEndTime() != null)
            sb.append('–').append(hm.format(s.getEndTime()));
        sb.append(" · ");
        if (s.getGrossQuality() != null)
            sb.append(number(s.getGrossQuality())).append(' ')
                    .append(s.getUnit() != null ? s.getUnit() : "").append(" = ");
        sb.append(s.getGallon() != null ? number(s.getGallon()) : "?").append(" GL");
        if (s.getCertificateNo() != null && !s.getCertificateNo().trim().isEmpty())
            sb.append(" · CN ").append(s.getCertificateNo().trim());
        if (s.getTankName() != null && !s.getTankName().trim().isEmpty())
            sb.append(" · ").append(s.getTankName().trim());
        return sb.toString();
    }

    public static String number(double value) {
        return String.format(VI, "%,.0f", value);
    }

    // ------------------------------------------------------------------ cảnh báo

    public enum WarningLevel {
        /** Mẻ đã có phiếu khác: server chặn (409), phải chọn mẻ khác. */
        BLOCKING,
        /** Không lấy được dữ liệu kho: chuyển sang nhập tay. */
        UNAVAILABLE,
        /** Tô đỏ, người dùng phải bấm "Tôi đã kiểm tra". */
        MUST_CONFIRM,
        /** Nhắc soát lại, không cần xác nhận. */
        INFO
    }

    /** Mức độ theo {@code Code}; câu hiện cho người dùng luôn là {@code Message} của server. */
    public static WarningLevel levelOf(String code) {
        if (code == null)
            return WarningLevel.INFO;
        switch (code) {
            case "SESSION_USED":
                return WarningLevel.BLOCKING;
            case "SESSION_NOT_FOUND":
            case "SHK_UNAVAILABLE":
                return WarningLevel.UNAVAILABLE;
            case "SESSION_OTHER_TRUCK":
            case "SESSION_NOTE_MISMATCH":
            case "SESSION_EXCEEDS_CAPACITY":
                return WarningLevel.MUST_CONFIRM;
            default:
                return WarningLevel.INFO;
        }
    }

    /** Mức nặng nhất trong danh sách cảnh báo; {@code null} nếu không có cảnh báo nào. */
    public static WarningLevel worstLevel(List<ShkPrefill.Warning> warnings) {
        WarningLevel worst = null;
        if (warnings != null)
            for (ShkPrefill.Warning w : warnings) {
                WarningLevel l = levelOf(w.getCode());
                if (worst == null || l.ordinal() < worst.ordinal())
                    worst = l;
            }
        return worst;
    }

    /** Mọi {@code Message} của server, mỗi cảnh báo một dòng. */
    public static String warningText(List<ShkPrefill.Warning> warnings) {
        StringBuilder sb = new StringBuilder();
        if (warnings != null)
            for (ShkPrefill.Warning w : warnings) {
                String m = w.getMessage() != null ? w.getMessage() : w.getCode();
                if (m == null)
                    continue;
                if (sb.length() > 0)
                    sb.append("\n\n");
                sb.append("• ").append(m);
            }
        return sb.toString();
    }

    // ------------------------------------------------------------------ nhân viên

    /**
     * Danh sách để chọn nhân viên kho: lọc theo họ tên / mã, và người được gợi ý nhưng
     * không có trong danh sách (khoảng 2%) vẫn hiện ở đầu với tên/mã từ phiếu.
     */
    public static List<ShkStaff> staffChoices(List<ShkStaff> staff, String query,
                                              Integer suggestedId, String suggestedName, String suggestedCode) {
        List<ShkStaff> out = new ArrayList<>();
        boolean suggestedListed = false;
        if (staff != null)
            for (ShkStaff s : staff)
                if (suggestedId != null && s.getCustomerId() == suggestedId) {
                    suggestedListed = true;
                    break;
                }
        if (suggestedId != null && !suggestedListed && suggestedName != null)
            out.add(new ShkStaff(suggestedId, suggestedName, suggestedCode));
        if (staff != null)
            out.addAll(staff);

        String q = foldVietnamese(query);
        if (q.isEmpty())
            return out;
        List<ShkStaff> filtered = new ArrayList<>();
        for (ShkStaff s : out)
            if (foldVietnamese(s.getFullName()).contains(q) || foldVietnamese(s.getEmployeeCode()).contains(q))
                filtered.add(s);
        return filtered;
    }

    /** Bỏ dấu, chữ thường: gõ "bai" vẫn tìm ra "Bài". */
    static String foldVietnamese(String s) {
        if (s == null)
            return "";
        String n = java.text.Normalizer.normalize(s.trim(), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace('đ', 'd').replace('Đ', 'D');
        return n.toLowerCase(Locale.ROOT);
    }

    // ------------------------------------------------------------------ điền phiếu

    /**
     * Chép {@code Form} của prefill vào phiếu. Trường server để null thì:
     * <ul>
     *   <li>bể, nhân viên bảo quản (= nhân viên kho xuất): xoá, vì của mẻ cũ (nếu có) không
     *       còn đúng; người dùng chọn lại;</li>
     *   <li>số lượng, số chứng nhận, đồng hồ: giữ giá trị đang có để người dùng nhập tay.</li>
     * </ul>
     * Giờ nạp lấy theo giờ mẻ, giờ kiểm tra tự điền tối thiểu để lưu được.
     */
    public static void applyPrefill(TruckFuelModel model, ShkPrefill.Form form, Date now) {
        model.setDeliverySessionId(form.getDeliverySessionId());
        model.setShkWarehouseId(form.getShkWarehouseId());
        model.setShkDischargePortId(form.getShkDischargePortId());

        model.setShkTankId(form.getShkTankId());
        model.setTankNo(form.getTankNo());
        model.setShkDeliveryPersonId(form.getShkDeliveryPersonId());
        model.setShkDeliveryPersonName(form.getShkDeliveryPersonName());
        model.setShkDeliveryPersonCode(form.getShkDeliveryPersonCode());
        // Nhân viên bảo quản trên phiếu chính là nhân viên kho xuất (chủ dự án chốt 2026-09-30).
        model.setMaintenanceStaff(staffLabel(form.getShkDeliveryPersonName(), form.getShkDeliveryPersonCode()));

        // Số GL của mẻ làm tròn tới gallon (chủ dự án chốt 2026-09-30): 4.003,4 -> 4.003.
        if (form.getAmount() != null)
            model.setAmount(Math.round(form.getAmount()));
        if (form.getQcNo() != null && !form.getQcNo().trim().isEmpty()) {
            model.setQcNo(form.getQcNo().trim());
            model.setShkReportId(form.getShkReportId());
        }
        // Số niêm chì gợi ý: chỉ điền khi ô đang trống, người dùng gõ rồi thì giữ.
        if (form.getSealNumber() != null && !form.getSealNumber().trim().isEmpty()
                && (model.getSealNo() == null || model.getSealNo().trim().isEmpty()))
            model.setSealNo(form.getSealNumber().trim());
        if (form.getAccumulateRefuelAmount() != null)
            model.setAccumulateRefuelAmount(form.getAccumulateRefuelAmount());
        if (form.getTruckMeterEnd() != null)
            model.setTruckMeterEnd(form.getTruckMeterEnd());
        if (form.getShkClockEnd() != null)
            model.setShkClockEnd(form.getShkClockEnd());

        B2502TimeRules.Times t = B2502TimeRules.fillFromBatch(form.getStartTime(), form.getEndTime(), now);
        model.setStartTime(t.start);
        model.setEndTime(t.end);
        model.setTestStartTime(t.testStart);
        model.setTestEndTime(t.testEnd);
    }

    // ------------------------------------------------------------------ bể và phiếu hoá nghiệm

    /** Kết quả chọn bể đối với số phiếu hoá nghiệm ({@code QCNo}). */
    public enum QcOutcome {
        /** Giữ số đang có: chọn lại đúng bể cũ, hoặc danh sách bể không phải tại giờ xuất mẻ. */
        KEPT,
        /** Điền số phiếu hoá nghiệm mới nhất của bể. */
        FILLED,
        /** Bể chưa có phiếu: đã xoá số cũ, người dùng phải nhập tay. */
        CLEARED
    }

    /**
     * Chọn bể: tên bể lên phiếu (server cũng ghi TankNo theo bể này), và số phiếu hoá nghiệm đi
     * theo bể — giống SHK tự chọn phiếu mới nhất của bể khi lập phiếu xuất.
     *
     * <p>Đặc tả mục 6.3 (thông báo server 30-09-2026):
     * <ul>
     *   <li>{@code qcNo = latestReportNo}, ghi đè số cũ vì số chứng nhận đi theo bể;</li>
     *   <li>bể không có phiếu thì XOÁ {@code qcNo} và nhắc nhập tay — giữ số của bể khác là in
     *       sai chứng nhận chất lượng;</li>
     *   <li>mẻ đã có phiếu xuất SHK thì {@code qcNo} là số kho đã dùng: chỉ thay khi người dùng
     *       đổi sang BỂ KHÁC.</li>
     * </ul>
     *
     * @param atBatchTime {@code true} khi {@code tank} lấy từ {@code prefill.Tanks} (phiếu tại giờ
     *                    xuất mẻ). {@code false} (danh sách của kho — phiếu "hiện tại", chỉ trùng
     *                    3%) thì không đụng tới {@code qcNo}.
     */
    public static QcOutcome applyTank(TruckFuelModel model, ShkWarehouse.Tank tank, boolean atBatchTime) {
        boolean sameTank = model.getShkTankId() != null && model.getShkTankId() == tank.getTankId();
        model.setShkTankId(tank.getTankId());
        model.setTankNo(tank.getTankName());
        if (!atBatchTime)
            return QcOutcome.KEPT;

        String reportNo = tank.getLatestReportNo() != null ? tank.getLatestReportNo().trim() : "";
        boolean hasQc = model.getQcNo() != null && !model.getQcNo().trim().isEmpty();
        if (sameTank && hasQc)
            return QcOutcome.KEPT;
        if (!reportNo.isEmpty()) {
            model.setQcNo(reportNo);
            model.setShkReportId(tank.getLatestReportId());
            return QcOutcome.FILLED;
        }
        model.setQcNo(null);
        model.setShkReportId(null);
        return QcOutcome.CLEARED;
    }

    /**
     * Sau khi chép {@code Form}: mẻ đã có bể nhưng server không có số chứng nhận thì lấy phiếu
     * hoá nghiệm của bể đó tại giờ xuất mẻ. Không làm thì phiếu giữ số đang có trên máy — số
     * chung của app, có khi của xe khác.
     *
     * @return {@code true} nếu đã điền số
     */
    public static boolean fillQcFromBatchTanks(TruckFuelModel model, ShkPrefill.Form form,
                                               List<ShkWarehouse.Tank> tanks) {
        if (form == null || form.getShkTankId() == null || tanks == null)
            return false;
        if (form.getQcNo() != null && !form.getQcNo().trim().isEmpty())
            return false;
        for (ShkWarehouse.Tank t : tanks)
            if (t.getTankId() == form.getShkTankId()) {
                String no = t.getLatestReportNo();
                if (no == null || no.trim().isEmpty())
                    return false;
                model.setQcNo(no.trim());
                model.setShkReportId(t.getLatestReportId());
                return true;
            }
        return false;
    }

    /** Chọn một phiếu hoá nghiệm khác của bể ("Chọn phiếu khác"). */
    public static void applyReport(TruckFuelModel model, ShkReport report) {
        if (report != null && report.getCertificateNo() != null && !report.getCertificateNo().trim().isEmpty()) {
            model.setQcNo(report.getCertificateNo().trim());
            model.setShkReportId(report.getReportId());
        }
    }

    /** Một dòng chọn bể, ví dụ {@code TK-3 · PHN 832 (29/09)}. */
    public static String tankLabel(ShkWarehouse.Tank tank, boolean atBatchTime) {
        StringBuilder sb = new StringBuilder(tank.getTankName() != null ? tank.getTankName() : "?");
        if (!atBatchTime)
            return sb.toString();
        String no = tank.getLatestReportNo();
        if (no != null && !no.trim().isEmpty()) {
            sb.append(" · PHN ").append(no.trim());
            if (tank.getLatestReportDate() != null)
                sb.append(" (").append(new SimpleDateFormat("dd/MM", VI).format(tank.getLatestReportDate())).append(')');
        } else {
            sb.append(" · chưa có phiếu hoá nghiệm");
        }
        return sb.toString();
    }

    /** Một dòng chọn phiếu hoá nghiệm, ví dụ {@code PHN 832 · 29/09/2026 · mới nhất}. */
    public static String reportLabel(ShkReport report) {
        StringBuilder sb = new StringBuilder("PHN ")
                .append(report.getCertificateNo() != null ? report.getCertificateNo().trim() : "?");
        Date d = report.getCertificateDate() != null ? report.getCertificateDate() : report.getCreatedTime();
        if (d != null)
            sb.append(" · ").append(new SimpleDateFormat("dd/MM/yyyy", VI).format(d));
        if (report.isLatest())
            sb.append(" · mới nhất");
        return sb.toString();
    }

    /**
     * Chữ điền vào ô "Nhân viên bảo quản": {@code Họ tên (Mã NV)}, chủ dự án chốt 2026-09-30.
     * {@code null} khi không có họ tên.
     */
    public static String staffLabel(String fullName, String employeeCode) {
        if (fullName == null || fullName.trim().isEmpty())
            return null;
        String name = fullName.trim();
        return employeeCode == null || employeeCode.trim().isEmpty()
                ? name
                : name + " (" + employeeCode.trim() + ")";
    }

    /**
     * Chọn nhân viên bảo quản trong danh sách Số hoá kho: đẩy {@code Họ tên (Mã NV)} vào ô
     * nhân viên bảo quản. Chỉ phiếu đã gắn mẻ mới gửi kèm Id nhân viên SHK: server kiểm tra
     * nhân viên theo kho của mẻ, phiếu nhập tay không có mẻ để đối chiếu.
     */
    public static void applyStaff(TruckFuelModel model, ShkStaff staff) {
        if (isLinked(model)) {
            model.setShkDeliveryPersonId(staff.getCustomerId());
            model.setShkDeliveryPersonName(staff.getFullName());
            model.setShkDeliveryPersonCode(staff.getEmployeeCode());
        }
        model.setMaintenanceStaff(staffLabel(staff.getFullName(), staff.getEmployeeCode()));
    }

    /**
     * Kho để lấy danh sách nhân viên bảo quản: kho của mẻ đã gắn, rồi kho chọn lần trước, rồi
     * kho đầu tiên của sân bay xe. Kho chọn lần trước chỉ dùng khi thuộc sân bay của xe.
     * {@code null} khi chưa biết kho nào (chưa từng tải danh sách kho, hoặc sân bay không có kho).
     */
    public static Integer staffWarehouseId(TruckFuelModel model, Integer lastWarehouseId,
                                           List<ShkWarehouse> warehouses, String airportCode) {
        if (model.getShkWarehouseId() != null)
            return model.getShkWarehouseId();
        List<ShkWarehouse> allowed = warehousesForAirport(warehouses, airportCode);
        if (lastWarehouseId != null && findWarehouse(allowed, lastWarehouseId) != null)
            return lastWarehouseId;
        return allowed.isEmpty() ? null : allowed.get(0).getWarehouseId();
    }

    // ------------------------------------------------------------------ đồng hồ xe

    /** Lệch dưới mức này giữa số GL của mẻ và số tính từ đồng hồ thì coi là khớp. */
    public static final double METER_MISMATCH_MIN_GALLON = 20;
    /** ... hoặc dưới tỉ lệ này của số GL mẻ, lấy mức lớn hơn. */
    public static final double METER_MISMATCH_RATIO = 0.02;

    /** Số GL xe đã xuất cho tàu bay kể từ phiếu BM2502 trước, tính từ đồng hồ xe. */
    public static final class MeterFill {
        /** Số đồng hồ kết thúc ở phiếu BM2502 trước. */
        public final double baseline;
        /** Số đồng hồ kết thúc hiện tại của xe. */
        public final double current;
        /** {@code current - baseline}, đã quy ra gallon và làm tròn. */
        public final double gallon;
        /** Đơn vị đồng hồ của xe, {@code GAL} hoặc {@code L}. */
        public final String unit;
        /** Số đồng hồ của phiếu trước lấy từ máy vì server chưa có (phiếu trước chờ đồng bộ). */
        public final boolean localBaseline;

        MeterFill(double baseline, double current, double gallon, String unit, boolean localBaseline) {
            this.baseline = baseline;
            this.current = current;
            this.gallon = gallon;
            this.unit = unit;
            this.localBaseline = localBaseline;
        }
    }

    static boolean isLiterMeter(String unit) {
        if (unit == null)
            return false;
        String u = unit.trim().toUpperCase(Locale.ROOT);
        return u.equals("L") || u.startsWith("LIT");
    }

    /**
     * Số gallon xe cần nhập = số đồng hồ kết thúc hiện tại của xe − số đồng hồ kết thúc ở phiếu
     * BM2502 trước (chủ dự án chốt 2026-10-02), điền vào ô "đã xuất cho tàu bay".
     *
     * <p>Số hiện tại lấy theo server. Số của phiếu trước lấy số LỚN HƠN giữa server và máy: đồng
     * hồ chỉ tăng, nên số lớn hơn là của phiếu gần hơn — phiếu trước tạo offline, chưa đồng bộ
     * thì server chưa biết. Đồng hồ đếm lít thì quy ra gallon.
     *
     * @return {@code null} khi thiếu số đồng hồ hoặc đồng hồ giảm (giữ số server đã điền)
     */
    public static MeterFill meterFill(ShkPrefill prefill) {
        ShkPrefill.Meter meter = prefill.getMeter();
        Double current = meter != null ? meter.getCurrentMeter() : null;
        Double server = meter != null ? meter.getBaseline() : null;
        Double local = prefill.getLocalBaseline();
        if (current == null)
            return null;
        Double baseline = server;
        boolean fromDevice = false;
        if (local != null && local <= current && (server == null || local > server)) {
            baseline = local;
            fromDevice = true;
        }
        if (baseline == null || current < baseline)
            return null;
        String unit = meter.getMeterUnit();
        double raw = current - baseline;
        double gallon = Math.round(isLiterMeter(unit)
                ? raw / com.megatech.fms.model.RefuelItemData.GALLON_TO_LITTER : raw);
        return new MeterFill(baseline, current, gallon, unit, fromDevice);
    }

    /**
     * Điền số tính từ đồng hồ vào ô "Lượng nhiên liệu đã xuất cho tàu bay" và số đồng hồ hiện
     * tại vào {@code TruckMeterEnd}. Không tính được thì giữ số {@code Form} của server.
     */
    public static MeterFill applyMeter(TruckFuelModel model, ShkPrefill prefill) {
        MeterFill fill = meterFill(prefill);
        if (fill != null) {
            model.setAccumulateRefuelAmount(fill.gallon);
            model.setTruckMeterEnd(fill.current);
        }
        return fill;
    }

    /** Số GL của mẻ lệch nhiều so với số đồng hồ xe đã xuất: nhầm mẻ, hoặc xe chưa đầy trước đó. */
    public static boolean meterMismatch(MeterFill fill, double batchGallon) {
        if (fill == null || batchGallon <= 0)
            return false;
        double tolerance = Math.max(METER_MISMATCH_MIN_GALLON, batchGallon * METER_MISMATCH_RATIO);
        return Math.abs(batchGallon - fill.gallon) > tolerance;
    }

    /** Dòng giải thích dưới ô "đã xuất cho tàu bay", ví dụ {@code Đồng hồ xe: 81.307.232 − 81.302.000 = 5.232 GL}. */
    public static String meterText(MeterFill fill, double batchGallon) {
        if (fill == null)
            return null;
        StringBuilder sb = new StringBuilder("Đồng hồ xe: ")
                .append(number(fill.current)).append(" − ").append(number(fill.baseline))
                .append(isLiterMeter(fill.unit) ? " (lít)" : "")
                .append(" = ").append(number(fill.gallon)).append(" GL");
        if (fill.localBaseline)
            sb.append(" (số phiếu trước lấy trên máy)");
        if (meterMismatch(fill, batchGallon))
            sb.append("\n⚠ Lệch ").append(number(Math.abs(batchGallon - fill.gallon)))
                    .append(" GL so với số GL của mẻ (").append(number(batchGallon))
                    .append("): kiểm tra lại mẻ hoặc xe chưa đầy ở lần nhập trước");
        return sb.toString();
    }

    /**
     * Số đồng hồ kết thúc ở phiếu BM2502 trước của xe, trong các phiếu trên máy: phiếu gần nhất
     * (theo giờ) không phải phiếu đang lập, chưa xoá, có ghi số đồng hồ.
     */
    public static Double previousTruckMeterEnd(List<TruckFuelModel> forms, int truckId, TruckFuelModel current) {
        TruckFuelModel best = null;
        if (forms != null)
            for (TruckFuelModel f : forms) {
                if (f.getTruckId() != truckId || f.isDeleted() || f.getTruckMeterEnd() == null)
                    continue;
                if (current != null && current.getLocalId() > 0 && f.getLocalId() == current.getLocalId())
                    continue;
                if (current != null && current.getTime() != null && f.getTime() != null
                        && f.getTime().after(current.getTime()))
                    continue;
                if (best == null || (f.getTime() != null
                        && (best.getTime() == null || f.getTime().after(best.getTime()))))
                    best = f;
            }
        return best != null ? best.getTruckMeterEnd() : null;
    }

    /** Phiếu đã gắn mẻ thì bể phải chọn trong danh sách của kho, không gõ tay. */
    public static boolean isLinked(TruckFuelModel model) {
        return model.getDeliverySessionId() != null && model.getDeliverySessionId() > 0
                && model.getShkWarehouseId() != null;
    }

    /**
     * Bỏ liên kết mẻ (đặc tả mục 7.4): gửi {@code DeliverySessionId = 0}, server xoá bản chụp và
     * trả mẻ về danh sách. {@code null} thì Gson không gửi và server giữ mẻ cũ. Số liệu đã điền
     * (số lượng, giờ, bể, số CN, nhân viên) giữ nguyên để người dùng sửa tay.
     */
    public static void unlink(TruckFuelModel model) {
        model.setDeliverySessionId(0);
        model.setShkWarehouseId(null);
        model.setShkDischargePortId(null);
        model.setShkTankId(null);
        model.setShkDeliveryPersonId(null);
        model.setShkDeliveryPersonName(null);
        model.setShkDeliveryPersonCode(null);
        model.setShkClockEnd(null);
        model.setShkClockStart(null);
        model.setShkClockUnit(null);
        model.setShkWarehouseName(null);
        model.setShkReportId(null);
    }

    /**
     * Số đồng hồ kho Trước/Sau và tên kho cho phiếu giao nhận BM 78.08. {@code Form} chỉ trả
     * ClockEnd, ClockStart nằm ở mẻ ({@code Session}). Người dùng sửa được sau đó.
     */
    public static void applySessionExtras(TruckFuelModel model, ShkDeliverySession session,
                                          List<ShkWarehouse> warehouses) {
        if (session != null) {
            if (session.getClockStart() != null)
                model.setShkClockStart(session.getClockStart());
            if (model.getShkClockEnd() == null && session.getClockEnd() != null)
                model.setShkClockEnd(session.getClockEnd());
            if (session.getUnit() != null && !session.getUnit().trim().isEmpty())
                model.setShkClockUnit(session.getUnit().trim());
        }
        ShkWarehouse w = findWarehouse(warehouses, model.getShkWarehouseId());
        if (w != null && w.getWarehouseName() != null && !w.getWarehouseName().trim().isEmpty())
            model.setShkWarehouseName(w.getWarehouseName().trim());
    }
}
