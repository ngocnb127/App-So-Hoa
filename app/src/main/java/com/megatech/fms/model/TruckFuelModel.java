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

    /** Họ tên kèm mã nhân viên kho xuất, để hiện trên phiếu. */
    public String getShkDeliveryPersonLabel() {
        if (shkDeliveryPersonName == null || shkDeliveryPersonName.isEmpty())
            return null;
        return shkDeliveryPersonCode == null || shkDeliveryPersonCode.isEmpty()
                ? shkDeliveryPersonName
                : shkDeliveryPersonName + " (" + shkDeliveryPersonCode + ")";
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
