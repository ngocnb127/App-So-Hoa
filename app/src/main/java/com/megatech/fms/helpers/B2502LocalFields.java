package com.megatech.fms.helpers;

import com.megatech.fms.model.TruckFuelModel;

import java.util.Locale;

/**
 * Các ô của phiếu 2502 mà server CHƯA lưu (đề nghị trong
 * {@code docs/DE-NGHI-SERVER-BM2502-PHIEU-GIAO-NHAN-7808.md}): số niêm chì, nhiệt độ, tỷ trọng,
 * đồng hồ kho lúc bắt đầu, tên kho, khoá thư mục ảnh.
 *
 * <p>Lượt kéo dữ liệu thay cả payload của phiếu đã đồng bộ bằng bản server trả về. Server trả
 * null cho các ô này, nên nếu không giữ lại thì nhập xong, đồng bộ một vòng là mất.
 */
public final class B2502LocalFields {

    private B2502LocalFields() {
    }

    /**
     * Ô nào server trả về trống thì lấy giá trị đang có trên máy. Server đã có giá trị thì
     * giữ của server (khi server bổ sung cột, dữ liệu server là bản đúng).
     */
    public static void keepLocal(TruckFuelModel local, TruckFuelModel remote) {
        if (local == null || remote == null) return;
        if (remote.getShkClockStart() == null) remote.setShkClockStart(local.getShkClockStart());
        if (isBlank(remote.getShkClockUnit())) remote.setShkClockUnit(local.getShkClockUnit());
        if (isBlank(remote.getShkWarehouseName())) remote.setShkWarehouseName(local.getShkWarehouseName());
        if (isBlank(remote.getSealNo())) remote.setSealNo(local.getSealNo());
        if (remote.getActualTemperature() == null) remote.setActualTemperature(local.getActualTemperature());
        if (remote.getActualDensity() == null) remote.setActualDensity(local.getActualDensity());
        if (isBlank(remote.getDocumentKey())) remote.setDocumentKey(local.getDocumentKey());
        if (remote.getShkReportId() == null) remote.setShkReportId(local.getShkReportId());
        if (!hasNote(remote)) {
            remote.setShkNoteId(local.getShkNoteId());
            remote.setShkDeliveryNoteNo(local.getShkDeliveryNoteNo());
            remote.setShkNoteError(local.getShkNoteError());
        }
        fillTicketNo(remote);
    }

    /**
     * Ba trường phiếu xuất SHK do server ghi. Server có trả ít nhất một trường thì lấy cả ba
     * của server: lỗi về null nghĩa là đã tạo được phiếu. Cả ba null thì có thể server chưa
     * nâng cấp, nên giữ của máy.
     */
    static boolean hasNote(TruckFuelModel m) {
        return m.getShkNoteId() != null || !isBlank(m.getShkDeliveryNoteNo()) || !isBlank(m.getShkNoteError());
    }

    /**
     * Chép kết quả phiếu xuất SHK từ response POST vào phiếu trên máy. Ô "Số phiếu" trống thì
     * điền số phiếu xuất SHK; người dùng đã gõ thì giữ (SPEC-SERVER-BM2502-TAO-PHIEU-XUAT-SHK mục 2).
     *
     * @return {@code true} nếu phiếu trên máy có thay đổi
     */
    public static boolean applyServerNote(TruckFuelModel local, TruckFuelModel response) {
        if (local == null || response == null || !hasNote(response)) return false;
        String before = noteState(local);
        local.setShkNoteId(response.getShkNoteId());
        local.setShkDeliveryNoteNo(response.getShkDeliveryNoteNo());
        local.setShkNoteError(response.getShkNoteError());
        fillTicketNo(local);
        return !before.equals(noteState(local));
    }

    private static void fillTicketNo(TruckFuelModel m) {
        if (isBlank(m.getTicketNo()) && !isBlank(m.getShkDeliveryNoteNo()))
            m.setTicketNo(m.getShkDeliveryNoteNo().trim());
    }

    private static String noteState(TruckFuelModel m) {
        return m.getShkNoteId() + "|" + m.getShkDeliveryNoteNo() + "|" + m.getShkNoteError() + "|" + m.getTicketNo();
    }

    /**
     * Dòng log khi người dùng sửa tay số đồng hồ kho (chủ dự án yêu cầu 2026-12-08: tự điền
     * từ Số hoá kho, được sửa, sửa thì có log). {@code null} khi giá trị không đổi.
     */
    public static String meterEditLog(String which, TruckFuelModel m, Double oldValue, Double newValue) {
        if (oldValue == null ? newValue == null : oldValue.equals(newValue)) return null;
        return String.format(Locale.US, "Sửa tay đồng hồ kho %s: %s -> %s (phiếu localId=%d id=%d, mẻ=%s, số phiếu=%s)",
                which, plain(oldValue), plain(newValue),
                m == null ? 0 : m.getLocalId(), m == null ? 0 : m.getId(),
                m == null ? null : m.getDeliverySessionId(), m == null ? null : m.getTicketNo());
    }

    private static String plain(Double v) {
        return v == null ? "trống" : new java.math.BigDecimal(v).stripTrailingZeros().toPlainString();
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
