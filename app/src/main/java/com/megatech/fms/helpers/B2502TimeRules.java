package com.megatech.fms.helpers;

import java.util.Date;

/**
 * Luật bốn mốc giờ của phiếu BM 25.02 (nạp nhiên liệu vào xe tra nạp) và cách tự điền
 * chúng từ một mẻ xuất lấy về từ Số hoá kho.
 *
 * <p>Tách khỏi {@code B2502NewItemFragement} để phần tự điền và phần chặn lưu dùng CHUNG
 * một bộ luật: nếu hai bên lệch nhau, người dùng bấm "Nhập từ Số hoá kho" xong vẫn bị chặn
 * lưu mà không hiểu vì sao.
 */
public final class B2502TimeRules {

    /** Kiểm tra sau nạp phải kéo dài tối thiểu 10 phút. */
    public static final long MIN_TEST_DURATION_MS = 10L * 60 * 1000;

    /** Bước nhỏ nhất dùng để đẩy các mốc tự điền về sau nhau cho đủ điều kiện "lớn hơn". */
    public static final long STEP_MS = 60L * 1000;

    /** Lỗi đầu tiên gặp phải; {@link #OK} nếu bốn mốc hợp lệ. */
    public enum Problem {
        OK,
        /** Giờ kết thúc nạp không sau giờ bắt đầu nạp. */
        END_NOT_AFTER_START,
        /** Kiểm tra sau nạp ngắn hơn {@link #MIN_TEST_DURATION_MS}. */
        TEST_TOO_SHORT,
        /** Bắt đầu kiểm tra không sau giờ kết thúc nạp. */
        TEST_START_NOT_AFTER_END
    }

    /** Bốn mốc giờ đã điền, theo thứ tự trên phiếu. */
    public static final class Times {
        public final Date start;
        public final Date end;
        public final Date testStart;
        public final Date testEnd;

        Times(Date start, Date end, Date testStart, Date testEnd) {
            this.start = start;
            this.end = end;
            this.testStart = testStart;
            this.testEnd = testEnd;
        }
    }

    private B2502TimeRules() {
    }

    /**
     * Cùng thứ tự kiểm tra với nút Lưu trước đây; mốc nào {@code null} thì bỏ qua luật
     * liên quan tới nó.
     */
    public static Problem check(Date start, Date end, Date testStart, Date testEnd) {
        if (start != null && end != null && end.getTime() <= start.getTime())
            return Problem.END_NOT_AFTER_START;
        if (testStart != null && testEnd != null
                && testEnd.getTime() < testStart.getTime() + MIN_TEST_DURATION_MS)
            return Problem.TEST_TOO_SHORT;
        if (end != null && testStart != null && testStart.getTime() <= end.getTime())
            return Problem.TEST_START_NOT_AFTER_END;
        return Problem.OK;
    }

    /**
     * Điền bốn mốc từ giờ bắt đầu / kết thúc nhập của mẻ xuất bên Số hoá kho.
     *
     * <p>Giờ nạp giữ nguyên giờ thật của kho. Giờ kiểm tra sau nạp kho không có, nên điền
     * mức tối thiểu đủ để lưu: bắt đầu 1 phút sau khi nạp xong, kéo dài đúng 10 phút.
     * Người dùng vẫn sửa lại được trước khi lưu.
     *
     * @param batchStart giờ bắt đầu nhập của mẻ, có thể {@code null}
     * @param batchEnd   giờ kết thúc nhập của mẻ, có thể {@code null}
     * @param now        dùng khi kho không trả giờ nào
     */
    public static Times fillFromBatch(Date batchStart, Date batchEnd, Date now) {
        Date start;
        Date end;
        if (batchStart != null) {
            start = batchStart;
            end = batchEnd != null && batchEnd.getTime() > batchStart.getTime()
                    ? batchEnd
                    : new Date(batchStart.getTime() + STEP_MS);
        } else if (batchEnd != null) {
            end = batchEnd;
            start = new Date(batchEnd.getTime() - STEP_MS);
        } else {
            end = now;
            start = new Date(now.getTime() - STEP_MS);
        }
        Date testStart = new Date(end.getTime() + STEP_MS);
        Date testEnd = new Date(testStart.getTime() + MIN_TEST_DURATION_MS);
        return new Times(start, end, testStart, testEnd);
    }
}
