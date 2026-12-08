package com.megatech.fms.model;

import android.database.DatabaseErrorHandler;

import com.google.gson.annotations.SerializedName;
import com.megatech.fms.FMSApplication;

import java.util.Date;

public class TruckFuelModel extends BaseModel {

    private int truckId;
    private String truckNo;
    private String unit;

    private String ticketNo;
    private String tankNo;
    private String maintenanceStaff;
    @SerializedName(value = "QCNo", alternate = {"QcNo", "qcNo"})
    private String qcNo;
    private Date time;
    private Date startTime;
    private Date endTime;
    private int operatorId;
    private String operatorName;
    private double amount; //litter
    private double AccumulateRefuelAmount;//litter
    private double truckCapacity;

    private Date testStartTime;
    private Date testEndTime;
    private boolean testResult = true;
    private boolean FullVolumn = true;

    private String appearanceCheck = "C&B";
    private Boolean waterCheck = null;

    private double flowRate = 0;

    // Mẻ xuất Số hoá kho (BM2502_SHK_MEXUAT_ANDROID.md mục 5). null = phiếu nhập tay, Gson
    // không gửi trường null nên server giữ nguyên giá trị cũ.
    private Integer deliverySessionId;
    private Integer shkTankId;
    private Integer shkDeliveryPersonId;
    private String shkDeliveryPersonName;
    private String shkDeliveryPersonCode;
    private Double truckMeterEnd;
    private Double shkClockEnd;
    /** Chỉ đọc: server trả về, app dùng để biết bể/nhân viên của kho nào. */
    private Integer shkWarehouseId;
    private Integer shkDischargePortId;

    /** Lý do server từ chối phiếu (400/409); còn giá trị thì phiếu không tự gửi lại. */
    private String syncError;

    // Phiếu giao nhận nội bộ BM 78.08 (in từ phiếu 2502). Server chưa có cột: khi kéo về mà
    // server trả null thì giữ giá trị trên máy, xem B2502LocalFields.
    /** Số đồng hồ họng xuất của kho lúc bắt đầu mẻ (ClockStart của mẻ Số hoá kho). */
    private Double shkClockStart;
    /** Đơn vị đồng hồ họng xuất (Unit của mẻ: LIT / USG). null = không rõ. */
    private String shkClockUnit;
    /** Tên kho Số hoá kho, in ở dòng "Đội kho". */
    private String shkWarehouseName;
    private String sealNo;
    private Double actualTemperature;
    private Double actualDensity;
    /** Khoá thư mục ảnh/chữ ký của phiếu trên máy ({@code files/bm2502/<khoá>}). */
    private String documentKey;

    // Phiếu xuất Số hoá kho do server FMS tạo khi lưu phiếu có mẻ
    // (docs/SPEC-SERVER-BM2502-TAO-PHIEU-XUAT-SHK.md). ShkReportId do app gửi; ba trường còn lại
    // server ghi, app chỉ đọc.
    /** Id phiếu hoá nghiệm SHK của bể đã chọn; null khi gõ tay số CNXH. */
    private Integer shkReportId;
    private Integer shkNoteId;
    /** Số phiếu xuất SHK trả về (DeliveryNoteNo). */
    private String shkDeliveryNoteNo;
    /** Lỗi tạo/sửa phiếu xuất SHK lần gần nhất; null = không lỗi. */
    private String shkNoteError;

    public TruckFuelModel() {
        TruckModel setting = FMSApplication.getApplication().getSetting();
        this.truckId = setting.getTruckId();
        this.truckNo = setting.getTruckNo();
        //this.qcNo = FMSApplication.getApplication().getQCNo();
        this.startTime = this.endTime=this.testStartTime= this.testEndTime  = this.time = new Date();


    }

    public int getTruckId() {
        return truckId;
    }

    public void setTruckId(int truckId) {
        this.truckId = truckId;
    }

    public String getTruckNo() {
        return truckNo;
    }

