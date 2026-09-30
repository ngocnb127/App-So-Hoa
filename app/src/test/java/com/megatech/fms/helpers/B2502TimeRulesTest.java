package com.megatech.fms.helpers;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Calendar;
import java.util.Date;

/**
 * Luật giờ của BM 25.02 và phần tự điền từ mẻ xuất Số hoá kho.
 *
 * <p>Chủ dự án chốt ngày 2026-09-30: nhập từ Số hoá kho thì kế thừa giờ bắt đầu / kết thúc
 * nhập của mẻ, các mốc còn lại tự điền tối thiểu để bấm Lưu được ngay.
 */
public class B2502TimeRulesTest {

    private static Date at(int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.set(2026, Calendar.SEPTEMBER, 30, hour, minute, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTime();
    }

    private static void assertLuuDuoc(B2502TimeRules.Times t) {
        assertEquals("Giờ tự điền phải qua được kiểm tra của nút Lưu",
                B2502TimeRules.Problem.OK,
                B2502TimeRules.check(t.start, t.end, t.testStart, t.testEnd));
    }

    @Test
    public void giuNguyenGioNhapCuaMeXuat() {
        B2502TimeRules.Times t = B2502TimeRules.fillFromBatch(at(8, 0), at(8, 25), at(12, 0));

        assertEquals("Giờ bắt đầu nạp phải là giờ bắt đầu nhập của kho", at(8, 0), t.start);
        assertEquals("Giờ kết thúc nạp phải là giờ kết thúc nhập của kho", at(8, 25), t.end);
        assertEquals("Kiểm tra bắt đầu 1 phút sau khi nạp xong", at(8, 26), t.testStart);
        assertEquals("Kiểm tra kéo dài đúng 10 phút", at(8, 36), t.testEnd);
        assertLuuDuoc(t);
    }

    @Test
    public void khoThieuGioKetThucVanLuuDuoc() {
        B2502TimeRules.Times t = B2502TimeRules.fillFromBatch(at(8, 0), null, at(12, 0));

        assertEquals(at(8, 0), t.start);
        assertEquals(at(8, 1), t.end);
        assertLuuDuoc(t);
    }

    @Test
    public void khoTraGioKetThucKhongSauGioBatDauVanLuuDuoc() {
        B2502TimeRules.Times t = B2502TimeRules.fillFromBatch(at(8, 0), at(8, 0), at(12, 0));

        assertEquals("Giữ giờ bắt đầu thật, chỉ đẩy giờ kết thúc", at(8, 0), t.start);
        assertLuuDuoc(t);
    }

    @Test
    public void khoThieuGioBatDauThiLuiTuGioKetThuc() {
        B2502TimeRules.Times t = B2502TimeRules.fillFromBatch(null, at(8, 25), at(12, 0));

        assertEquals(at(8, 24), t.start);
        assertEquals(at(8, 25), t.end);
        assertLuuDuoc(t);
    }

    @Test
    public void khoKhongTraGioNaoThiLayGioHienTai() {
        B2502TimeRules.Times t = B2502TimeRules.fillFromBatch(null, null, at(12, 0));

        assertEquals(at(12, 0), t.end);
        assertLuuDuoc(t);
    }

    @Test
    public void bonMocBangNhauNhuMauMoiBiChan() {
        // Phiếu mới mặc định cả bốn mốc là "bây giờ": đây là lý do phải tự điền.
        Date now = at(12, 0);
        assertEquals(B2502TimeRules.Problem.END_NOT_AFTER_START,
                B2502TimeRules.check(now, now, now, now));
    }

    @Test
    public void thuTuLoiGiongNutLuuCu() {
        assertEquals(B2502TimeRules.Problem.TEST_TOO_SHORT,
                B2502TimeRules.check(at(8, 0), at(8, 20), at(8, 21), at(8, 30)));
        assertEquals(B2502TimeRules.Problem.TEST_START_NOT_AFTER_END,
                B2502TimeRules.check(at(8, 0), at(8, 20), at(8, 20), at(8, 30)));
        assertEquals("Kiểm tra đúng 10 phút là đủ",
                B2502TimeRules.Problem.OK,
                B2502TimeRules.check(at(8, 0), at(8, 20), at(8, 21), at(8, 31)));
    }
}
