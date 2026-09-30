package com.megatech.fms.model.shk;

import java.util.Date;

/**
 * Phiếu hoá nghiệm của một bể, từ {@code GET api/shk/tanks/{tankId}/reports?at=}: 5 phiếu gần
 * nhất tại giờ {@code at}, phiếu đầu có {@code IsLatest = true} (phiếu SHK tự chọn khi lập phiếu
 * xuất).
 */
public class ShkReport {
    private int reportId;
    /** Số chứng nhận = số phiếu hoá nghiệm, điền vào {@code QCNo} của BM2502. */
    private String certificateNo;
    private Date certificateDate;
    private Date createdTime;
    private Boolean isLatest;

    public int getReportId() { return reportId; }
    public String getCertificateNo() { return certificateNo; }
    public Date getCertificateDate() { return certificateDate; }
    public Date getCreatedTime() { return createdTime; }
    public boolean isLatest() { return isLatest != null && isLatest; }
}