    public void setTruckNo(String truckNo) {
        this.truckNo = truckNo;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public String getTicketNo() {
        return ticketNo;
    }

    public void setTicketNo(String ticketNo) {
        this.ticketNo = ticketNo;
    }

    public String getTankNo() {
        return tankNo;
    }

    public void setTankNo(String tankNo) {
        this.tankNo = tankNo;
    }

    public String getOperatorName() {
        return operatorName;
    }

    public void setOperatorName(String operatorName) {
        this.operatorName = operatorName;
    }

    public String getMaintenanceStaff() {
        return maintenanceStaff;
    }

    public void setMaintenanceStaff(String maintenanceStaff) {
        this.maintenanceStaff = maintenanceStaff;
    }

    public String getQcNo() {
        return qcNo;
    }

    public void setQcNo(String qcNo) {
        this.qcNo = qcNo;
    }

    public Date getTime() {
        return time;
    }

    public void setTime(Date time) {
        this.time = time;
    }

    public int getOperatorId() {
        return operatorId;
    }

    public void setOperatorId(int operatorId) {
        this.operatorId = operatorId;
    }

    public double getAmount() {
        return amount;
    }

    public void setAmount(double amount) {
        this.amount = amount;
    }

    public double getAccumulateRefuelAmount() {
        return AccumulateRefuelAmount;
    }

    public void setAccumulateRefuelAmount(double AccumulateRefuelAmount) {
        this.AccumulateRefuelAmount = AccumulateRefuelAmount;
    }

    public double getTruckCapacity() {
        return truckCapacity;
    }

    public void setTruckCapacity(double truckCapacity) {
        this.truckCapacity = truckCapacity;
    }

    public Date getStartTime() {
        return startTime;
    }

    public void setStartTime(Date startTime) {
        this.startTime = startTime;
    }

    public Date getEndTime() {
        return endTime;
    }

    public void setEndTime(Date endTime) {
        this.endTime = endTime;
    }

    public Date getTestStartTime() {
        return testStartTime;
    }

    public void setTestStartTime(Date testStartTime) {
        this.testStartTime = testStartTime;
    }

    public Date getTestEndTime() {
        return testEndTime;
    }

    public void setTestEndTime(Date testEndTime) {
        this.testEndTime = testEndTime;
    }

    public boolean isTestResult() {
        return testResult;
    }

    public void setTestResult(boolean testResult) {
        this.testResult = testResult;
    }

    public double getFlowRate() {
        return flowRate;
    }

    public void setFlowRate(double flowRate) {
        this.flowRate = flowRate;
    }

    public String getAppearanceCheck() {
        // server trả cột có độ dài cố định ("C&B       "): màn hình so equals("C&B") nên phiếu
        // tải về hiện thành "Khác". Chỉ gọt khi đọc, JSON gửi đi vẫn là giá trị gốc.
        return appearanceCheck == null ? null : appearanceCheck.trim();
    }

    public void setAppearanceCheck(String appearanceCheck) {
        this.appearanceCheck = appearanceCheck;
    }
    public Boolean isWaterCheck() {
        return waterCheck;
    }

    public void setWaterCheck(Boolean waterCheck) {
        this.waterCheck = waterCheck;
    }

    public Boolean getFullVolumn() {
        return FullVolumn;
    }

    public void setFullVolumn(Boolean FullVolumn) {
        this.FullVolumn = FullVolumn;
    }

    public Integer getDeliverySessionId() {
        return deliverySessionId;
    }

    public void setDeliverySessionId(Integer deliverySessionId) {
        this.deliverySessionId = deliverySessionId;
    }

    public Integer getShkTankId() {
        return shkTankId;
    }

    public void setShkTankId(Integer shkTankId) {
        this.shkTankId = shkTankId;
    }

    public Integer getShkDeliveryPersonId() {
        return shkDeliveryPersonId;
    }

    public void setShkDeliveryPersonId(Integer shkDeliveryPersonId) {
        this.shkDeliveryPersonId = shkDeliveryPersonId;
    }

    public String getShkDeliveryPersonName() {
        return shkDeliveryPersonName;
    }

    public void setShkDeliveryPersonName(String shkDeliveryPersonName) {
        this.shkDeliveryPersonName = shkDeliveryPersonName;
    }

    public String getShkDeliveryPersonCode() {
        return shkDeliveryPersonCode;
    }

    public void setShkDeliveryPersonCode(String shkDeliveryPersonCode) {
        this.shkDeliveryPersonCode = shkDeliveryPersonCode;
    }

    public Double getTruckMeterEnd() {
        return truckMeterEnd;
    }

    public void setTruckMeterEnd(Double truckMeterEnd) {
        this.truckMeterEnd = truckMeterEnd;
    }

    public Double getShkClockEnd() {
        return shkClockEnd;
    }

    public void setShkClockEnd(Double shkClockEnd) {
        this.shkClockEnd = shkClockEnd;
    }

    public Integer getShkWarehouseId() {
        return shkWarehouseId;
    }

    public void setShkWarehouseId(Integer shkWarehouseId) {
        this.shkWarehouseId = shkWarehouseId;
    }

    public Integer getShkDischargePortId() {
        return shkDischargePortId;
    }

    public void setShkDischargePortId(Integer shkDischargePortId) {
        this.shkDischargePortId = shkDischargePortId;
    }

    public String getSyncError() {
        return syncError;
    }

    public void setSyncError(String syncError) {
        this.syncError = syncError;
    }

    public Double getShkClockStart() {
        return shkClockStart;
    }

    public void setShkClockStart(Double shkClockStart) {
        this.shkClockStart = shkClockStart;
    }

    public String getShkClockUnit() {
        return shkClockUnit;
    }

    public void setShkClockUnit(String shkClockUnit) {
        this.shkClockUnit = shkClockUnit;
    }

    public String getShkWarehouseName() {
        return shkWarehouseName;
    }

    public void setShkWarehouseName(String shkWarehouseName) {
        this.shkWarehouseName = shkWarehouseName;
    }

    public String getSealNo() {
        return sealNo;
    }

    public void setSealNo(String sealNo) {
        this.sealNo = sealNo;
    }

    public Double getActualTemperature() {
        return actualTemperature;
    }

    public void setActualTemperature(Double actualTemperature) {
        this.actualTemperature = actualTemperature;
    }

    public Double getActualDensity() {
        return actualDensity;
    }

    public void setActualDensity(Double actualDensity) {
        this.actualDensity = actualDensity;
    }

    public Integer getShkReportId() {
        return shkReportId;
    }

    public void setShkReportId(Integer shkReportId) {
        this.shkReportId = shkReportId;
    }

    public Integer getShkNoteId() {
        return shkNoteId;
    }

    public void setShkNoteId(Integer shkNoteId) {
        this.shkNoteId = shkNoteId;
    }

    public String getShkDeliveryNoteNo() {
        return shkDeliveryNoteNo;
    }

    public void setShkDeliveryNoteNo(String shkDeliveryNoteNo) {
        this.shkDeliveryNoteNo = shkDeliveryNoteNo;
    }

    public String getShkNoteError() {
        return shkNoteError;
    }

    public void setShkNoteError(String shkNoteError) {
        this.shkNoteError = shkNoteError;
    }

    public String getDocumentKey() {
        return documentKey;
    }

    public void setDocumentKey(String documentKey) {
        this.documentKey = documentKey;
    }

    /** Khoá thư mục ảnh của phiếu; tạo một lần rồi giữ nguyên theo phiếu. */
    public String ensureDocumentKey() {
        if (documentKey == null || documentKey.trim().isEmpty())
            documentKey = java.util.UUID.randomUUID().toString();
        return documentKey;
    }

    /** Bản sao độc lập, giữ nguyên từng trường (kể cả null), để sửa mà không đụng bản gốc. */
    public TruckFuelModel copy() {
        try {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            try (java.io.ObjectOutputStream out = new java.io.ObjectOutputStream(bytes)) {
                out.writeObject(this);
            }
            try (java.io.ObjectInputStream in = new java.io.ObjectInputStream(
                    new java.io.ByteArrayInputStream(bytes.toByteArray()))) {
                return (TruckFuelModel) in.readObject();
            }
        } catch (java.io.IOException | ClassNotFoundException ex) {
            throw new IllegalStateException("Không sao chép được phiếu 2502", ex);
        }
    }
}
